package app.absentmotion.vfx

import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class EmitterSample(
    val position: Vec3,
    val direction: Vec3,
    val velocity: Vec3,
)

data class EvaluatedEmitterFrame(
    val origin: Vec3,
    val direction: Vec3,
    val ratePerSec: Float,
    val speedMin: Float,
    val speedMax: Float,
    val transform: Mat4,
)

class VfxEmitterSampler(
    private var config: EmitterConfig,
    private val transformProvider: AttachedTransformProvider? = null,
) {
    private var cumulativeAreas: FloatArray = FloatArray(0)
    private var totalArea: Float = 0f
    private var meshMin: Vec3 = Vec3.ZERO
    private var meshMax: Vec3 = Vec3.ZERO

    init {
        rebuildMeshCache()
    }

    fun updateConfig(newConfig: EmitterConfig) {
        val meshChanged = newConfig.meshTriangles !== config.meshTriangles
        config = newConfig
        if (meshChanged) {
            rebuildMeshCache()
        }
    }

    fun currentConfig(): EmitterConfig = config

    private fun rebuildMeshCache() {
        val tris = config.meshTriangles
        if (tris.isEmpty()) {
            cumulativeAreas = FloatArray(0)
            totalArea = 0f
            meshMin = Vec3.ZERO
            meshMax = Vec3.ZERO
            return
        }
        val areas = FloatArray(tris.size)
        var sum = 0f
        var minX = Float.POSITIVE_INFINITY
        var minY = Float.POSITIVE_INFINITY
        var minZ = Float.POSITIVE_INFINITY
        var maxX = Float.NEGATIVE_INFINITY
        var maxY = Float.NEGATIVE_INFINITY
        var maxZ = Float.NEGATIVE_INFINITY
        for (i in tris.indices) {
            val tri = tris[i]
            sum += tri.area().coerceAtLeast(0f)
            areas[i] = sum
            minX = minOf(minX, tri.a.x, tri.b.x, tri.c.x)
            minY = minOf(minY, tri.a.y, tri.b.y, tri.c.y)
            minZ = minOf(minZ, tri.a.z, tri.b.z, tri.c.z)
            maxX = maxOf(maxX, tri.a.x, tri.b.x, tri.c.x)
            maxY = maxOf(maxY, tri.a.y, tri.b.y, tri.c.y)
            maxZ = maxOf(maxZ, tri.a.z, tri.b.z, tri.c.z)
        }
        cumulativeAreas = areas
        totalArea = sum
        meshMin = Vec3(minX, minY, minZ)
        meshMax = Vec3(maxX, maxY, maxZ)
    }

    fun evaluateFrame(timeSec: Float): EvaluatedEmitterFrame {
        var origin = config.origin
        var direction = config.direction.normalized().let { if (it == Vec3.ZERO) Vec3.UP else it }
        var rate = config.ratePerSec
        var speedMin = config.speedMin
        var speedMax = config.speedMax

        if (config.type == EmitterType.ANIMATED && config.keyframes.isNotEmpty()) {
            val kf = interpolateKeyframe(config.keyframes, timeSec)
            origin = kf.origin
            direction = kf.direction.normalized().let { if (it == Vec3.ZERO) direction else it }
            if (kf.ratePerSec > 0f) rate = kf.ratePerSec
            if (kf.speed > 0f) {
                speedMin = kf.speed * 0.85f
                speedMax = kf.speed * 1.15f
            }
        }

        val baseTransform = Mat4.trs(origin, config.rotation)
        val attachedId = config.attachedTransformId
        val attachedTransform = if (config.type == EmitterType.OBJECT_ATTACHED && attachedId != null) {
            transformProvider?.transformFor(attachedId, timeSec) ?: baseTransform
        } else {
            baseTransform
        }

        val finalOrigin = attachedTransform.translation()
        val finalDir = attachedTransform.transformDirection(direction).normalized().let {
            if (it == Vec3.ZERO) Vec3.UP else it
        }
        return EvaluatedEmitterFrame(finalOrigin, finalDir, rate, speedMin, speedMax, attachedTransform)
    }

    fun sample(rng: SeededRng, timeSec: Float): EmitterSample {
        val frame = evaluateFrame(timeSec)
        val localPair = when (config.type) {
            EmitterType.POINT -> Pair(Vec3.ZERO, applySpread(config.direction, config.spreadAngleDeg, rng))
            EmitterType.DIRECTIONAL -> {
                val r = config.radius.coerceAtLeast(0f)
                val offset = if (r > 0f) {
                    val basis = buildBasis(config.direction)
                    val angle = rng.nextFloat() * (2f * PI.toFloat())
                    val dist = sqrt(rng.nextFloat()) * r
                    basis.first * (cos(angle) * dist) + basis.second * (sin(angle) * dist)
                } else {
                    Vec3.ZERO
                }
                Pair(offset, applySpread(config.direction, config.spreadAngleDeg, rng))
            }
            EmitterType.BOX -> sampleBox(rng, config.boxHalfExtents, config.shellOnly, config.direction, config.spreadAngleDeg)
            EmitterType.VOLUME -> sampleVolume(rng, config.boxHalfExtents, config.direction, config.spreadAngleDeg)
            EmitterType.SPHERE -> sampleSphere(rng, config.radius, config.innerRadius, config.shellOnly)
            EmitterType.CONE -> sampleCone(rng, config.radius, config.height, config.coneAngleDeg, config.direction)
            EmitterType.MESH_SURFACE -> sampleMeshSurface(rng)
            EmitterType.MESH_VOLUME -> sampleMeshVolume(rng)
            EmitterType.OBJECT_ATTACHED -> {
                val offset = if (config.radius > 0f) rng.nextVectorInUnitSphere() * config.radius else Vec3.ZERO
                Pair(offset, applySpread(config.direction, config.spreadAngleDeg, rng))
            }
            EmitterType.ANIMATED -> {
                val offset = if (config.radius > 0f) rng.nextVectorInUnitSphere() * config.radius else Vec3.ZERO
                Pair(offset, applySpread(config.direction, config.spreadAngleDeg, rng))
            }
        }

        val worldPos = frame.transform.transformPoint(localPair.first)
        val worldDir = frame.transform.transformDirection(localPair.second).normalized().let {
            if (it == Vec3.ZERO) frame.direction else it
        }
        val speed = rng.nextFloat(frame.speedMin, frame.speedMax.coerceAtLeast(frame.speedMin))
        val vel = worldDir * speed + config.emitterVelocity * config.velocityInheritance
        return EmitterSample(worldPos, worldDir, vel)
    }

    private fun sampleBox(
        rng: SeededRng,
        half: Vec3,
        shellOnly: Boolean,
        baseDir: Vec3,
        spreadDeg: Float,
    ): Pair<Vec3, Vec3> {
        val pos = if (!shellOnly) {
            Vec3(
                rng.nextSignedFloat() * half.x,
                rng.nextSignedFloat() * half.y,
                rng.nextSignedFloat() * half.z,
            )
        } else {
            val face = rng.nextInt(6)
            val rx = rng.nextSignedFloat() * half.x
            val ry = rng.nextSignedFloat() * half.y
            val rz = rng.nextSignedFloat() * half.z
            when (face) {
                0 -> Vec3(half.x, ry, rz)
                1 -> Vec3(-half.x, ry, rz)
                2 -> Vec3(rx, half.y, rz)
                3 -> Vec3(rx, -half.y, rz)
                4 -> Vec3(rx, ry, half.z)
                else -> Vec3(rx, ry, -half.z)
            }
        }
        return Pair(pos, applySpread(baseDir, spreadDeg, rng))
    }

    private fun sampleVolume(
        rng: SeededRng,
        half: Vec3,
        baseDir: Vec3,
        spreadDeg: Float,
    ): Pair<Vec3, Vec3> {
        val pos = Vec3(
            rng.nextSignedFloat() * half.x,
            rng.nextSignedFloat() * half.y,
            rng.nextSignedFloat() * half.z,
        )
        return Pair(pos, applySpread(baseDir, spreadDeg, rng))
    }

    private fun sampleSphere(
        rng: SeededRng,
        outerRadius: Float,
        innerRadius: Float,
        shellOnly: Boolean,
    ): Pair<Vec3, Vec3> {
        val dir = rng.nextUnitVector()
        val rOuter = outerRadius.coerceAtLeast(0f)
        val rInner = innerRadius.coerceIn(0f, rOuter)
        val r = if (shellOnly || rOuter <= rInner) {
            rOuter
        } else {
            val t = rng.nextFloat()
            val c0 = rInner * rInner * rInner
            val c1 = rOuter * rOuter * rOuter
            kotlin.math.cbrt((c0 + (c1 - c0) * t).toDouble()).toFloat()
        }
        return Pair(dir * r, dir)
    }

    private fun sampleCone(
        rng: SeededRng,
        radius: Float,
        height: Float,
        angleDeg: Float,
        direction: Vec3,
    ): Pair<Vec3, Vec3> {
        val axis = direction.normalized().let { if (it == Vec3.ZERO) Vec3.UP else it }
        val (right, forward) = buildBasis(axis)
        val h = if (config.shellOnly) 0f else rng.nextFloat() * height
        val spreadRad = (angleDeg.coerceIn(0f, 89f) * PI / 180.0).toFloat()
        val ringRadius = radius.coerceAtLeast(0f) + h * tan(spreadRad)
        val radialDist = if (config.shellOnly) ringRadius else sqrt(rng.nextFloat()) * ringRadius
        val phi = rng.nextFloat() * (2f * PI.toFloat())
        val radialOffset = right * (cos(phi) * radialDist) + forward * (sin(phi) * radialDist)
        val pos = axis * h + radialOffset
        val emitAngle = rng.nextFloat() * spreadRad
        val emitDir = (
            axis * cos(emitAngle) +
                (right * cos(phi) + forward * sin(phi)) * sin(emitAngle)
            ).normalized()
        return Pair(pos, emitDir)
    }

    private fun sampleMeshSurface(rng: SeededRng): Pair<Vec3, Vec3> {
        val tris = config.meshTriangles
        if (tris.isEmpty() || totalArea <= 1e-7f) {
            return Pair(Vec3.ZERO, applySpread(config.direction, config.spreadAngleDeg, rng))
        }
        val target = rng.nextFloat() * totalArea
        val idx = findTriangleIndex(target)
        val tri = tris[idx]
        var u = rng.nextFloat()
        var v = rng.nextFloat()
        if (u + v > 1f) {
            u = 1f - u
            v = 1f - v
        }
        val w = 1f - u - v
        val pos = tri.a * w + tri.b * u + tri.c * v
        val n = tri.normal().let { if (it == Vec3.ZERO) config.direction else it }
        return Pair(pos, applySpread(n, config.spreadAngleDeg, rng))
    }

    private fun sampleMeshVolume(rng: SeededRng): Pair<Vec3, Vec3> {
        val tris = config.meshTriangles
        if (tris.size < 4) {
            return sampleMeshSurface(rng)
        }
        val attempts = 24
        for (i in 0 until attempts) {
            val candidate = Vec3(
                rng.nextFloat(meshMin.x, meshMax.x),
                rng.nextFloat(meshMin.y, meshMax.y),
                rng.nextFloat(meshMin.z, meshMax.z),
            )
            if (isInsideMesh(candidate, tris)) {
                return Pair(candidate, applySpread(config.direction, config.spreadAngleDeg, rng))
            }
        }
        return sampleMeshSurface(rng)
    }

    private fun findTriangleIndex(targetArea: Float): Int {
        var lo = 0
        var hi = cumulativeAreas.lastIndex
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (cumulativeAreas[mid] < targetArea) {
                lo = mid + 1
            } else {
                hi = mid
            }
        }
        return lo
    }

    private fun isInsideMesh(point: Vec3, tris: List<MeshTriangle>): Boolean {
        var intersections = 0
        val rayDir = Vec3(1f, 0.137f, 0.271f).normalized()
        for (i in tris.indices) {
            if (rayIntersectsTriangle(point, rayDir, tris[i])) {
                intersections++
            }
        }
        return (intersections and 1) == 1
    }

    private fun rayIntersectsTriangle(origin: Vec3, dir: Vec3, tri: MeshTriangle): Boolean {
        val eps = 1e-6f
        val edge1 = tri.b - tri.a
        val edge2 = tri.c - tri.a
        val h = dir.cross(edge2)
        val a = edge1.dot(h)
        if (abs(a) < eps) return false
        val f = 1f / a
        val s = origin - tri.a
        val u = f * s.dot(h)
        if (u < 0f || u > 1f) return false
        val q = s.cross(edge1)
        val v = f * dir.dot(q)
        if (v < 0f || u + v > 1f) return false
        val t = f * edge2.dot(q)
        return t > eps
    }

    private fun applySpread(baseDir: Vec3, spreadAngleDeg: Float, rng: SeededRng): Vec3 {
        val axis = baseDir.normalized().let { if (it == Vec3.ZERO) Vec3.UP else it }
        if (spreadAngleDeg <= 0.01f) return axis
        val maxRad = (spreadAngleDeg.coerceIn(0f, 180f) * PI / 180.0).toFloat()
        val cosMin = cos(maxRad)
        val cosTheta = rng.nextFloat(cosMin, 1f)
        val sinTheta = sqrt((1f - cosTheta * cosTheta).coerceAtLeast(0f))
        val phi = rng.nextFloat() * (2f * PI.toFloat())
        val (right, forward) = buildBasis(axis)
        return (axis * cosTheta + (right * cos(phi) + forward * sin(phi)) * sinTheta).normalized()
    }

    private fun buildBasis(axis: Vec3): Pair<Vec3, Vec3> {
        val ref = if (abs(axis.y) < 0.9f) Vec3.UP else Vec3.RIGHT
        val right = axis.cross(ref).normalized()
        val forward = right.cross(axis).normalized()
        return Pair(right, forward)
    }

    private fun interpolateKeyframe(keyframes: List<EmitterKeyframe>, timeSec: Float): EmitterKeyframe {
        if (keyframes.size == 1 || timeSec <= keyframes.first().timeSec) return keyframes.first()
        if (timeSec >= keyframes.last().timeSec) return keyframes.last()
        for (i in 0 until keyframes.size - 1) {
            val a = keyframes[i]
            val b = keyframes[i + 1]
            if (timeSec in a.timeSec..b.timeSec) {
                val span = b.timeSec - a.timeSec
                val t = if (span > 1e-6f) (timeSec - a.timeSec) / span else 0f
                return EmitterKeyframe(
                    timeSec = timeSec,
                    origin = a.origin.lerp(b.origin, t),
                    direction = a.direction.lerp(b.direction, t).normalized(),
                    ratePerSec = a.ratePerSec + (b.ratePerSec - a.ratePerSec) * t,
                    speed = a.speed + (b.speed - a.speed) * t,
                )
            }
        }
        return keyframes.last()
    }
}
