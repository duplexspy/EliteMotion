# AbsentMotion — Testing Strategy

## 1. Existing Verification Gates in Repository
Verified on this workspace from board #52:
1. `python3 tools/comment_check.py` — Enforces repository zero-comment convention in Kotlin/C++.
2. `python3 tools/effect_lint.py` — Validates all effect JSON definitions in `shared/assets/effects/`.
3. `sh tools/tool_js.sh --lib` — QuickJS custom tool runtime checks.
4. `sh tools/tool_wasm.sh` — WebAssembly runtime & mutation fuzz checks.
5. `sh tools/tool_verify_check.sh` — Custom tool verification checks.
6. `./gradlew --no-daemon :app:compileFossDebugKotlin` — Compiles shared + Android Kotlin with `-Werror` (0 warnings allowed).
7. `./gradlew --no-daemon :app:testFossDebugUnitTest` — Executes JVM unit tests (note: 58 host/optional native-lib tests are skipped on headless VMs without prebuilt host libs).

---

## 2. Wave 2 Unit Test Plan (Pure JVM, Deterministic, No GPU Required)

### 2.1 3D Particle Engine Tests (`vfx/`)
- **Determinism**: Identical `(config, seed, timeSec)` produces identical particle positions, velocities, colors, and counts across runs.
- **Emitter shapes**: Verify emitted particles lie within bounds of `POINT`, `LINE`, `SPHERE` (volume & shell), `BOX`, `CONE`, `RING`.
- **Emission modes**: `CONTINUOUS` rate matches expected count ± tolerance; `BURST` fires strictly at `burstTimesSec`; `BEAT_SYNC` aligns with `beatTimesSec`.
- **Lifecycle**: Particles age, interpolate size/opacity/color curves, and deactivate cleanly at `age >= maxAge`.
- **Presets**: Every preset in `ParticlePresets` initializes cleanly and steps without `NaN` or `Infinity`.
- **Cache**: `ParticleCache` hits on repeated frames, evicts LRU entries under budget pressure, and invalidates on config change.
- **XML Round-Trip**: `ParticleXml.decode(ParticleXml.encode(cfg)) == cfg` for all emitter shapes, curves, and preset configs.

### 2.2 Physics & Fluid Solver Tests (`vfx/physics/`)
- **Forces**: Gravity accelerates along `-Y` (or configured axis); radial force attracts/repels with distance falloff; vortex imparts tangential velocity; drag monotonically reduces speed; turbulence stays finite and bounded.
- **Wind 3D Vector Field**: Deterministic sampling at `(pos, timeSec)`, gust modulation, no `NaN`/`Inf`.
- **Colliders**: `Plane`, `Sphere`, `Box`, and `Capsule` resolve penetrating particles outside the surface, reflect normal velocity by `restitution`, and damp tangential velocity by `friction`.
- **Liquid Solver (PBF/SPH)**: Maintains bounded particle positions, finite densities, reduces severe overlap under gravity, and respects `VfxQualityProfile` caps.
- **Fluid Solver (Stable Fluids)**: Density diffuses and advects smoothly, velocity remains CFL-clamped, zero `NaN`/`Inf` after 100+ steps.
- **Capability & Quality**: `ComputeCapability.detect()` accurately reports `CPU_KOTLIN` on headless JVM; quality profiles monotonically increase caps from `LOW` to `ULTRA`.

### 2.3 Universal MCP Core Tests (`mcp/`)
- **Registry completeness**: Verifies **>= 114** unique commands across all 12 groups (`A`–`L`), with valid schemas and descriptions.
- **Schema export**: MCP, OpenAI, Gemini, and OpenAPI exports serialize cleanly with valid JSON structure.
- **Validator**: Rejects missing required args, unknown args (`additionalProperties: false`), wrong types, out-of-range numbers, invalid enums, regex mismatches, and array bound violations.
- **Envelope**: Every success and error path returns a valid `McpEnvelope` with `schemaVersion`, `ok`, `command`, `data`/`error`, and `meta`.
- **JobManager**: Tests `submit` → `RUNNING` → `SUCCEEDED`, failure handling → `FAILED`, and cooperative cancellation → `CANCELLED`.
- **TransactionManager**: Tests `begin` → multiple edits → `rollback` restores exact original state; `commit` persists changes; invalid `txId` returns error.

### 2.4 MCP Adapters Tests (`mcp/adapters/`)
- Tests real `Scene`/`Layer`/`Keyframe`/`EffectCatalog` adapters end-to-end without `InMemoryMcpCommandHandler`.
- Verifies honest `CAPABILITY_UNAVAILABLE` error responses when Android `Context`, native AI models, or GPU rendering are unavailable in headless JVM tests.
- Verifies `VfxAdapter` creates systems, adds forces/colliders, steps previews, and bakes cache via `McpJobManager`.

### 2.5 UI Tests (`ui/vfx/`)
- Pure state/logic checks for inspector formatting, preset filtering, and `Am.*` palette token usage (no hardcoded brand hex strings).

---

## 3. Manual / On-Device Hardware Tests (`[HW]`)
- Verify `AndroidMcpService` binds to `AdapterHub` and serves real rendered frames over `/preview.png` (not `TinyPng` placeholder).
- Verify thermal stability and frame times across Low/Mid/High Android devices under `LOW`, `MEDIUM`, `HIGH`, and `ULTRA` profiles.
- Verify Vulkan/GLES3 compute fallback behavior when device drivers reject compute pipelines.
