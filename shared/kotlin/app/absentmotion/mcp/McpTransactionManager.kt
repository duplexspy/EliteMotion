package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap

interface McpRollbackHook {
    fun capture(): Any?
    fun restore(snapshot: Any?)
}

data class McpBatchStep(
    val command: String,
    val args: JSONObject = JSONObject(),
    val destructive: Boolean = false,
)

data class McpTransactionRecord(
    val transactionId: String,
    val label: String,
    val startedAtMs: Long,
    val hasSnapshot: Boolean,
    val destructiveSteps: Boolean,
    val stepCount: Int,
    val status: String,
) {
    fun toJson(): JSONObject = JSONObject()
        .put("transaction_id", transactionId)
        .put("label", label)
        .put("started_at_ms", startedAtMs)
        .put("has_snapshot", hasSnapshot)
        .put("destructive", destructiveSteps)
        .put("step_count", stepCount)
        .put("status", status)
}

class McpTransactionManager(
    private val rollbackHook: McpRollbackHook? = null,
) {
    private class ActiveTransaction(
        val transactionId: String,
        val label: String,
        val startedAtMs: Long,
        val snapshot: Any?,
        val hasSnapshot: Boolean,
    ) {
        val steps = mutableListOf<String>()
        @Volatile var destructiveSteps: Boolean = false
        @Volatile var status: String = "OPEN"

        @Synchronized
        fun toRecord(): McpTransactionRecord = McpTransactionRecord(
            transactionId = transactionId,
            label = label,
            startedAtMs = startedAtMs,
            hasSnapshot = hasSnapshot,
            destructiveSteps = destructiveSteps,
            stepCount = steps.size,
            status = status,
        )
    }

    private val transactions = ConcurrentHashMap<String, ActiveTransaction>()

    fun begin(label: String = "transaction"): McpTransactionRecord {
        val txId = "tx_${UUID.randomUUID().toString().replace("-", "").take(12)}"
        val snapshot = rollbackHook?.let { hook -> runCatching { hook.capture() }.getOrNull() }
        val active = ActiveTransaction(
            transactionId = txId,
            label = label.ifBlank { "transaction" },
            startedAtMs = System.currentTimeMillis(),
            snapshot = snapshot,
            hasSnapshot = rollbackHook != null && snapshot != null,
        )
        transactions[txId] = active
        return active.toRecord()
    }

    fun get(transactionId: String): McpTransactionRecord? = transactions[transactionId]?.toRecord()

    fun listOpen(): List<McpTransactionRecord> =
        transactions.values.map { it.toRecord() }.filter { it.status == "OPEN" }

    fun recordStep(transactionId: String, command: String, destructive: Boolean): Boolean {
        val tx = transactions[transactionId] ?: return false
        synchronized(tx) {
            if (tx.status != "OPEN") return false
            tx.steps.add(command)
            if (destructive) tx.destructiveSteps = true
            return true
        }
    }

    fun commit(transactionId: String): McpEnvelope {
        val tx = transactions.remove(transactionId)
            ?: return McpEnvelope.error(
                command = "tx.commit",
                errorCode = McpErrorCode.NOT_FOUND,
                error = "Transaction '$transactionId' was not found",
            )
        synchronized(tx) {
            tx.status = "COMMITTED"
            val record = tx.toRecord()
            return McpEnvelope.ok(
                command = "tx.commit",
                result = record.toJson(),
                destructive = record.destructiveSteps,
                transactionId = transactionId,
            )
        }
    }

    fun rollback(transactionId: String): McpEnvelope {
        val tx = transactions.remove(transactionId)
            ?: return McpEnvelope.error(
                command = "tx.rollback",
                errorCode = McpErrorCode.NOT_FOUND,
                error = "Transaction '$transactionId' was not found",
            )
        synchronized(tx) {
            if (!tx.hasSnapshot || rollbackHook == null) {
                tx.status = "ROLLBACK_UNAVAILABLE"
                return McpEnvelope.error(
                    command = "tx.rollback",
                    errorCode = McpErrorCode.CAPABILITY_UNAVAILABLE,
                    error = "No snapshot hook is available to roll back transaction '$transactionId'",
                    destructive = tx.destructiveSteps,
                    transactionId = transactionId,
                )
            }
            if (tx.destructiveSteps) {
                tx.status = "ROLLBACK_PARTIAL"
                return try {
                    rollbackHook.restore(tx.snapshot)
                    McpEnvelope.ok(
                        command = "tx.rollback",
                        result = tx.toRecord().toJson(),
                        warnings = listOf("Transaction contained destructive steps that may not be fully reversible."),
                        destructive = true,
                        transactionId = transactionId,
                    )
                } catch (t: Throwable) {
                    McpEnvelope.fromException("tx.rollback", t, destructive = true)
                }
            }
            return try {
                rollbackHook.restore(tx.snapshot)
                tx.status = "ROLLED_BACK"
                McpEnvelope.ok(
                    command = "tx.rollback",
                    result = tx.toRecord().toJson(),
                    destructive = false,
                    transactionId = transactionId,
                )
            } catch (t: Throwable) {
                McpEnvelope.fromException("tx.rollback", t, destructive = false)
            }
        }
    }

    fun executeBatch(
        steps: List<McpBatchStep>,
        stopOnError: Boolean = true,
        rollbackOnError: Boolean = true,
        executor: (McpBatchStep) -> McpEnvelope,
    ): McpEnvelope {
        val started = System.currentTimeMillis()
        val hasDestructive = steps.any { it.destructive }
        val shouldSnapshot = rollbackOnError && rollbackHook != null && !hasDestructive
        val snapshot = if (shouldSnapshot) runCatching { rollbackHook?.capture() }.getOrNull() else null
        val stepResults = JSONArray()
        val warnings = mutableListOf<String>()
        var rolledBack = false
        var allOk = true
        var executedCount = 0

        if (rollbackOnError && hasDestructive) {
            warnings.add("Batch includes destructive commands; automatic rollback is unavailable for non-reversible operations.")
        }

        for (step in steps) {
            val env = try {
                executor(step)
            } catch (t: Throwable) {
                McpEnvelope.fromException(step.command, t, destructive = step.destructive)
            }
            executedCount += 1
            stepResults.put(env.toJson())
            if (!env.success) {
                allOk = false
                if (stopOnError) {
                    if (shouldSnapshot && snapshot != null) {
                        runCatching {
                            rollbackHook?.restore(snapshot)
                            rolledBack = true
                        }.onFailure { err ->
                            warnings.add("Rollback failed: ${err.message ?: err::class.java.simpleName}")
                        }
                    }
                    break
                }
            }
        }

        val durationMs = (System.currentTimeMillis() - started).coerceAtLeast(0L)
        val payload = JSONObject()
            .put("total", steps.size)
            .put("executed", executedCount)
            .put("rolled_back", rolledBack)
            .put("destructive", hasDestructive)
            .put("results", stepResults)

        return if (allOk) {
            McpEnvelope.ok(
                command = "app.batch",
                result = payload,
                warnings = warnings,
                destructive = hasDestructive,
                durationMs = durationMs,
            )
        } else {
            McpEnvelope.error(
                command = "app.batch",
                errorCode = McpErrorCode.JOB_FAILED,
                error = if (rolledBack) "Batch failed and state was rolled back" else "One or more batch commands failed",
                result = payload,
                warnings = warnings,
                destructive = hasDestructive,
                durationMs = durationMs,
            )
        }
    }
}
