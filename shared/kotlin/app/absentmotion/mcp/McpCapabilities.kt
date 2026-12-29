package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject

data class CapabilityReport(
    val availableTools: List<String> = emptyList(),
    val availableAiModels: List<String> = emptyList(),
    val availableEffects: List<String> = emptyList(),
    val supportedTrackers: List<String> = emptyList(),
    val supportedGpuBackends: List<String> = emptyList(),
    val supportedSimTypes: List<String> = emptyList(),
    val missingDependencies: List<String> = emptyList(),
    val platformLimitations: List<String> = emptyList(),
    val realEngineRender: Boolean = false,
    val vulkanCompute: Boolean = false,
    val nativeAi: Boolean = false,
    val vfxCpuEngine: Boolean = false,
    val vfxGpuCompute: Boolean = false,
    val customToolsPython: Boolean = false,
    val customToolsWasm: Boolean = false,
    val customToolsJs: Boolean = false,
    val platform: String = "unknown",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("platform", platform)
        .put("available_tools", toJsonArray(availableTools))
        .put("available_ai_models", toJsonArray(availableAiModels))
        .put("available_effects", toJsonArray(availableEffects))
        .put("supported_trackers", toJsonArray(supportedTrackers))
        .put("supported_gpu_backends", toJsonArray(supportedGpuBackends))
        .put("supported_sim_types", toJsonArray(supportedSimTypes))
        .put("missing_dependencies", toJsonArray(missingDependencies))
        .put("platform_limitations", toJsonArray(platformLimitations))
        .put("real_engine_render", realEngineRender)
        .put("vulkan_compute", vulkanCompute)
        .put("native_ai", nativeAi)
        .put("vfx_cpu_engine", vfxCpuEngine)
        .put("vfx_gpu_compute", vfxGpuCompute)
        .put("custom_tools_python", customToolsPython)
        .put("custom_tools_wasm", customToolsWasm)
        .put("custom_tools_js", customToolsJs)

    fun supportsEffect(effectId: String): Boolean =
        availableEffects.any { it.equals(effectId, ignoreCase = true) }

    fun supportsAiModel(modelId: String): Boolean =
        availableAiModels.any { it.equals(modelId, ignoreCase = true) }

    fun supportsTracker(trackerId: String): Boolean =
        supportedTrackers.any { it.equals(trackerId, ignoreCase = true) }

    fun supportsGpuBackend(backend: String): Boolean =
        supportedGpuBackends.any { it.equals(backend, ignoreCase = true) }

    fun supportsSimType(simType: String): Boolean =
        supportedSimTypes.any { it.equals(simType, ignoreCase = true) }

    companion object {
        fun empty(
            platform: String = "unknown",
            missingDependencies: List<String> = emptyList(),
            platformLimitations: List<String> = emptyList(),
        ): CapabilityReport = CapabilityReport(
            platform = platform,
            missingDependencies = missingDependencies,
            platformLimitations = platformLimitations,
        )

        fun build(
            platform: String,
            toolsProvider: () -> List<String> = { emptyList() },
            aiModelsProvider: () -> List<String> = { emptyList() },
            effectsProvider: () -> List<String> = { emptyList() },
            trackersProvider: () -> List<String> = { emptyList() },
            gpuBackendsProvider: () -> List<String> = { emptyList() },
            simTypesProvider: () -> List<String> = { emptyList() },
            missingDependenciesProvider: () -> List<String> = { emptyList() },
            platformLimitationsProvider: () -> List<String> = { emptyList() },
            realEngineRender: Boolean = false,
            vulkanCompute: Boolean = false,
            nativeAi: Boolean = false,
            vfxCpuEngine: Boolean = false,
            vfxGpuCompute: Boolean = false,
            customToolsPython: Boolean = false,
            customToolsWasm: Boolean = false,
            customToolsJs: Boolean = false,
        ): CapabilityReport {
            val missing = LinkedHashSet<String>()
            val limitations = LinkedHashSet<String>()

            fun safeQuery(label: String, provider: () -> List<String>): List<String> =
                try {
                    provider().map { it.trim() }.filter { it.isNotEmpty() }.distinct()
                } catch (t: Throwable) {
                    missing.add("$label: ${t.message ?: t::class.java.simpleName}")
                    emptyList()
                }

            val tools = safeQuery("tools_provider", toolsProvider)
            val models = safeQuery("ai_models_provider", aiModelsProvider)
            val effects = safeQuery("effects_provider", effectsProvider)
            val trackers = safeQuery("trackers_provider", trackersProvider)
            val gpuBackends = safeQuery("gpu_backends_provider", gpuBackendsProvider)
            val simTypes = safeQuery("sim_types_provider", simTypesProvider)
            missing.addAll(safeQuery("missing_dependencies_provider", missingDependenciesProvider))
            limitations.addAll(safeQuery("platform_limitations_provider", platformLimitationsProvider))

            return CapabilityReport(
                availableTools = tools,
                availableAiModels = models,
                availableEffects = effects,
                supportedTrackers = trackers,
                supportedGpuBackends = gpuBackends,
                supportedSimTypes = simTypes,
                missingDependencies = missing.toList(),
                platformLimitations = limitations.toList(),
                realEngineRender = realEngineRender,
                vulkanCompute = vulkanCompute && gpuBackends.any { it.contains("vulkan", ignoreCase = true) },
                nativeAi = nativeAi && models.isNotEmpty(),
                vfxCpuEngine = vfxCpuEngine,
                vfxGpuCompute = vfxGpuCompute && gpuBackends.isNotEmpty(),
                customToolsPython = customToolsPython,
                customToolsWasm = customToolsWasm,
                customToolsJs = customToolsJs,
                platform = platform,
            )
        }

        private fun toJsonArray(values: List<String>): JSONArray {
            val array = JSONArray()
            for (value in values) {
                array.put(value)
            }
            return array
        }
    }
}

fun interface CapabilityProvider {
    fun report(): CapabilityReport
}
