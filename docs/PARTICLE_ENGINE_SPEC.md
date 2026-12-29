# AbsentMotion — 3D Particle & VFX Engine Specification

## 1. Existing Baseline vs. Target Engine

### Existing (`shared/cpp/particles.h`, `shared/assets/effects/particles.json`)
- Namespace `am::particles` provides a single procedural effect with 9 kinds (`kSnow`, `kSparks`, `kConfetti`, `kBubbles`, `kDust`, `kHearts`, `kStars`, `kPetals`, `kLayer`), 4 emitter shapes (`kPoint`, `kLine`, `kArea`, `kOutline`), and 3 emission modes (`kContinuous`, `kBurst`, `kBeats`).
- Uses simple per-frame parameters (`gravity`, `wind`, `drag`, `swirl`, `zSpeed`, `perspective`).
- No composable force fields, no 3D colliders, no fluid/smoke solvers, no Kotlin simulation API, no frame seek cache, and no quality profile selector.

### Target (`shared/kotlin/app/absentmotion/vfx/` & `vfx/physics/`)
A deterministic, pure-Kotlin 3D particle and physics core designed to run identically on JVM unit tests and Android, with clean capability detection for future native/GPU acceleration.

---

## 2. Core Data Model (`app.absentmotion.vfx`)

### 2.1 Math Primitives (`VfxTypes.kt`)
- `Vec3(x: Float, y: Float, z: Float)`: immutable value class/data class with vector arithmetic, `lengthSq()`, `length()`, `normalized()`, `dot()`, `cross()`, `lerp()`, `clampLength()`.
- `VfxColorStop(t: Float, argb: Int)` and `VfxCurveKey(t: Float, value: Float)` for over-lifetime interpolation.
- `VfxRng(seed: Long)`: deterministic SplitMix64/xorshift PRNG so every particle simulation is 100% reproducible given `(config, seed, timeSec)`.

### 2.2 Particle Representation
```kotlin
data class VfxParticle(
    val id: Long,
    val pos: Vec3,
    val vel: Vec3,
    val colorArgb: Int,
    val size: Float,
    val age: Float,
    val maxAge: Float,
    val rotation: Float = 0f,
    val angularVel: Float = 0f,
    val mass: Float = 1f,
    val alive: Boolean = true,
) {
    val lifeRatio: Float get() = if (maxAge > 0f) (age / maxAge).coerceIn(0f, 1f) else 1f
}
```

### 2.3 Emitters (`ParticleEmitter.kt`)
Supported `EmitterShape`:
- `POINT`: emits at `origin`.
- `LINE(halfLength, axis)`: uniform segment sampling.
- `SPHERE(radius, shellOnly)`: uniform volume or surface sampling.
- `BOX(halfExtents)`: axis-aligned volume sampling.
- `CONE(radius, angleDeg, height)`: directional cone emission.
- `RING(radius, thickness)`: toroidal/circle emission.

Supported `EmissionMode`:
- `CONTINUOUS(ratePerSec)`
- `BURST(count, burstTimesSec)`
- `BEAT_SYNC(countPerBeat, beatTimesSec)`

### 2.4 Lifecycle & Over-Lifetime Curves (`ParticleLifecycle.kt`)
- Age progression, culling when `age >= maxAge`, deterministic pool recycling.
- Size over life (`List<VfxCurveKey>`).
- Opacity over life (`fadeIn`, `fadeOut`, curve keys).
- Color over life (`List<VfxColorStop>` in ARGB with linear-safe channel interpolation).
- Speed damping/drag and angular spin integration.

### 2.5 Built-In Presets (`ParticlePresets.kt`)
Deterministic named presets: `snow`, `sparks`, `confetti`, `fire_embers`, `magic_dust`, `rain`, `bubbles`, `smoke_plume`, `liquid_splash`, `shockwave`.

### 2.6 Frame Cache (`ParticleCache.kt`)
- LRU snapshot cache keyed by `(configHash, frameIndex)` with configurable byte budget derived from `VfxQualityProfile`.
- Enables O(1) scrubbing for recently visited frames and nearest-keyframe rewind on forward seeks.

### 2.7 XML Serialization (`ParticleXml.kt`)
- Round-trips `ParticleSystemConfig` to/from AbsentMotion's native `XmlNode` format (`<vfxParticles ...>` child node) so particle layers live natively inside `Scene` XML files without breaking Alight import compatibility.

---

## 3. Physics & Fluid Solvers (`app.absentmotion.vfx.physics`)

### 3.1 Forces (`VfxForces.kt`)
All forces implement `ForceField`:
- `GravityForce(accel: Vec3)`
- `RadialForce(center: Vec3, strength: Float, falloff: Float)` (attract/repel)
- `VortexForce(center: Vec3, axis: Vec3, strength: Float, inwardPull: Float)`
- `DragForce(coefficient: Float)`
- `TurbulenceForce(strength: Float, frequency: Float, octaves: Int)`

### 3.2 3D Wind Vector Field (`WindField3D.kt`)
- Combines directional base wind, sinusoidal gust envelope, and divergence-free 3D curl-noise approximation sampled at `(pos, timeSec)`.
- Deterministic and allocation-light.

### 3.3 Colliders (`VfxColliders.kt`)
All colliders implement `VfxCollider`:
- `PlaneCollider(point, normal, restitution, friction)`
- `SphereCollider(center, radius, restitution, friction)`
- `BoxCollider(center, halfExtents, restitution, friction)`
- `CapsuleCollider(a, b, radius, restitution, friction)`
Returns `ColliderHit(correctedPos, correctedVel, normal, impulse)` on penetration.

### 3.4 Liquid Solver (`LiquidSolver.kt`)
- CPU Position-Based Fluids (PBF) / SPH-style solver using a spatial hash grid for neighbor queries.
- Computes rest-density constraint, pressure correction, viscosity damping (XSPH), and optional surface boundary clamping.
- Deterministic step loop bounded by `VfxQualityProfile.maxLiquidParticles` and `substeps`.

### 3.5 Smoke & Fire Fluid Solver (`FluidSolver.kt`)
- 2D/3D Eulerian Stable Fluids grid (`density`, `temperature`, `velocity`).
- Substeps: external force/buoyancy + emitter injection → diffusion (Gauss-Seidel) → projection (divergence-free pressure solve) → semi-Lagrangian advection.
- Safe clamping against NaN/Inf and CFL velocity caps.

### 3.6 Capability Detection & Quality Profiles
- `ComputeCapability.kt`: detects runtime backend (`CPU_KOTLIN`, `CPU_NATIVE`, `GLES_COMPUTE`, `VULKAN_COMPUTE`). Never lies about GPU availability on headless JVM or unsupported devices.
- `VfxQualityProfile.kt`:
  | Profile | Max Particles | Substeps | Fluid Grid | Cache Budget |
  |---|---|---|---|---|
  | `LOW` | 500 | 1 | 16³ / 32² | 4 MB |
  | `MEDIUM` | 2,500 | 2 | 24³ / 48² | 12 MB |
  | `HIGH` | 10,000 | 3 | 32³ / 64² | 32 MB |
  | `ULTRA` | 50,000 | 4 | 48³ / 96² | 64 MB |

---

## 4. Particle Editor UI (`shared/kotlin/app/absentmotion/ui/vfx/`)
- Strictly uses `Am.*` palette tokens from `ui/theme/Am.kt` (no hardcoded brand hex colors).
- Components: `ParticleEditorScreen`, `EmitterInspector`, `ForceFieldInspector`, `PresetBrowserSheet`, `VfxViewportOverlay`, `QualityStatusBar`.
- Displays active compute backend honestly (e.g., `CPU (Kotlin)` vs `Vulkan Compute`).
