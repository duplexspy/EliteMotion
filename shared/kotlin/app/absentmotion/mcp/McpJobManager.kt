package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.CancellationException
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

enum class McpJobStatus {
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class McpJobSnapshot(
    val jobId: String,
    val command: String,
    val status: McpJobStatus,
    val progress: Int,
    val stage: String,
    val message: String,
    val outputPath: String?,
    val result: JSONObject?,
    val error: String?,
    val errorCode: McpErrorCode?,
    val createdAtMs: Long,
    val startedAtMs: Long?,
    val finishedAtMs: Long?,
) {
    val isFinished: Boolean
        get() = status == McpJobStatus.COMPLETED || status == McpJobStatus.FAILED || status == McpJobStatus.CANCELLED

    fun toJson(): JSONObject = JSONObject()
        .put("job_id", jobId)
        .put("command", command)
        .put("status", status.name)
        .put("progress", progress.coerceIn(0, 100))
        .put("stage", stage)
        .put("message", message)
        .put("output_path", outputPath ?: JSONObject.NULL)
        .put("result", result ?: JSONObject.NULL)
        .put("error", error ?: JSONObject.NULL)
        .put("error_code", errorCode?.name ?: JSONObject.NULL)
        .put("created_at_ms", createdAtMs)
        .put("started_at_ms", startedAtMs ?: JSONObject.NULL)
        .put("finished_at_ms", finishedAtMs ?: JSONObject.NULL)
}

class McpCancellationToken {
    private val cancelled = AtomicBoolean(false)

    fun isCancelled(): Boolean = cancelled.get()

    fun cancel() {
        cancelled.set(true)
    }

    fun throwIfCancelled() {
        if (cancelled.get()) {
            throw CancellationException("Job was cancelled")
        }
    }
}

class McpJobContext internal constructor(
    val jobId: String,
    val cancellationToken: McpCancellationToken,
    private val onUpdate: (progress: Int?, stage: String?, message: String?, outputPath: String?) -> Unit,
) {
    val isCancelled: Boolean get() = cancellationToken.isCancelled()

    fun throwIfCancelled() {
        cancellationToken.throwIfCancelled()
    }

    fun updateProgress(progress: Int, stage: String, message: String = "") {
        onUpdate(progress.coerceIn(0, 100), stage, message, null)
    }

    fun setStage(stage: String, message: String = "") {
        onUpdate(null, stage, message, null)
    }

    fun setOutputPath(outputPath: String?) {
        onUpdate(null, null, null, outputPath)
    }
}

data class McpJobResult(
    val result: JSONObject? = null,
    val outputPath: String? = null,
    val message: String = "Completed",
    val warnings: List<String> = emptyList(),
)

class McpJobManager(
    private val maxRetainedJobs: Int = 200,
    private val maxWorkers: Int = 4,
    executor: ExecutorService? = null,
) : AutoCloseable {
    private class JobRecord(
        val jobId: String,
        val command: String,
        val createdAtMs: Long,
        val token: McpCancellationToken,
    ) {
        @Volatile var status: McpJobStatus = McpJobStatus.QUEUED
        @Volatile var progress: Int = 0
        @Volatile var stage: String = "queued"
        @Volatile var message: String = "Waiting to start"
        @Volatile var outputPath: String? = null
        @Volatile var result: JSONObject? = null
        @Volatile var error: String? = null
        @Volatile var errorCode: McpErrorCode? = null
        @Volatile var startedAtMs: Long? = null
        @Volatile var finishedAtMs: Long? = null

        @Synchronized
        fun snapshot(): McpJobSnapshot = McpJobSnapshot(
            jobId = jobId,
            command = command,
            status = status,
            progress = progress,
            stage = stage,
            message = message,
            outputPath = outputPath,
            result = result,
            error = error,
            errorCode = errorCode,
            createdAtMs = createdAtMs,
            startedAtMs = startedAtMs,
            finishedAtMs = finishedAtMs,
        )
    }

    private val threadCounter = AtomicInteger(1)
    private val ownsExecutor = executor == null
    private val workerExecutor: ExecutorService = executor ?: Executors.newFixedThreadPool(maxWorkers.coerceIn(1, 16)) { runnable ->
        Thread(runnable, "absentmotion-mcp-job-${threadCounter.getAndIncrement()}").apply {
            isDaemon = true
        }
    }

    private val jobs = ConcurrentHashMap<String, JobRecord>()
    private val orderLock = Any()
    private val insertionOrder = ArrayDeque<String>()

    fun submit(
        command: String,
        initialStage: String = "queued",
        worker: (McpJobContext) -> McpJobResult,
    ): McpJobSnapshot {
        val jobId = "job_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val now = System.currentTimeMillis()
        val token = McpCancellationToken()
        val record = JobRecord(
            jobId = jobId,
            command = command,
            createdAtMs = now,
            token = token,
        )
        record.stage = initialStage

        synchronized(orderLock) {
            jobs[jobId] = record
            insertionOrder.addLast(jobId)
            enforceRetentionLocked()
        }

        val ctx = McpJobContext(jobId, token) { progress, stage, message, outputPath ->
            synchronized(record) {
                if (progress != null) record.progress = progress.coerceIn(0, 100)
                if (stage != null) record.stage = stage
                if (message != null) record.message = message
                if (outputPath != null) record.outputPath = outputPath
            }
        }

        try {
            workerExecutor.execute {
                runJob(record, ctx, worker)
            }
        } catch (t: Throwable) {
            synchronized(record) {
                record.status = McpJobStatus.FAILED
                record.stage = "failed"
                record.error = t.message ?: t::class.java.simpleName
                record.errorCode = McpErrorCode.JOB_FAILED
                record.message = "Unable to schedule job"
                record.finishedAtMs = System.currentTimeMillis()
            }
        }

        return record.snapshot()
    }

    private fun runJob(
        record: JobRecord,
        ctx: McpJobContext,
        worker: (McpJobContext) -> McpJobResult,
    ) {
        synchronized(record) {
            if (record.token.isCancelled() || record.status == McpJobStatus.CANCELLED) {
                record.status = McpJobStatus.CANCELLED
                record.stage = "cancelled"
                record.message = "Cancelled before start"
                record.errorCode = McpErrorCode.CANCELLED
                record.error = "Job cancelled before execution"
                record.finishedAtMs = System.currentTimeMillis()
                return
            }
            record.status = McpJobStatus.RUNNING
            record.startedAtMs = System.currentTimeMillis()
            record.stage = "running"
            record.message = "Running"
        }

        try {
            val outcome = worker(ctx)
            synchronized(record) {
                if (record.token.isCancelled()) {
                    record.status = McpJobStatus.CANCELLED
                    record.stage = "cancelled"
                    record.message = "Cancelled"
                    record.errorCode = McpErrorCode.CANCELLED
                    record.error = "Job was cancelled"
                } else {
                    record.status = McpJobStatus.COMPLETED
                    record.progress = 100
                    record.stage = "completed"
                    record.message = outcome.message
                    record.result = outcome.result ?: JSONObject()
                    if (outcome.outputPath != null) {
                        record.outputPath = outcome.outputPath
                    }
                }
                record.finishedAtMs = System.currentTimeMillis()
            }
        } catch (_: CancellationException) {
            synchronized(record) {
                record.status = McpJobStatus.CANCELLED
                record.stage = "cancelled"
                record.message = "Cancelled"
                record.errorCode = McpErrorCode.CANCELLED
                record.error = "Job was cancelled"
                record.finishedAtMs = System.currentTimeMillis()
            }
        } catch (t: Throwable) {
            synchronized(record) {
                if (record.token.isCancelled()) {
                    record.status = McpJobStatus.CANCELLED
                    record.stage = "cancelled"
                    record.message = "Cancelled"
                    record.errorCode = McpErrorCode.CANCELLED
                    record.error = "Job was cancelled"
                } else {
                    record.status = McpJobStatus.FAILED
                    record.stage = "failed"
                    record.error = t.message?.takeIf { it.isNotBlank() } ?: t::class.java.simpleName
                    record.errorCode = McpErrorCode.JOB_FAILED
                    record.message = "Failed"
                }
                record.finishedAtMs = System.currentTimeMillis()
            }
        } finally {
            synchronized(orderLock) {
                enforceRetentionLocked()
            }
        }
    }

    fun getStatus(jobId: String): McpJobSnapshot? = jobs[jobId]?.snapshot()

    fun cancel(jobId: String): McpJobSnapshot? {
        val record = jobs[jobId] ?: return null
        synchronized(record) {
            if (record.status == McpJobStatus.COMPLETED || record.status == McpJobStatus.FAILED || record.status == McpJobStatus.CANCELLED) {
                return record.snapshot()
            }
            record.token.cancel()
            if (record.status == McpJobStatus.QUEUED) {
                record.status = McpJobStatus.CANCELLED
                record.stage = "cancelled"
                record.message = "Cancelled while queued"
                record.errorCode = McpErrorCode.CANCELLED
                record.error = "Job was cancelled"
                record.finishedAtMs = System.currentTimeMillis()
            } else {
                record.stage = "cancelling"
                record.message = "Cancellation requested"
            }
            return record.snapshot()
        }
    }

    fun listJobs(includeFinished: Boolean = true, limit: Int = 100): List<McpJobSnapshot> {
        val ids = synchronized(orderLock) {
            insertionOrder.toList().asReversed()
        }
        val out = mutableListOf<McpJobSnapshot>()
        val maxItems = limit.coerceIn(1, maxRetainedJobs.coerceAtLeast(1))
        for (id in ids) {
            val snap = jobs[id]?.snapshot() ?: continue
            if (!includeFinished && snap.isFinished) continue
            out.add(snap)
            if (out.size >= maxItems) break
        }
        return out
    }

    fun listJobsJson(includeFinished: Boolean = true, limit: Int = 100): JSONArray {
        val arr = JSONArray()
        for (snap in listJobs(includeFinished, limit)) {
            arr.put(snap.toJson())
        }
        return arr
    }

    fun pruneFinished(olderThanMs: Long? = null): Int {
        val now = System.currentTimeMillis()
        var removed = 0
        synchronized(orderLock) {
            val iterator = insertionOrder.iterator()
            while (iterator.hasNext()) {
                val id = iterator.next()
                val snap = jobs[id]?.snapshot()
                if (snap == null) {
                    iterator.remove()
                    continue
                }
                if (!snap.isFinished) continue
                val finishedAt = snap.finishedAtMs ?: snap.createdAtMs
                val oldEnough = olderThanMs == null || (now - finishedAt) >= olderThanMs
                if (oldEnough) {
                    iterator.remove()
                    jobs.remove(id)
                    removed += 1
                }
            }
        }
        return removed
    }

    private fun enforceRetentionLocked() {
        val cap = maxRetainedJobs.coerceAtLeast(1)
        if (jobs.size <= cap) return
        val iterator = insertionOrder.iterator()
        while (iterator.hasNext() && jobs.size > cap) {
            val id = iterator.next()
            val record = jobs[id]
            if (record == null) {
                iterator.remove()
                continue
            }
            if (record.snapshot().isFinished) {
                iterator.remove()
                jobs.remove(id)
            }
        }
    }

    override fun close() {
        if (ownsExecutor) {
            workerExecutor.shutdownNow()
        }
    }
}
