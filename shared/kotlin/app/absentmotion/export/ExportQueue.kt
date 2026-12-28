package app.absentmotion.export

import org.json.JSONArray
import org.json.JSONObject
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

enum class ExportJobStatus(val label: String) {
    Pending("Pending"),
    Running("Running"),
    Done("Done"),
    Failed("Failed"),
    Cancelled("Cancelled"),
}

data class ExportJob(
    val id: String,
    val projectId: String,
    val projectTitle: String,
    val preset: ExportPreset,
    val outputName: String,
    val status: ExportJobStatus = ExportJobStatus.Pending,
    val progress: Float = 0f,
    val error: String? = null,
    val attempts: Int = 0,
    val createdAtMs: Long = 0L,
    val finishedAtMs: Long? = null,
) {
    val isFinished: Boolean
        get() = status == ExportJobStatus.Done || status == ExportJobStatus.Failed || status == ExportJobStatus.Cancelled

    fun toJson(): JSONObject = JSONObject().apply {
        put("id", id)
        put("projectId", projectId)
        put("projectTitle", projectTitle)
        put("preset", preset.toJson())
        put("outputName", outputName)
        put("status", status.name)
        put("progress", progress.coerceIn(0f, 1f).toDouble())
        if (error != null) put("error", error)
        put("attempts", attempts)
        put("createdAtMs", createdAtMs)
        if (finishedAtMs != null) put("finishedAtMs", finishedAtMs)
    }

    companion object {
        fun fromJson(obj: JSONObject): ExportJob? {
            val id = obj.optString("id").trim().takeIf { it.isNotEmpty() } ?: return null
            val projectId = obj.optString("projectId").trim().takeIf { it.isNotEmpty() } ?: return null
            val projectTitle = obj.optString("projectTitle").trim().ifEmpty { "Project" }
            val presetObj = obj.optJSONObject("preset") ?: return null
            val preset = ExportPreset.fromJson(presetObj) ?: return null
            val outputName = obj.optString("outputName").trim().takeIf { it.isNotEmpty() } ?: return null
            val rawStatus = ExportJobStatus.entries.firstOrNull { it.name == obj.optString("status") } ?: ExportJobStatus.Pending
            val restoredStatus = if (rawStatus == ExportJobStatus.Running) ExportJobStatus.Pending else rawStatus
            val progress = if (restoredStatus == ExportJobStatus.Done) 1f else if (restoredStatus == ExportJobStatus.Pending) 0f else {
                obj.optDouble("progress", 0.0).let { if (it.isFinite()) it.toFloat().coerceIn(0f, 1f) else 0f }
            }
            val error = if (restoredStatus == ExportJobStatus.Pending) null else obj.optString("error").takeIf { it.isNotEmpty() }
            val attempts = obj.optInt("attempts", 0).coerceAtLeast(0)
            val createdAtMs = obj.optLong("createdAtMs", 0L)
            val finishedAtMs = if (obj.has("finishedAtMs") && !obj.isNull("finishedAtMs") && restoredStatus != ExportJobStatus.Pending) {
                obj.optLong("finishedAtMs", 0L)
            } else null
            return ExportJob(id, projectId, projectTitle, preset, outputName, restoredStatus, progress, error, attempts, createdAtMs, finishedAtMs)
        }
    }
}

class ExportQueue(
    initial: List<ExportJob> = emptyList(),
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private val idCounter = AtomicLong(1L)
    private val entries = ArrayList<ExportJob>(initial)

    val jobs: List<ExportJob> get() = entries.toList()
    val pendingCount: Int get() = entries.count { it.status == ExportJobStatus.Pending }
    val doneCount: Int get() = entries.count { it.status == ExportJobStatus.Done }
    val failedCount: Int get() = entries.count { it.status == ExportJobStatus.Failed }
    val cancelledCount: Int get() = entries.count { it.status == ExportJobStatus.Cancelled }
    val runningJob: ExportJob? get() = entries.firstOrNull { it.status == ExportJobStatus.Running }

    val overallProgress: Float
        get() {
            if (entries.isEmpty()) return 0f
            val total = entries.sumOf { job ->
                when (job.status) {
                    ExportJobStatus.Done -> 1.0
                    ExportJobStatus.Running -> job.progress.coerceIn(0f, 1f).toDouble()
                    else -> 0.0
                }
            }
            return (total / entries.size).toFloat().coerceIn(0f, 1f)
        }

    fun uniqueFileName(
        baseTitle: String,
        preset: ExportPreset,
        existingNames: Set<String> = entries.map { it.outputName }.toSet(),
    ): String {
        val ext = preset.container.ext.lowercase(Locale.ROOT)
        val cleanBase = safeName(baseTitle)
        val cleanPreset = safeName(preset.id).ifEmpty { "preset" }
        val stem = "${cleanBase}_${cleanPreset}"
        val taken = existingNames.mapTo(HashSet()) { it.lowercase(Locale.ROOT) }
        val first = "$stem.$ext"
        if (first.lowercase(Locale.ROOT) !in taken) return first
        var index = 2
        while (true) {
            val candidate = "$stem ($index).$ext"
            if (candidate.lowercase(Locale.ROOT) !in taken) return candidate
            index++
        }
    }

    fun enqueue(
        projectId: String,
        projectTitle: String,
        preset: ExportPreset,
        id: String? = null,
        customBaseName: String? = null,
    ): ExportJob {
        val jobId = id?.trim()?.takeIf { it.isNotEmpty() } ?: nextId()
        val output = uniqueFileName(customBaseName ?: projectTitle, preset)
        val job = ExportJob(
            id = jobId,
            projectId = projectId,
            projectTitle = projectTitle.ifBlank { "Project" },
            preset = preset,
            outputName = output,
            status = ExportJobStatus.Pending,
            progress = 0f,
            createdAtMs = clock(),
        )
        entries += job
        return job
    }

    fun nextPending(): ExportJob? = entries.firstOrNull { it.status == ExportJobStatus.Pending }

    fun startNext(): ExportJob? {
        if (runningJob != null) return null
        val index = entries.indexOfFirst { it.status == ExportJobStatus.Pending }
        if (index < 0) return null
        return transitionToRunning(index)
    }

    fun start(id: String): ExportJob? {
        if (runningJob != null) return null
        val index = entries.indexOfFirst { it.id == id && it.status == ExportJobStatus.Pending }
        if (index < 0) return null
        return transitionToRunning(index)
    }

    fun updateProgress(id: String, progress: Float): ExportJob? {
        val index = entries.indexOfFirst { it.id == id && it.status == ExportJobStatus.Running }
        if (index < 0) return null
        val clamped = if (progress.isFinite()) progress.coerceIn(0f, 1f) else entries[index].progress
        val updated = entries[index].copy(progress = clamped)
        entries[index] = updated
        return updated
    }

    fun complete(id: String): ExportJob? {
        val index = entries.indexOfFirst { it.id == id && it.status == ExportJobStatus.Running }
        if (index < 0) return null
        val updated = entries[index].copy(status = ExportJobStatus.Done, progress = 1f, error = null, finishedAtMs = clock())
        entries[index] = updated
        return updated
    }

    fun fail(id: String, reason: String): ExportJob? {
        val index = entries.indexOfFirst { it.id == id && it.status == ExportJobStatus.Running }
        if (index < 0) return null
        val updated = entries[index].copy(
            status = ExportJobStatus.Failed,
            error = reason.trim().ifEmpty { "Export failed" },
            finishedAtMs = clock(),
        )
        entries[index] = updated
        return updated
    }

    fun cancel(id: String, reason: String? = null): ExportJob? {
        val index = entries.indexOfFirst {
            it.id == id && (it.status == ExportJobStatus.Pending || it.status == ExportJobStatus.Running)
        }
        if (index < 0) return null
        val updated = entries[index].copy(
            status = ExportJobStatus.Cancelled,
            error = reason?.trim()?.takeIf { it.isNotEmpty() },
            finishedAtMs = clock(),
        )
        entries[index] = updated
        return updated
    }

    fun skip(id: String): ExportJob? = cancel(id, "Skipped")

    fun retry(id: String): ExportJob? {
        val index = entries.indexOfFirst {
            it.id == id && (it.status == ExportJobStatus.Failed || it.status == ExportJobStatus.Cancelled)
        }
        if (index < 0) return null
        val updated = entries[index].copy(
            status = ExportJobStatus.Pending,
            progress = 0f,
            error = null,
            finishedAtMs = null,
        )
        entries[index] = updated
        return updated
    }

    fun move(id: String, toIndex: Int): Boolean {
        val fromIndex = entries.indexOfFirst { it.id == id && it.status == ExportJobStatus.Pending }
        if (fromIndex < 0) return false
        val target = toIndex.coerceIn(0, entries.lastIndex)
        if (target == fromIndex) return false
        val job = entries.removeAt(fromIndex)
        entries.add(target, job)
        return true
    }

    fun moveUp(id: String): Boolean {
        val index = entries.indexOfFirst { it.id == id }
        return index > 0 && move(id, index - 1)
    }

    fun moveDown(id: String): Boolean {
        val index = entries.indexOfFirst { it.id == id }
        return index >= 0 && index < entries.lastIndex && move(id, index + 1)
    }

    fun remove(id: String): Boolean {
        val index = entries.indexOfFirst { it.id == id && it.status != ExportJobStatus.Running }
        if (index < 0) return false
        entries.removeAt(index)
        return true
    }

    fun clearFinished(): Int {
        val before = entries.size
        entries.removeAll { it.isFinished }
        return before - entries.size
    }

    fun toJson(): String {
        val array = JSONArray()
        entries.forEach { array.put(it.toJson()) }
        return array.toString()
    }

    fun restore(json: String) {
        val array = runCatching { JSONArray(json) }.getOrNull() ?: return
        entries.clear()
        val seen = HashSet<String>()
        for (i in 0 until array.length()) {
            val obj = array.optJSONObject(i) ?: continue
            val job = ExportJob.fromJson(obj) ?: continue
            if (seen.add(job.id)) {
                entries += job
            }
        }
    }

    private fun transitionToRunning(index: Int): ExportJob {
        val job = entries[index]
        val updated = job.copy(
            status = ExportJobStatus.Running,
            progress = 0f,
            error = null,
            attempts = job.attempts + 1,
            finishedAtMs = null,
        )
        entries[index] = updated
        return updated
    }

    private fun nextId(): String {
        val existing = entries.mapTo(HashSet()) { it.id }
        while (true) {
            val candidate = "job_${idCounter.getAndIncrement()}"
            if (candidate !in existing) return candidate
        }
    }
}
