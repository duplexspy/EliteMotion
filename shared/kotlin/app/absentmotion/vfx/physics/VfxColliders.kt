package app.absentmotion.vfx.physics

import kotlin.math.abs
import kotlin.math.sqrt

data class ColliderHit(
    val hit: Boolean,
    val correctedX: Float,
    val correctedY: Float,
    val correctedZ: Float,
    val velX: Float,
    val velY: Float,
    val velZ: Float,
    val normalX: Float,
    val normalY: Float,
    val normalZ: Float,
    val impulse: Float,
)

data class MeshAabb(
    val minX: Float,
    val minY: Float,
    val minZ: Float,
    val maxX: Float,
    val maxY: Float,
    val maxZ: Float,
)

sealed interface VfxCollider {
    val friction: Float
    val restitution: Float
    val adhesion: Float
    val velX: Float
    val velY: Float
    val velZ: Float

    fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit
}

private fun applyCollisionResponse(
    corrX: Float,
    corrY: Float,
    corrZ: Float,
    vx: Float,
    vy: Float,
    vz: Float,
    nx: Float,
    ny: Float,
    nz: Float,
    cVelX: Float,
    cVelY: Float,
    cVelZ: Float,
    restitution: Float,
    friction: Float,
    adhesion: Float,
    dt: Float,
): ColliderHit {
    val relVx = vx - cVelX
    val relVy = vy - cVelY
    val relVz = vz - cVelZ
    val vDotN = relVx * nx + relVy * ny + relVz * nz

    val e = restitution.coerceIn(0f, 1f)
    val mu = friction.coerceIn(0f, 1f)
    val adh = adhesion.coerceAtLeast(0f)

    var newRelVx = relVx
    var newRelVy = relVy
    var newRelVz = relVz
    var impulse = 0f

    if (vDotN < 0f) {
        val jn = -(1f + e) * vDotN
        impulse = jn
        val vnX = nx * vDotN
        val vnY = ny * vDotN
        val vnZ = nz * vDotN
        val vtX = relVx - vnX
        val vtY = relVy - vnY
        val vtZ = relVz - vnZ
        val tangentScale = (1f - mu).coerceIn(0f, 1f)
        newRelVx = vtX * tangentScale - vnX * e
        newRelVy = vtY * tangentScale - vnY * e
        newRelVz = vtZ * tangentScale - vnZ * e
    } else if (adh > 0f) {
        val pull = adh * dt.coerceAtLeast(0f)
        newRelVx -= nx * pull
        newRelVy -= ny * pull
        newRelVz -= nz * pull
    }

    val outVx = newRelVx + cVelX
    val outVy = newRelVy + cVelY
    val outVz = newRelVz + cVelZ

    return ColliderHit(
        hit = true,
        correctedX = if (corrX.isFinite()) corrX else 0f,
        correctedY = if (corrY.isFinite()) corrY else 0f,
        correctedZ = if (corrZ.isFinite()) corrZ else 0f,
        velX = if (outVx.isFinite()) outVx else 0f,
        velY = if (outVy.isFinite()) outVy else 0f,
        velZ = if (outVz.isFinite()) outVz else 0f,
        normalX = nx,
        normalY = ny,
        normalZ = nz,
        impulse = impulse,
    )
}

private fun noHit(px: Float, py: Float, pz: Float, vx: Float, vy: Float, vz: Float): ColliderHit {
    return ColliderHit(
        hit = false,
        correctedX = px,
        correctedY = py,
        correctedZ = pz,
        velX = vx,
        velY = vy,
        velZ = vz,
        normalX = 0f,
        normalY = 0f,
        normalZ = 0f,
        impulse = 0f,
    )
}

class PlaneCollider(
    val pointX: Float = 0f,
    val pointY: Float = 0f,
    val pointZ: Float = 0f,
    normalX: Float = 0f,
    normalY: Float = 1f,
    normalZ: Float = 0f,
    override val friction: Float = 0.2f,
    override val restitution: Float = 0.35f,
    override val adhesion: Float = 0f,
    override val velX: Float = 0f,
    override val velY: Float = 0f,
    override val velZ: Float = 0f,
) : VfxCollider {
    private val nx: Float
    private val ny: Float
    private val nz: Float

    init {
        val len = sqrt(normalX * normalX + normalY * normalY + normalZ * normalZ)
        if (len > 1e-6f) {
            nx = normalX / len
            ny = normalY / len
            nz = normalZ / len
        } else {
            nx = 0f
            ny = 1f
            nz = 0f
        }
    }

    override fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit {
        val r = radius.coerceAtLeast(0f)
        val dist = (px - pointX) * nx + (py - pointY) * ny + (pz - pointZ) * nz
        if (dist >= r) return noHit(px, py, pz, vx, vy, vz)
        val push = r - dist
        return applyCollisionResponse(
            corrX = px + nx * push,
            corrY = py + ny * push,
            corrZ = pz + nz * push,
            vx = vx,
            vy = vy,
            vz = vz,
            nx = nx,
            ny = ny,
            nz = nz,
            cVelX = velX,
            cVelY = velY,
            cVelZ = velZ,
            restitution = restitution,
            friction = friction,
            adhesion = adhesion,
            dt = dt,
        )
    }
}

class SphereCollider(
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val centerZ: Float = 0f,
    val radius: Float = 1f,
    override val friction: Float = 0.15f,
    override val restitution: Float = 0.4f,
    override val adhesion: Float = 0f,
    override val velX: Float = 0f,
    override val velY: Float = 0f,
    override val velZ: Float = 0f,
) : VfxCollider {
    override fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit {
        val combinedR = (this.radius + radius.coerceAtLeast(0f)).coerceAtLeast(1e-4f)
        val dx = px - centerX
        val dy = py - centerY
        val dz = pz - centerZ
        val distSq = dx * dx + dy * dy + dz * dz
        if (distSq >= combinedR * combinedR) return noHit(px, py, pz, vx, vy, vz)
        val dist = sqrt(distSq)
        val nx: Float
        val ny: Float
        val nz: Float
        if (dist > 1e-5f) {
            val inv = 1f / dist
            nx = dx * inv
            ny = dy * inv
            nz = dz * inv
        } else {
            nx = 0f
            ny = 1f
            nz = 0f
        }
        return applyCollisionResponse(
            corrX = centerX + nx * combinedR,
            corrY = centerY + ny * combinedR,
            corrZ = centerZ + nz * combinedR,
            vx = vx,
            vy = vy,
            vz = vz,
            nx = nx,
            ny = ny,
            nz = nz,
            cVelX = velX,
            cVelY = velY,
            cVelZ = velZ,
            restitution = restitution,
            friction = friction,
            adhesion = adhesion,
            dt = dt,
        )
    }
}

class BoxCollider(
    val centerX: Float = 0f,
    val centerY: Float = 0f,
    val centerZ: Float = 0f,
    val halfExtentX: Float = 1f,
    val halfExtentY: Float = 1f,
    val halfExtentZ: Float = 1f,
    override val friction: Float = 0.2f,
    override val restitution: Float = 0.35f,
    override val adhesion: Float = 0f,
    override val velX: Float = 0f,
    override val velY: Float = 0f,
    override val velZ: Float = 0f,
) : VfxCollider {
    override fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit {
        val r = radius.coerceAtLeast(0f)
        val ex = halfExtentX.coerceAtLeast(0f) + r
        val ey = halfExtentY.coerceAtLeast(0f) + r
        val ez = halfExtentZ.coerceAtLeast(0f) + r
        val lx = px - centerX
        val ly = py - centerY
        val lz = pz - centerZ
        val dx = ex - abs(lx)
        val dy = ey - abs(ly)
        val dz = ez - abs(lz)
        if (dx <= 0f || dy <= 0f || dz <= 0f) return noHit(px, py, pz, vx, vy, vz)

        var cx = px
        var cy = py
        var cz = pz
        var nx = 0f
        var ny = 0f
        var nz = 0f

        when {
            dx <= dy && dx <= dz -> {
                nx = if (lx >= 0f) 1f else -1f
                cx = centerX + nx * ex
            }
            dy <= dx && dy <= dz -> {
                ny = if (ly >= 0f) 1f else -1f
                cy = centerY + ny * ey
            }
            else -> {
                nz = if (lz >= 0f) 1f else -1f
                cz = centerZ + nz * ez
            }
        }

        return applyCollisionResponse(
            corrX = cx,
            corrY = cy,
            corrZ = cz,
            vx = vx,
            vy = vy,
            vz = vz,
            nx = nx,
            ny = ny,
            nz = nz,
            cVelX = velX,
            cVelY = velY,
            cVelZ = velZ,
            restitution = restitution,
            friction = friction,
            adhesion = adhesion,
            dt = dt,
        )
    }
}

class MeshAabbCollider(
    val boxes: List<MeshAabb>,
    override val friction: Float = 0.25f,
    override val restitution: Float = 0.3f,
    override val adhesion: Float = 0f,
    override val velX: Float = 0f,
    override val velY: Float = 0f,
    override val velZ: Float = 0f,
) : VfxCollider {
    private val overallMinX: Float
    private val overallMinY: Float
    private val overallMinZ: Float
    private val overallMaxX: Float
    private val overallMaxY: Float
    private val overallMaxZ: Float

    init {
        if (boxes.isEmpty()) {
            overallMinX = 0f
            overallMinY = 0f
            overallMinZ = 0f
            overallMaxX = 0f
            overallMaxY = 0f
            overallMaxZ = 0f
        } else {
            overallMinX = boxes.minOf { it.minX }
            overallMinY = boxes.minOf { it.minY }
            overallMinZ = boxes.minOf { it.minZ }
            overallMaxX = boxes.maxOf { it.maxX }
            overallMaxY = boxes.maxOf { it.maxY }
            overallMaxZ = boxes.maxOf { it.maxZ }
        }
    }

    override fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit {
        if (boxes.isEmpty()) return noHit(px, py, pz, vx, vy, vz)
        val r = radius.coerceAtLeast(0f)
        if (px < overallMinX - r || px > overallMaxX + r ||
            py < overallMinY - r || py > overallMaxY + r ||
            pz < overallMinZ - r || pz > overallMaxZ + r
        ) {
            return noHit(px, py, pz, vx, vy, vz)
        }

        var cx = px
        var cy = py
        var cz = pz
        var cvx = vx
        var cvy = vy
        var cvz = vz
        var hitAny = false
        var lastNx = 0f
        var lastNy = 0f
        var lastNz = 0f
        var totalImpulse = 0f

        for (i in boxes.indices) {
            val b = boxes[i]
            val minX = b.minX - r
            val maxX = b.maxX + r
            val minY = b.minY - r
            val maxY = b.maxY + r
            val minZ = b.minZ - r
            val maxZ = b.maxZ + r
            if (cx <= minX || cx >= maxX || cy <= minY || cy >= maxY || cz <= minZ || cz >= maxZ) continue

            val midX = (minX + maxX) * 0.5f
            val midY = (minY + maxY) * 0.5f
            val midZ = (minZ + maxZ) * 0.5f
            val hx = (maxX - minX) * 0.5f
            val hy = (maxY - minY) * 0.5f
            val hz = (maxZ - minZ) * 0.5f
            val lx = cx - midX
            val ly = cy - midY
            val lz = cz - midZ
            val dx = hx - abs(lx)
            val dy = hy - abs(ly)
            val dz = hz - abs(lz)

            var nx = 0f
            var ny = 0f
            var nz = 0f
            var outX = cx
            var outY = cy
            var outZ = cz
            when {
                dx <= dy && dx <= dz -> {
                    nx = if (lx >= 0f) 1f else -1f
                    outX = midX + nx * hx
                }
                dy <= dx && dy <= dz -> {
                    ny = if (ly >= 0f) 1f else -1f
                    outY = midY + ny * hy
                }
                else -> {
                    nz = if (lz >= 0f) 1f else -1f
                    outZ = midZ + nz * hz
                }
            }
            val res = applyCollisionResponse(
                corrX = outX,
                corrY = outY,
                corrZ = outZ,
                vx = cvx,
                vy = cvy,
                vz = cvz,
                nx = nx,
                ny = ny,
                nz = nz,
                cVelX = velX,
                cVelY = velY,
                cVelZ = velZ,
                restitution = restitution,
                friction = friction,
                adhesion = adhesion,
                dt = dt,
            )
            cx = res.correctedX
            cy = res.correctedY
            cz = res.correctedZ
            cvx = res.velX
            cvy = res.velY
            cvz = res.velZ
            lastNx = res.normalX
            lastNy = res.normalY
            lastNz = res.normalZ
            totalImpulse += res.impulse
            hitAny = true
        }

        return if (hitAny) {
            ColliderHit(true, cx, cy, cz, cvx, cvy, cvz, lastNx, lastNy, lastNz, totalImpulse)
        } else {
            noHit(px, py, pz, vx, vy, vz)
        }
    }
}

class BoundsCollider(
    val minX: Float = -10f,
    val minY: Float = 0f,
    val minZ: Float = -10f,
    val maxX: Float = 10f,
    val maxY: Float = 20f,
    val maxZ: Float = 10f,
    override val friction: Float = 0.1f,
    override val restitution: Float = 0.25f,
    override val adhesion: Float = 0f,
    override val velX: Float = 0f,
    override val velY: Float = 0f,
    override val velZ: Float = 0f,
) : VfxCollider {
    override fun resolve(
        px: Float,
        py: Float,
        pz: Float,
        vx: Float,
        vy: Float,
        vz: Float,
        radius: Float,
        dt: Float,
    ): ColliderHit {
        val r = radius.coerceAtLeast(0f)
        val loX = minX + r
        val hiX = maxX - r
        val loY = minY + r
        val hiY = maxY - r
        val loZ = minZ + r
        val hiZ = maxZ - r

        var cx = px
        var cy = py
        var cz = pz
        var cvx = vx
        var cvy = vy
        var cvz = vz
        var hit = false
        var lastNx = 0f
        var lastNy = 0f
        var lastNz = 0f
        var totalImpulse = 0f

        fun hitFace(pos: Float, nx: Float, ny: Float, nz: Float, setPos: (Float) -> Unit) {
            setPos(pos)
            val res = applyCollisionResponse(
                corrX = cx,
                corrY = cy,
                corrZ = cz,
                vx = cvx,
                vy = cvy,
                vz = cvz,
                nx = nx,
                ny = ny,
                nz = nz,
                cVelX = velX,
                cVelY = velY,
                cVelZ = velZ,
                restitution = restitution,
                friction = friction,
                adhesion = adhesion,
                dt = dt,
            )
            cvx = res.velX
            cvy = res.velY
            cvz = res.velZ
            lastNx = nx
            lastNy = ny
            lastNz = nz
            totalImpulse += res.impulse
            hit = true
        }

        if (loX <= hiX) {
            if (cx < loX) hitFace(loX, 1f, 0f, 0f) { cx = it }
            else if (cx > hiX) hitFace(hiX, -1f, 0f, 0f) { cx = it }
        }
        if (loY <= hiY) {
            if (cy < loY) hitFace(loY, 0f, 1f, 0f) { cy = it }
            else if (cy > hiY) hitFace(hiY, 0f, -1f, 0f) { cy = it }
        }
        if (loZ <= hiZ) {
            if (cz < loZ) hitFace(loZ, 0f, 0f, 1f) { cz = it }
            else if (cz > hiZ) hitFace(hiZ, 0f, 0f, -1f) { cz = it }
        }

        return if (hit) {
            ColliderHit(true, cx, cy, cz, cvx, cvy, cvz, lastNx, lastNy, lastNz, totalImpulse)
        } else {
            noHit(px, py, pz, vx, vy, vz)
        }
    }
}

class ColliderSet(private val colliders: MutableList<VfxCollider> = mutableListOf()) {
    fun add(collider: VfxCollider) {
        colliders.add(collider)
    }

    fun clear() {
        colliders.clear()
    }

    fun list(): List<VfxCollider> = colliders.toList()

    fun resolveAll(
        px: FloatArray,
        py: FloatArray,
        pz: FloatArray,
        vx: FloatArray,
        vy: FloatArray,
        vz: FloatArray,
        count: Int,
        dt: Float,
        particleRadius: Float = 0.05f,
        collisionFlags: ByteArray? = null,
    ): Int {
        if (count <= 0) return 0
        if (collisionFlags != null) {
            val clearCount = minOf(count, collisionFlags.size)
            for (i in 0 until clearCount) collisionFlags[i] = 0
        }
        if (colliders.isEmpty()) return 0

        var hitParticles = 0
        for (i in 0 until count) {
            var cx = px[i]
            var cy = py[i]
            var cz = pz[i]
            var cvx = vx[i]
            var cvy = vy[i]
            var cvz = vz[i]
            var collided = false
            for (cIdx in colliders.indices) {
                val res = colliders[cIdx].resolve(cx, cy, cz, cvx, cvy, cvz, particleRadius, dt)
                if (res.hit) {
                    cx = res.correctedX
                    cy = res.correctedY
                    cz = res.correctedZ
                    cvx = res.velX
                    cvy = res.velY
                    cvz = res.velZ
                    collided = true
                }
            }
            if (collided) {
                px[i] = cx
                py[i] = cy
                pz[i] = cz
                vx[i] = cvx
                vy[i] = cvy
                vz[i] = cvz
                if (collisionFlags != null && i < collisionFlags.size) {
                    collisionFlags[i] = 1
                }
                hitParticles++
            }
        }
        return hitParticles
    }
}
