# AbsentMotion (EliteMotion) — Implementation Roadmap

## 1. Status Legend
- `[DONE]` — Verified present in repository v6.0.0.
- `[PARTIAL]` — Exists in repo but incomplete, placeholder, or desktop-only.
- `[MISSING]` — Not yet implemented; scheduled for Wave 2+.
- `[HW]` — Requires physical Android GPU/Vulkan/GLES or prebuilt native libs.

---

## 2. Phase Breakdown

### Wave 1 — Repository Audit & Architecture (Current Phase)
- `[DONE]` Full read-only audit of `ai/`, `media/`, `model/`, `effects/`, `mcp/`, `tools/`, `physics/`, `shared/cpp/`, and `ui/theme/`.
- `[DONE]` Honest documentation of existing placeholders (`InMemoryMcpCommandHandler`, `TinyPng.renderPlaceholder`) and unwired `McpServiceRuntime.handlerProvider`.
- `[DONE]` All 7 architecture/roadmap/spec documents written under `docs/`.

### Wave 2 — Core Parallel Subsystems (Disjoint Ownership)

| Track | Package | Key Deliverables |
|---|---|---|
| **2A: 3D Particle Engine** | `shared/kotlin/app/absentmotion/vfx/` | `Vec3`, `VfxParticle`, emitter shapes (point, sphere, box, cone, ring, mesh/line), lifecycle & over-lifetime curves, built-in presets, deterministic frame cache, `XmlNode` round-trip codec. |
| **2B: Physics & Fluids** | `shared/kotlin/app/absentmotion/vfx/physics/` | Force fields (gravity, radial, vortex, turbulence, drag), 3D Wind Vector Field with curl noise, colliders (plane, sphere, box, capsule), PBF/SPH liquid solver (CPU), Eulerian Stable Fluids smoke/fire solver (CPU), `ComputeCapability` selector, `VfxQualityProfile`. |
| **2C: Universal MCP Core** | `shared/kotlin/app/absentmotion/mcp/` | 114+ command catalog across groups A–L, structured `McpEnvelope`, JSON Schema validator (nested types, bounds, enums, patterns, `oneOf`/defaults), `McpJobManager`, `McpTransactionManager`, `McpCapabilities`. |
| **2D: MCP Engine Adapters** | `shared/kotlin/app/absentmotion/mcp/adapters/` | Real adapters wrapping `Scene`/`Layer`/`Keyframe`, `EffectCatalog`, `MediaLibrary`, `AiTools`/`AiMark`, `ToolStore`/`ToolRuntime`/`ToolPolicy`, and `ParticleEngine`/`VfxAdapter` behind `AdapterHub`. Explicit `UNSUPPORTED_IN_HEADLESS` responses when Android `Context` or native GPU is absent. |
| **2E: 3D Particle Editor UI** | `shared/kotlin/app/absentmotion/ui/vfx/` | Compose UI strictly using `Am.*` palette tokens: `ParticleEditorScreen`, `EmitterInspector`, `ForceFieldInspector`, `PresetBrowserSheet`, `VfxViewportOverlay`, `QualityStatusBar`. |

### Wave 3 — Integration & Wiring
- `[MISSING]` Wire `McpServiceRuntime.handlerProvider` in `android/src/main/kotlin/app/absentmotion/MainActivity.kt` to `AdapterHub` backed by the active `EditorState` and `ProjectStore`.
- `[MISSING]` Replace `TinyPng.renderPlaceholder` fallback path with real frame capture via `EngineThread.stillPng` when engine is attached (retain explicit `isPlaceholder: true` metadata if fallback is triggered in headless tests).
- `[MISSING]` Integrate `ParticleXml` into `Scene` layer serialization and `NativeEngine` preview pass (`shared/cpp/particles.cpp` or JNI bridge).
- `[MISSING]` Unify PC stdio MCP (`pc/.../mcp/McpTools.kt`) onto the shared `McpCatalog` and `McpRegistry`.

### Wave 4 — Native GPU Acceleration & Verification (`[HW]`)
- `[HW]` Add optional Vulkan/GLES3 compute shader paths for large particle counts (100k+), SPH neighbor grid, and Stable Fluids advection/pressure solve.
- `[HW]` Benchmark memory, thermal throttling, and frame pacing across Low/Mid/High-tier Android devices.
- `[HW]` Keep CPU Kotlin fallback bit-identical within epsilon for automated CI regression testing.

---

## 3. Existing v6.0.0 Foundations Reused
- `[DONE]` Immutable `XmlNode` / `Scene` / `Layer` / `Keyframe` / `SpeedCurve` model.
- `[DONE]` 282 effect JSON definitions in `shared/assets/effects/` and `EffectCatalog`.
- `[DONE]` 28 AI files in `shared/kotlin/app/absentmotion/ai/` and 20 media files in `shared/kotlin/app/absentmotion/media/`.
- `[DONE]` `ToolStore`, `ToolRuntime`, `ToolPolicy` custom tool framework.
- `[DONE]` `AndroidMcpProtocol` (JSON-RPC 2.0, Bearer auth, Origin/Host checks) and `AndroidMcpServer` HTTP transport.
- `[PARTIAL]` `shared/cpp/particles.h`/`particles.cpp` (`am::particles` 2D/pseudo-3D baseline).
- `[PARTIAL]` `AndroidMcpTools.kt` (19 tools + `InMemoryMcpCommandHandler` + `TinyPng` placeholder).

---

## 4. Exit Criteria & Quality Gates
1. `python3 tools/comment_check.py` exits 0 (repository zero-comment convention in Kotlin/C++).
2. `python3 tools/effect_lint.py` exits 0 (0 errors).
3. `./gradlew --no-daemon :app:compileFossDebugKotlin` exits 0 with 0 warnings under `-Werror`.
4. `./gradlew --no-daemon :app:testFossDebugUnitTest` passes all new VFX, physics, MCP registry, adapter, and UI tests.
5. `sh tools/tool_verify_check.sh` passes all checks.
