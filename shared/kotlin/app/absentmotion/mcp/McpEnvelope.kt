package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject

enum class McpErrorCode {
    INVALID_PARAMS,
    PERMISSION_DENIED,
    CAPABILITY_UNAVAILABLE,
    MODEL_REQUIRED,
    NOT_FOUND,
    JOB_FAILED,
    CANCELLED,
    INTERNAL_ERROR,
    UNKNOWN_COMMAND,
    DISABLED,
    TRANSACTION_CONFLICT,
}

enum class McpCommandStatus {
    OK,
    QUEUED,
    RUNNING,
    COMPLETED,
    FAILED,
    CANCELLED,
}

data class McpEnvelope(
    val success: Boolean,
    val command: String,
    val jobId: String? = null,
    val status: McpCommandStatus = if (success) McpCommandStatus.OK else McpCommandStatus.FAILED,
    val result: JSONObject? = null,
    val outputPath: String? = null,
    val error: String? = null,
    val errorCode: McpErrorCode? = null,
    val warnings: List<String> = emptyList(),
    val destructive: Boolean = false,
    val durationMs: Long = 0L,
    val transactionId: String? = null,
) {
    fun toJson(): JSONObject {
        val warningsArray = JSONArray()
        for (warning in warnings) {
            warningsArray.put(warning)
        }
        return JSONObject()
            .put("success", success)
            .put("command", command)
            .put("job_id", jobId ?: JSONObject.NULL)
            .put("status", status.name)
            .put("result", result ?: JSONObject.NULL)
            .put("output_path", outputPath ?: JSONObject.NULL)
            .put("error", error ?: JSONObject.NULL)
            .put("error_code", errorCode?.name ?: JSONObject.NULL)
            .put("warnings", warningsArray)
            .put("destructive", destructive)
            .put("duration_ms", durationMs.coerceAtLeast(0L))
            .put("transaction_id", transactionId ?: JSONObject.NULL)
    }

    fun toMcpToolResult(): McpToolResult {
        val jsonText = toJson().toString()
        return McpToolResult(
            content = listOf(McpContent.Text(jsonText)),
            isError = !success,
        )
    }

    fun withDuration(durationMs: Long): McpEnvelope = copy(durationMs = durationMs.coerceAtLeast(0L))

    fun withWarnings(extraWarnings: List<String>): McpEnvelope =
        if (extraWarnings.isEmpty()) this else copy(warnings = warnings + extraWarnings)

    fun withTransactionId(txId: String?): McpEnvelope = copy(transactionId = txId)

    companion object {
        fun ok(
            command: String,
            result: JSONObject? = null,
            outputPath: String? = null,
            warnings: List<String> = emptyList(),
            destructive: Boolean = false,
            durationMs: Long = 0L,
            jobId: String? = null,
            status: McpCommandStatus = McpCommandStatus.OK,
            transactionId: String? = null,
        ): McpEnvelope = McpEnvelope(
            success = true,
            command = command,
            jobId = jobId,
            status = status,
            result = result ?: JSONObject(),
            outputPath = outputPath,
            error = null,
            errorCode = null,
            warnings = warnings,
            destructive = destructive,
            durationMs = durationMs.coerceAtLeast(0L),
            transactionId = transactionId,
        )

        fun queued(
            command: String,
            jobId: String,
            result: JSONObject? = null,
            warnings: List<String> = emptyList(),
            destructive: Boolean = false,
            durationMs: Long = 0L,
        ): McpEnvelope = McpEnvelope(
            success = true,
            command = command,
            jobId = jobId,
            status = McpCommandStatus.QUEUED,
            result = result ?: JSONObject().put("job_id", jobId).put("status", McpCommandStatus.QUEUED.name),
            outputPath = null,
            error = null,
            errorCode = null,
            warnings = warnings,
            destructive = destructive,
            durationMs = durationMs.coerceAtLeast(0L),
        )

        fun error(
            command: String,
            errorCode: McpErrorCode,
            error: String,
            result: JSONObject? = null,
            warnings: List<String> = emptyList(),
            destructive: Boolean = false,
            durationMs: Long = 0L,
            jobId: String? = null,
            status: McpCommandStatus = if (errorCode == McpErrorCode.CANCELLED) McpCommandStatus.CANCELLED else McpCommandStatus.FAILED,
            transactionId: String? = null,
        ): McpEnvelope = McpEnvelope(
            success = false,
            command = command,
            jobId = jobId,
            status = status,
            result = result,
            outputPath = null,
            error = error,
            errorCode = errorCode,
            warnings = warnings,
            destructive = destructive,
            durationMs = durationMs.coerceAtLeast(0L),
            transactionId = transactionId,
        )

        fun fromException(
            command: String,
            throwable: Throwable,
            destructive: Boolean = false,
            durationMs: Long = 0L,
            jobId: String? = null,
        ): McpEnvelope {
            val code = when (throwable) {
                is IllegalArgumentException -> McpErrorCode.INVALID_PARAMS
                is SecurityException -> McpErrorCode.PERMISSION_DENIED
                is NoSuchElementException -> McpErrorCode.NOT_FOUND
                is UnsupportedOperationException -> McpErrorCode.CAPABILITY_UNAVAILABLE
                is java.util.concurrent.CancellationException -> McpErrorCode.CANCELLED
                else -> McpErrorCode.INTERNAL_ERROR
            }
            val message = throwable.message?.takeIf { it.isNotBlank() } ?: throwable::class.java.simpleName
            return error(
                command = command,
                errorCode = code,
                error = message,
                destructive = destructive,
                durationMs = durationMs,
                jobId = jobId,
            )
        }
    }
}
