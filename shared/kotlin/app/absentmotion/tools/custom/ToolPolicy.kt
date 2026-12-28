package app.absentmotion.tools.custom

import app.absentmotion.library.AppSettings

data class ToolPolicy(
    val unrestricted: Boolean = false,
    val allowUnsigned: Boolean = false,
    val allowAnyFiles: Boolean = false,
    val allowAnyLogo: Boolean = false,
    val allowAllPerms: Boolean = false,
    val allowAnyHost: Boolean = false,
    val disableRateLimits: Boolean = false,
    val jsUnrestricted: Boolean = false,
    val wasmUnrestricted: Boolean = false,
    val timeoutMs: Long = 20_000L,
    val memoryMb: Int = 64,
    val stackMb: Int = 1,
    val wasmMemoryMb: Int = 64,
    val wasmFuel: Long = 2_000_000_000L,
    val maxFileBytes: Long = 100L * 1024L * 1024L,
) {
    companion object {
        val Strict = ToolPolicy()
        val Unrestricted = ToolPolicy(
            unrestricted = true,
            allowUnsigned = true,
            allowAnyFiles = true,
            allowAnyLogo = true,
            allowAllPerms = true,
            allowAnyHost = true,
            disableRateLimits = true,
            jsUnrestricted = true,
            wasmUnrestricted = true,
            timeoutMs = 0L,
            memoryMb = 0,
            stackMb = 8,
            wasmMemoryMb = 0,
            wasmFuel = 0L,
            maxFileBytes = 0L,
        )

        fun fromSettings(s: AppSettings): ToolPolicy {
            val all = s.customToolsUnrestricted
            return ToolPolicy(
                unrestricted = all,
                allowUnsigned = all || s.customToolsAllowUnsigned,
                allowAnyFiles = all || s.customToolsAllowAnyFiles,
                allowAnyLogo = all || s.customToolsAllowAnyLogo,
                allowAllPerms = all || s.customToolsAllowAllPerms,
                allowAnyHost = all || s.customToolsAllowAnyHost,
                disableRateLimits = all || s.customToolsDisableRateLimits,
                jsUnrestricted = all || s.customToolsJsUnrestricted,
                wasmUnrestricted = all || s.customToolsWasmUnrestricted,
                timeoutMs = if (all && s.customToolsTimeoutMs == 20_000L) 0L else s.customToolsTimeoutMs.coerceAtLeast(0L),
                memoryMb = if (all && s.customToolsMemoryMb == 64) 0 else s.customToolsMemoryMb.coerceAtLeast(0),
                stackMb = if (all || s.customToolsJsUnrestricted) 8 else 1,
                wasmMemoryMb = if (all && s.customToolsWasmMemoryMb == 64) 0 else s.customToolsWasmMemoryMb.coerceAtLeast(0),
                wasmFuel = if (all || s.customToolsWasmUnrestricted) 0L else 2_000_000_000L,
                maxFileBytes = if (all || s.customToolsAllowAnyFiles) 0L else 100L * 1024L * 1024L,
            )
        }
    }

    internal fun toJsLimits(base: JsLimits = JsLimits.Default): JsLimits {
        var flags = base.flags
        val jsFree = unrestricted || jsUnrestricted
        val wasmFree = unrestricted || wasmUnrestricted
        val noCaps = unrestricted || disableRateLimits || timeoutMs == 0L || memoryMb == 0 || wasmMemoryMb == 0 || wasmFuel == 0L
        if (jsFree) {
            flags = flags or JsLimits.FLAG_JS_INTRINSICS or JsLimits.FLAG_JS_MODULES or JsLimits.FLAG_JS_ASYNC or JsLimits.FLAG_NO_FREEZE
        }
        if (wasmFree) {
            flags = flags or JsLimits.FLAG_WASM_RELAXED or JsLimits.FLAG_WASI
        }
        if (noCaps) {
            flags = flags or JsLimits.FLAG_UNLIMITED
        }
        if (unrestricted) {
            flags = flags or JsLimits.FLAG_ALL
        }
        val mem = if (memoryMb <= 0) 0L else memoryMb.toLong() shl 20
        val stack = if (stackMb <= 0) 0L else stackMb.toLong() shl 20
        val wasmMem = if (wasmMemoryMb <= 0) 0L else wasmMemoryMb.toLong() shl 20
        val unlimitedTime = unrestricted || disableRateLimits || timeoutMs <= 0L
        return base.copy(
            memory = if (memoryMb == 64 && !unrestricted && !noCaps) base.memory else mem,
            stack = if (stackMb == 1 && !jsFree && !noCaps) base.stack else stack,
            ticksBetweenCalls = if (unlimitedTime) 0L else base.ticksBetweenCalls,
            ticksTotal = if (unlimitedTime) 0L else base.ticksTotal,
            msBetweenCalls = if (unlimitedTime) 0L else if (timeoutMs == 20_000L) base.msBetweenCalls else timeoutMs,
            wasmFuel = if (wasmFree || wasmFuel <= 0L) 0L else wasmFuel,
            wasmMemory = if (wasmMemoryMb == 64 && !wasmFree && !unrestricted) base.wasmMemory else wasmMem,
            wasmModules = if (wasmFree || unrestricted) 0L else base.wasmModules,
            flags = flags,
        )
    }
}
