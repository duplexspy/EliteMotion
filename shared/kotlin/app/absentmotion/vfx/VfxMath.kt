package app.absentmotion.vfx

import kotlin.math.PI
import kotlin.math.acos
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

data class Vec3(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f) {
    operator fun plus(other: Vec3): Vec3 = Vec3(x + other.x, y + other.y, z + other.z)
    operator fun minus(other: Vec3): Vec3 = Vec3(x - other.x, y - other.y, z - other.z)
    operator fun unaryMinus(): Vec3 = Vec3(-x, -y, -z)
    operator fun times(scalar: Float): Vec3 = Vec3(x * scalar, y * scalar, z * scalar)
    operator fun div(scalar: Float): Vec3 = if (scalar != 0f) Vec3(x / scalar, y / scalar, z / scalar) else ZERO

    fun lengthSq(): Float = x * x + y * y + z * z

    fun length(): Float = sqrt(lengthSq())

    fun normalized(): Vec3 {
        val len = length()
        return if (len > 1e-6f) Vec3(x / len, y / len, z / len) else ZERO
    }

    fun dot(other: Vec3): Float = x * other.x + y * other.y + z * other.z

    fun cross(other: Vec3): Vec3 = Vec3(
        y * other.z - z * other.y,
        z * other.x - x * other.z,
        x * other.y - y * other.x,
    )

    fun lerp(other: Vec3, t: Float): Vec3 = Vec3(
        x + (other.x - x) * t,
        y + (other.y - y) * t,
        z + (other.z - z) * t,
    )

    fun clampLength(maxLen: Float): Vec3 {
        if (maxLen <= 0f) return ZERO
        val lenSq = lengthSq()
        return if (lenSq > maxLen * maxLen) {
            val scale = maxLen / sqrt(lenSq)
            Vec3(x * scale, y * scale, z * scale)
        } else {
            this
        }
    }

    fun distanceTo(other: Vec3): Float = (this - other).length()

    fun distanceSqTo(other: Vec3): Float = (this - other).lengthSq()

    fun isFinite(): Boolean = x.isFinite() && y.isFinite() && z.isFinite()

    fun sanitized(): Vec3 = Vec3(
        if (x.isFinite()) x else 0f,
        if (y.isFinite()) y else 0f,
        if (z.isFinite()) z else 0f,
    )

    companion object {
        val ZERO = Vec3(0f, 0f, 0f)
        val ONE = Vec3(1f, 1f, 1f)
        val UP = Vec3(0f, 1f, 0f)
        val DOWN = Vec3(0f, -1f, 0f)
        val RIGHT = Vec3(1f, 0f, 0f)
        val FORWARD = Vec3(0f, 0f, 1f)
    }
}

data class Quat(val x: Float = 0f, val y: Float = 0f, val z: Float = 0f, val w: Float = 1f) {
    operator fun times(other: Quat): Quat = Quat(
        w * other.x + x * other.w + y * other.z - z * other.y,
        w * other.y - x * other.z + y * other.w + z * other.x,
        w * other.z + x * other.y - y * other.x + z * other.w,
        w * other.w - x * other.x - y * other.y - z * other.z,
    )

    fun lengthSq(): Float = x * x + y * y + z * z + w * w

    fun normalized(): Quat {
        val len = sqrt(lengthSq())
        return if (len > 1e-6f) Quat(x / len, y / len, z / len, w / len) else IDENTITY
    }

    fun conjugate(): Quat = Quat(-x, -y, -z, w)

    fun rotate(v: Vec3): Vec3 {
        val qx = x
        val qy = y
        val qz = z
        val qw = w
        val tx = 2f * (qy * v.z - qz * v.y)
        val ty = 2f * (qz * v.x - qx * v.z)
        val tz = 2f * (qx * v.y - qy * v.x)
        return Vec3(
            v.x + qw * tx + (qy * tz - qz * ty),
            v.y + qw * ty + (qz * tx - qx * tz),
            v.z + qw * tz + (qx * ty - qy * tx),
        )
    }

    fun slerp(other: Quat, t: Float): Quat {
        var dot = x * other.x + y * other.y + z * other.z + w * other.w
        var ox = other.x
        var oy = other.y
        var oz = other.z
        var ow = other.w
        if (dot < 0f) {
            dot = -dot
            ox = -ox
            oy = -oy
            oz = -oz
            ow = -ow
        }
        val clampedDot = dot.coerceIn(-1f, 1f)
        if (clampedDot > 0.9995f) {
            return Quat(
                x + (ox - x) * t,
                y + (oy - y) * t,
                z + (oz - z) * t,
                w + (ow - w) * t,
            ).normalized()
        }
        val theta0 = acos(clampedDot)
        val theta = theta0 * t
        val sinTheta = sin(theta)
        val sinTheta0 = sin(theta0)
        val s0 = cos(theta) - clampedDot * sinTheta / sinTheta0
        val s1 = sinTheta / sinTheta0
        return Quat(
            s0 * x + s1 * ox,
            s0 * y + s1 * oy,
            s0 * z + s1 * oz,
            s0 * w + s1 * ow,
        ).normalized()
    }

    companion object {
        val IDENTITY = Quat(0f, 0f, 0f, 1f)

        fun fromAxisAngle(axis: Vec3, radians: Float): Quat {
            val n = axis.normalized()
            val half = radians * 0.5f
            val s = sin(half)
            return Quat(n.x * s, n.y * s, n.z * s, cos(half))
        }

        fun fromEuler(pitchRad: Float, yawRad: Float, rollRad: Float): Quat {
            val cx = cos(pitchRad * 0.5f)
            val sx = sin(pitchRad * 0.5f)
            val cy = cos(yawRad * 0.5f)
            val sy = sin(yawRad * 0.5f)
            val cz = cos(rollRad * 0.5f)
            val sz = sin(rollRad * 0.5f)
            return Quat(
                sx * cy * cz - cx * sy * sz,
                cx * sy * cz + sx * cy * sz,
                cx * cy * sz - sx * sy * cz,
                cx * cy * cz + sx * sy * sz,
            ).normalized()
        }

        fun fromToRotation(from: Vec3, to: Vec3): Quat {
            val a = from.normalized()
            val b = to.normalized()
            if (a == Vec3.ZERO || b == Vec3.ZERO) return IDENTITY
            val d = a.dot(b)
            if (d >= 0.9999f) return IDENTITY
            if (d <= -0.9999f) {
                val ortho = if (kotlin.math.abs(a.x) < 0.9f) Vec3.RIGHT else Vec3.UP
                return fromAxisAngle(a.cross(ortho), PI.toFloat())
            }
            val c = a.cross(b)
            return Quat(c.x, c.y, c.z, 1f + d).normalized()
        }
    }
}

class Mat4(private val m: FloatArray) {
    init {
        require(m.size == 16)
    }

    operator fun get(col: Int, row: Int): Float = m[col * 4 + row]

    fun rawArray(): FloatArray = m.copyOf()

    operator fun times(other: Mat4): Mat4 {
        val out = FloatArray(16)
        for (c in 0 until 4) {
            for (r in 0 until 4) {
                out[c * 4 + r] =
                    m[0 * 4 + r] * other.m[c * 4 + 0] +
                    m[1 * 4 + r] * other.m[c * 4 + 1] +
                    m[2 * 4 + r] * other.m[c * 4 + 2] +
                    m[3 * 4 + r] * other.m[c * 4 + 3]
            }
        }
        return Mat4(out)
    }

    fun transformPoint(p: Vec3): Vec3 = Vec3(
        m[0] * p.x + m[4] * p.y + m[8] * p.z + m[12],
        m[1] * p.x + m[5] * p.y + m[9] * p.z + m[13],
        m[2] * p.x + m[6] * p.y + m[10] * p.z + m[14],
    )

    fun transformDirection(d: Vec3): Vec3 = Vec3(
        m[0] * d.x + m[4] * d.y + m[8] * d.z,
        m[1] * d.x + m[5] * d.y + m[9] * d.z,
        m[2] * d.x + m[6] * d.y + m[10] * d.z,
    )

    fun translation(): Vec3 = Vec3(m[12], m[13], m[14])

    override fun equals(other: Any?): Boolean = other is Mat4 && m.contentEquals(other.m)

    override fun hashCode(): Int = m.contentHashCode()

    companion object {
        val IDENTITY = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                0f, 0f, 0f, 1f,
            ),
        )

        fun translation(t: Vec3): Mat4 = Mat4(
            floatArrayOf(
                1f, 0f, 0f, 0f,
                0f, 1f, 0f, 0f,
                0f, 0f, 1f, 0f,
                t.x, t.y, t.z, 1f,
            ),
        )

        fun scale(s: Vec3): Mat4 = Mat4(
            floatArrayOf(
                s.x, 0f, 0f, 0f,
                0f, s.y, 0f, 0f,
                0f, 0f, s.z, 0f,
                0f, 0f, 0f, 1f,
            ),
        )

        fun rotation(q: Quat): Mat4 {
            val n = q.normalized()
            val xx = n.x * n.x
            val yy = n.y * n.y
            val zz = n.z * n.z
            val xy = n.x * n.y
            val xz = n.x * n.z
            val yz = n.y * n.z
            val wx = n.w * n.x
            val wy = n.w * n.y
            val wz = n.w * n.z
            return Mat4(
                floatArrayOf(
                    1f - 2f * (yy + zz), 2f * (xy + wz), 2f * (xz - wy), 0f,
                    2f * (xy - wz), 1f - 2f * (xx + zz), 2f * (yz + wx), 0f,
                    2f * (xz + wy), 2f * (yz - wx), 1f - 2f * (xx + yy), 0f,
                    0f, 0f, 0f, 1f,
                ),
            )
        }

        fun trs(translation: Vec3, rotation: Quat, scale: Vec3 = Vec3.ONE): Mat4 {
            val rot = rotation(rotation).m
            return Mat4(
                floatArrayOf(
                    rot[0] * scale.x, rot[1] * scale.x, rot[2] * scale.x, 0f,
                    rot[4] * scale.y, rot[5] * scale.y, rot[6] * scale.y, 0f,
                    rot[8] * scale.z, rot[9] * scale.z, rot[10] * scale.z, 0f,
                    translation.x, translation.y, translation.z, 1f,
                ),
            )
        }
    }
}

class SeededRng(seed: Long) {
    private var state: Long = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed

    fun reseed(seed: Long) {
        state = if (seed == 0L) 0x9E3779B97F4A7C15uL.toLong() else seed
    }

    fun snapshotState(): Long = state

    fun restoreState(saved: Long) {
        state = saved
    }

    fun nextLong(): Long {
        state += 0x9E3779B97F4A7C15uL.toLong()
        var z = state
        z = (z xor (z ushr 30)) * 0xBF58476D1CE4E5B9uL.toLong()
        z = (z xor (z ushr 27)) * 0x94D049BB133111EBuL.toLong()
        return z xor (z ushr 31)
    }

    fun nextInt(): Int = nextLong().toInt()

    fun nextInt(bound: Int): Int {
        if (bound <= 1) return 0
        val mask = 0x7FFFFFFF
        return (nextInt() and mask) % bound
    }

    fun nextFloat(): Float = ((nextLong() ushr 40).toInt()) * (1f / 16777216f)

    fun nextFloat(min: Float, max: Float): Float = min + (max - min) * nextFloat()

    fun nextSignedFloat(): Float = nextFloat() * 2f - 1f

    fun nextUnitVector(): Vec3 {
        val z = nextSignedFloat()
        val angle = nextFloat() * (2f * PI.toFloat())
        val r = sqrt((1f - z * z).coerceAtLeast(0f))
        return Vec3(r * cos(angle), r * sin(angle), z)
    }

    fun nextVectorInUnitSphere(): Vec3 {
        val dir = nextUnitVector()
        val radius = kotlin.math.cbrt(nextFloat().toDouble()).toFloat()
        return dir * radius
    }

    fun nextGaussian(): Float {
        val u1 = nextFloat().coerceAtLeast(1e-7f)
        val u2 = nextFloat()
        return sqrt(-2f * kotlin.math.ln(u1)) * cos(2f * PI.toFloat() * u2)
    }
}

object VfxColor {
    fun alpha(argb: Int): Int = (argb ushr 24) and 0xFF
    fun red(argb: Int): Int = (argb ushr 16) and 0xFF
    fun green(argb: Int): Int = (argb ushr 8) and 0xFF
    fun blue(argb: Int): Int = argb and 0xFF

    fun argb(a: Int, r: Int, g: Int, b: Int): Int =
        ((a.coerceIn(0, 255)) shl 24) or
            ((r.coerceIn(0, 255)) shl 16) or
            ((g.coerceIn(0, 255)) shl 8) or
            (b.coerceIn(0, 255))

    fun withAlpha(colorArgb: Int, opacity: Float): Int {
        val a = (opacity.coerceIn(0f, 1f) * 255f).toInt()
        return (a shl 24) or (colorArgb and 0x00FFFFFF)
    }

    fun lerp(c0: Int, c1: Int, t: Float): Int {
        val u = t.coerceIn(0f, 1f)
        val a = (alpha(c0) + (alpha(c1) - alpha(c0)) * u).toInt()
        val r = (red(c0) + (red(c1) - red(c0)) * u).toInt()
        val g = (green(c0) + (green(c1) - green(c0)) * u).toInt()
        val b = (blue(c0) + (blue(c1) - blue(c0)) * u).toInt()
        return argb(a, r, g, b)
    }

    fun sampleGradient(stops: List<VfxColorStop>, t: Float): Int {
        if (stops.isEmpty()) return 0xFFFFFFFF.toInt()
        val u = t.coerceIn(0f, 1f)
        if (u <= stops.first().t) return stops.first().argb
        if (u >= stops.last().t) return stops.last().argb
        for (i in 0 until stops.size - 1) {
            val a = stops[i]
            val b = stops[i + 1]
            if (u in a.t..b.t) {
                val span = b.t - a.t
                val local = if (span > 1e-6f) (u - a.t) / span else 0f
                return lerp(a.argb, b.argb, local)
            }
        }
        return stops.last().argb
    }
}

object VfxCurve {
    fun sample(keys: List<VfxCurveKey>, t: Float, defaultValue: Float): Float {
        if (keys.isEmpty()) return defaultValue
        val u = t.coerceIn(0f, 1f)
        if (u <= keys.first().t) return keys.first().value
        if (u >= keys.last().t) return keys.last().value
        for (i in 0 until keys.size - 1) {
            val a = keys[i]
            val b = keys[i + 1]
            if (u in a.t..b.t) {
                val span = b.t - a.t
                val local = if (span > 1e-6f) (u - a.t) / span else 0f
                return a.value + (b.value - a.value) * local
            }
        }
        return keys.last().value
    }
}
