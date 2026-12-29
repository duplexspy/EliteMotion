# AbsentMotion — Performance Strategy

## 1. Guiding Principles
1. **Deterministic CPU Baseline First**: All VFX and fluid math must be bounded, allocation-light, and deterministic on JVM/ART CPU before introducing GPU compute paths.
2. **Graceful Degradation**: Automatically cap particle counts, substeps, and fluid grid resolution via `VfxQualityProfile` (`LOW` / `MEDIUM` / `HIGH` / `ULTRA`).
3. **Zero Unbounded Growth**: Enforce hard caps on particle pools, cache byte budgets, MCP command logs (`MAX_LOG_ENTRIES`), request body sizes (`MAX_BODY_BYTES = 4 MB`), and undo stacks.

---

## 2. Particle Engine & Physics Optimization

### 2.1 Memory Layout & Allocation Control
- Prefer primitive `FloatArray` / flat buffers inside hot solver loops (`LiquidSolver`, `FluidSolver`) to avoid per-particle heap churn and GC pauses on Android.
- Expose immutable `VfxParticle` snapshots at the public API boundary (`snapshot()`) for safe Compose UI reads and testing.
- Recycle dead particles inside fixed-capacity pools capped by `VfxQualityProfile.maxParticles`.

### 2.2 Spatial Hashing for Collisions & Liquids
- `LiquidSolver` uses a uniform spatial hash grid (`cellSize = smoothingRadius`) so neighbor lookup is O(k) amortized instead of O(n²).
- Bound max neighbors per particle and max substeps per frame to prevent worst-case frame spikes.

### 2.3 Stable Fluids Grid Budgets
| Profile | 2D Grid | 3D Grid | Pressure Iterations | Max Liquid Particles | Max Particles |
|---|---|---|---|---|---|
| `LOW` | 32×32 | 16³ | 8 | 200 | 500 |
| `MEDIUM` | 48×48 | 24³ | 12 | 600 | 2,500 |
| `HIGH` | 64×64 | 32³ | 16 | 1,500 | 10,000 |
| `ULTRA` | 96×96 | 48³ | 24 | 4,000 | 50,000 |

### 2.4 Caching & Timeline Scrubbing
- `ParticleCache` stores keyed frame snapshots with LRU eviction bounded by `maxCacheBytes` (4 MB–64 MB by profile).
- Seeking backward uses the nearest cached keyframe before `targetTime` instead of simulating from `t = 0` every time.
- Cache keys include config hash + seed so parameter edits cleanly invalidate stale frames.

### 2.5 Future GPU Compute Path (`[HW]`)
- `shared/cpp/CMakeLists.txt` already links `vulkan`, `EGL`, `GLESv3`, and `ncnn` (with `NCNN_VULKAN` + `NCNN_SIMPLEVK`).
- Future Wave 4 compute shaders will accelerate:
  1. Particle integration & force evaluation for >10k particles.
  2. Prefix-sum spatial grid sort for SPH/PBF liquids.
  3. Ping-pong 2D/3D texture advection & Jacobi pressure solve for smoke/fire.
- `ComputeCapability` must only advertise `VULKAN_COMPUTE` / `GLES_COMPUTE` when verified on real device drivers.

---

## 3. MCP Server & Adapter Performance
- **Non-blocking async jobs**: Long operations (exports, AI inference, VFX cache baking) run via `McpJobManager` so HTTP requests return immediately with `jobId`.
- **Immutable scene snapshots**: `McpTransactionManager` leverages structural sharing in `XmlNode` for cheap rollback checkpoints.
- **Compact previews**: `export_preview` / `preview.render_frame` enforces `maxSide` (`64..1280`) and JPEG quality (`10..100`) to keep base64 payloads fast over loopback/LAN.
- **Schema lookup**: `McpRegistry` indexes commands in a `HashMap<String, McpCommandSpec>` for O(1) dispatch.
