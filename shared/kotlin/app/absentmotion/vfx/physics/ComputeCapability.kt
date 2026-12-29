package app.absentmotion.vfx.physics

enum class ComputeBackend(val displayName: String) {
    VULKAN_COMPUTE("Vulkan Compute"),
    GLES_COMPUTE("OpenGL ES Compute"),
    NATIVE_CPU("Native CPU"),
    KOTLIN_CPU("CPU (Kotlin)"),
}

enum class QualityTier(val displayName: String) {
    LOW("Preview"),
    MEDIUM("Balanced"),
    HIGH("High"),
    ULTRA("Ultra"),
}

data class QualityBudget(
    val tier: QualityTier,
    val maxParticles: Int,
    val maxLiquidParticles: Int,
    val substeps: Int,
    val fluidGrid2D: Int,
    val fluidGrid3D: Int,
    val pressureIterations: Int,
    val cacheBudgetBytes: Long,
)

data class HardwareProbe(
    val vulkanComputeVerified: Boolean = false,
    val glesComputeVerified: Boolean = false,
    val nativeCpuAvailable: Boolean = false,
    val cpuCores: Int = Runtime.getRuntime().availableProcessors().coerceAtLeast(1),
    val maxHeapBytes: Long = defaultMaxHeapBytes(),
    val isAndroidRuntime: Boolean = isAndroidJvm(),
)

data class ComputeCapability(
    val selectedBackend: ComputeBackend,
    val availableBackends: Set<ComputeBackend>,
    val cpuCores: Int,
    val memoryBudgetBytes: Long,
    val maxHeapBytes: Long,
    val recommendedQuality: QualityTier,
    val reason: String,
)

data class QualityResolution(
    val requestedQuality: QualityTier,
    val actualQuality: QualityTier,
    val actualBackend: ComputeBackend,
    val downgraded: Boolean,
    val reason: String,
    val budget: QualityBudget,
)

private fun defaultMaxHeapBytes(): Long {
    val reported = Runtime.getRuntime().maxMemory()
    return if (reported <= 0L || reported == Long.MAX_VALUE) 256L * 1024L * 1024L else reported
}

private fun isAndroidJvm(): Boolean {
    val vmName = System.getProperty("java.vm.name")?.lowercase().orEmpty()
    val runtimeName = System.getProperty("java.runtime.name")?.lowercase().orEmpty()
    return vmName.contains("dalvik") || vmName.contains("art") || runtimeName.contains("android")
}

object ComputeCapabilities {
    private val budgets = mapOf(
        QualityTier.LOW to QualityBudget(
            tier = QualityTier.LOW,
            maxParticles = 500,
            maxLiquidParticles = 200,
            substeps = 1,
            fluidGrid2D = 32,
            fluidGrid3D = 16,
            pressureIterations = 8,
            cacheBudgetBytes = 4L * 1024L * 1024L,
        ),
        QualityTier.MEDIUM to QualityBudget(
            tier = QualityTier.MEDIUM,
            maxParticles = 2500,
            maxLiquidParticles = 600,
            substeps = 2,
            fluidGrid2D = 48,
            fluidGrid3D = 24,
            pressureIterations = 12,
            cacheBudgetBytes = 12L * 1024L * 1024L,
        ),
        QualityTier.HIGH to QualityBudget(
            tier = QualityTier.HIGH,
            maxParticles = 10000,
            maxLiquidParticles = 1500,
            substeps = 3,
            fluidGrid2D = 64,
            fluidGrid3D = 32,
            pressureIterations = 16,
            cacheBudgetBytes = 32L * 1024L * 1024L,
        ),
        QualityTier.ULTRA to QualityBudget(
            tier = QualityTier.ULTRA,
            maxParticles = 50000,
            maxLiquidParticles = 4000,
            substeps = 4,
            fluidGrid2D = 96,
            fluidGrid3D = 48,
            pressureIterations = 24,
            cacheBudgetBytes = 64L * 1024L * 1024L,
        ),
    )

    fun budgetFor(tier: QualityTier): QualityBudget = budgets.getValue(tier)

    fun detectCapability(probe: HardwareProbe = HardwareProbe()): ComputeCapability {
        val available = linkedSetOf(ComputeBackend.KOTLIN_CPU)
        if (probe.nativeCpuAvailable) available.add(ComputeBackend.NATIVE_CPU)
        if (probe.isAndroidRuntime && probe.glesComputeVerified) available.add(ComputeBackend.GLES_COMPUTE)
        if (probe.isAndroidRuntime && probe.vulkanComputeVerified) available.add(ComputeBackend.VULKAN_COMPUTE)

        val selected = when {
            ComputeBackend.VULKAN_COMPUTE in available -> ComputeBackend.VULKAN_COMPUTE
            ComputeBackend.GLES_COMPUTE in available -> ComputeBackend.GLES_COMPUTE
            ComputeBackend.NATIVE_CPU in available -> ComputeBackend.NATIVE_CPU
            else -> ComputeBackend.KOTLIN_CPU
        }

        val heapBytes = probe.maxHeapBytes.coerceAtLeast(16L * 1024L * 1024L)
        val memoryBudget = (heapBytes / 4L).coerceIn(8L * 1024L * 1024L, 256L * 1024L * 1024L)

        val recommended = when {
            selected == ComputeBackend.VULKAN_COMPUTE && memoryBudget >= 128L * 1024L * 1024L -> QualityTier.ULTRA
            memoryBudget >= 64L * 1024L * 1024L && probe.cpuCores >= 6 -> QualityTier.HIGH
            memoryBudget >= 24L * 1024L * 1024L && probe.cpuCores >= 2 -> QualityTier.MEDIUM
            else -> QualityTier.LOW
        }

        val reason = when (selected) {
            ComputeBackend.VULKAN_COMPUTE -> "Verified Vulkan compute runtime active"
            ComputeBackend.GLES_COMPUTE -> "Verified OpenGL ES compute runtime active; Vulkan compute unavailable"
            ComputeBackend.NATIVE_CPU -> "Native CPU solver active; GPU compute unavailable"
            ComputeBackend.KOTLIN_CPU -> if (probe.isAndroidRuntime) {
                "Running deterministic Kotlin CPU fallback; GPU compute not verified"
            } else {
                "Running deterministic Kotlin CPU backend on JVM host; GPU compute unavailable"
            }
        }

        return ComputeCapability(
            selectedBackend = selected,
            availableBackends = available,
            cpuCores = probe.cpuCores.coerceAtLeast(1),
            memoryBudgetBytes = memoryBudget,
            maxHeapBytes = heapBytes,
            recommendedQuality = recommended,
            reason = reason,
        )
    }

    fun estimatePhysicsMemoryBytes(
        particleCount: Int,
        liquidCount: Int,
        fluidNx: Int,
        fluidNy: Int,
        fluidNz: Int,
    ): Long {
        val pBytes = particleCount.coerceAtLeast(0).toLong() * 40L
        val lBytes = liquidCount.coerceAtLeast(0).toLong() * 96L
        val cells = fluidNx.coerceAtLeast(0).toLong() *
            fluidNy.coerceAtLeast(0).toLong() *
            fluidNz.coerceAtLeast(0).toLong()
        val fBytes = cells * 72L
        return pBytes + lBytes + fBytes
    }

    fun resolveQuality(
        requested: QualityTier,
        capability: ComputeCapability,
        estimatedBytes: Long = 0L,
    ): QualityResolution {
        val ordered = listOf(QualityTier.ULTRA, QualityTier.HIGH, QualityTier.MEDIUM, QualityTier.LOW)
        val startIndex = ordered.indexOf(requested).coerceAtLeast(0)
        val capIndex = ordered.indexOf(capability.recommendedQuality).coerceAtLeast(0)

        var chosenIndex = maxOf(startIndex, capIndex)
        if (estimatedBytes > 0L && estimatedBytes > capability.memoryBudgetBytes) {
            chosenIndex = maxOf(chosenIndex, ordered.indexOf(QualityTier.LOW))
        }

        while (chosenIndex < ordered.lastIndex) {
            val candidateBudget = budgetFor(ordered[chosenIndex])
            if (candidateBudget.cacheBudgetBytes <= capability.memoryBudgetBytes) {
                break
            }
            chosenIndex++
        }

        val actual = ordered[chosenIndex]
        val downgraded = actual != requested
        val reason = when {
            !downgraded -> "Running requested ${actual.displayName} quality on ${capability.selectedBackend.displayName}"
            estimatedBytes > capability.memoryBudgetBytes ->
                "Downgraded ${requested.displayName} to ${actual.displayName} due to memory budget (${capability.memoryBudgetBytes / (1024L * 1024L)} MB)"
            else ->
                "Downgraded ${requested.displayName} to ${actual.displayName} for ${capability.selectedBackend.displayName} (${capability.cpuCores} cores)"
        }

        return QualityResolution(
            requestedQuality = requested,
            actualQuality = actual,
            actualBackend = capability.selectedBackend,
            downgraded = downgraded,
            reason = reason,
            budget = budgetFor(actual),
        )
    }
}
