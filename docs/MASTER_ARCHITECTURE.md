# AbsentMotion (EliteMotion) — Master Architecture

## 1. Purpose & Current Baseline

This document describes the **verified repository architecture** of AbsentMotion v6.0.0 (`versionCode=81`) in `/home/antigravity/AbsentMotion` and defines the target architecture, shared Kotlin package/interface contracts, and disjoint file ownership for Wave 2 parallel engineering:

1. **Real-Time 3D Particle & Physics VFX Engine** (`shared/kotlin/app/absentmotion/vfx/` and `vfx/physics/`)
2. **Universal MCP Command Engine** (`shared/kotlin/app/absentmotion/mcp/` and `mcp/adapters/`)
3. **3D Particle Editor UI** (`shared/kotlin/app/absentmotion/ui/vfx/`)

> **Honesty rule**: Every existing class and path listed below was inspected directly in the repo. Gaps, placeholder implementations, and hardware-dependent features are flagged explicitly.

---

## 2. Verified Existing Architecture (v6.0.0)

### 2.1 Core Data Model (`shared/kotlin/app/absentmotion/model/`)
The scene graph is an immutable XML-backed tree (`XmlNode`) wrapped in lightweight Kotlin types:
- [`Scene`](file:///home/antigravity/AbsentMotion/shared/kotlin/app/absentmotion/model/Scene.kt): `@JvmInline value class Scene(val node: XmlNode)` exposing `title`, `width`, `height`, `fps`, `bgColor`, `totalTime`, `depthOrder`, `pieceOrder`, `layers`, `media`, `bookmarks`, `bookmarkMarks`, `frameStart`/`frameAt`/`frameTime`/`frameEnd`.
- [`Layer`](file:///home/antigravity/AbsentMotion/shared/kotlin/app/absentmotion/model/Scene.kt): `data class Layer(val node: XmlNode, val t: Float = 0f, val snap: ClosedFloatingPointRange<Float> = t..t)` (defined at line 336 of `Scene.kt`; there is no separate `Layer.kt` file).
- [`Keyframes.kt`](file:///home/antigravity/AbsentMotion/shared/kotlin/app/absentmotion/model/Keyframes.kt): `Keyframe(t, v, e, gen, extra)`, `PropRef` (`Transform`, `Child`, `Property`, `Effect`), `KeyScope`, `Easing` (delegates non-bezier curves to `NativeEngine.ease`), `XmlNode.keyframes`, `XmlNode.isKeyframed`, `XmlNode.withKeyframes`.
- [`SpeedCurve.kt`](file:///home/antigravity/AbsentMotion/shared/kotlin/app/absentmotion/model/SpeedCurve.kt): `CurvePoint(u, speed, ease)`, `SpeedTicks`, `curveHeight`/`curveSpeed`, `speedAt`, `outline`, `moved`, `withPointNear`, `without`, `Layer.speedCurve()`.
- Other notable model files: `Bones.kt`, `CameraRig.kt`, `Crop.kt`, `CustomFps.kt`, `Datamosh.kt`, `DrawingModel.kt`, `Effects.kt`, `Expressions.kt`, `FeedbackTrail.kt`, `Media.kt`, `ModelLooks.kt`, `Motions.kt`, `NestedScenes.kt`, `Puppet.kt`, `ShapeCatalog.kt`, `SpriteController.kt`, `Styling.kt`, `SvgImport.kt`, `Text.kt`, `TimelineTracks.kt`, `ValueLinks.kt`, `VectorEdit.kt`, `VectorPaths.kt`, `VideoTiming.kt`, `XmlNode.kt`.

### 2.2 AI Subsystem (`shared/kotlin/app/absentmotion/ai/`)
Exists (28 Kotlin files):
- Core orchestration & metadata: `AiTools.kt` (`class AiTools(context, state, scope)`), `AiMark.kt` (`AiMark`, `Layer.withAiMark`), `AiDevice.kt`, `AiModels.kt`, `AiNative.kt`, `BundledModels.kt`.
- Visual AI: `AiEnhance.kt` (`EnhanceOptions`), `AiSmooth.kt` (`AiSmooth`), `AiVideo.kt`, `BestCutout.kt`, `CutoutFix.kt`, `CutoutFixWork.kt`, `DepthMap.kt`, `FixBrush.kt`, `FixFollow.kt`, `MatteRefine.kt`, `ObjectRemoval.kt`, `SplitLayers.kt`, `VideoBackground.kt`.
- Audio/Timing AI: `AiSound.kt`, `BeatModel.kt`, `Captions.kt` (`Word`, `Chunk`, `CaptionStyle`), `NoiseReduction.kt`, `SoundSplit.kt`, `SubtitleExport.kt`.
- Clip processing: `ClipReverse.kt`, `ClipSmooth.kt`.

### 2.3 Media Subsystem (`shared/kotlin/app/absentmotion/media/`)
Exists (20 Kotlin files):
- Library & decoding: `MediaLibrary.kt` (`MediaLibrary`, `ModelFacts`, `ModelFactsCache`, `DeviceMedia`), `MediaReader.kt`, `MediaBackend.kt`, `FrameReader.kt`, `DecodedFrames.kt`, `VideoDecoder.kt`, `VideoMetadata.kt`, `VideoColor.kt`, `VideoProxies.kt`, `VideoSources.kt`, `PreviewVideoStamp.kt`, `SmoothFrame.kt`, `Yuv.kt`.
- Formats: `GifDecoder.kt` (`GifError`, `GifSummary`, `GifDecoder`), `GifVideo.kt`.
- 3D Models: `Models.kt` (`Mesh`, `ModelMaterial`, `ModelSurface`, `ModelBone`, `MeshSkin`, `ModelDetail`, `ObjReader`, `GltfReader`).
- Tracking: `FaceDetector.kt`, `GlobalMotion.kt`, `MotionTracker.kt`, `ObjectTracker.kt`.

### 2.4 Effects Catalog & Assets
- `shared/kotlin/app/absentmotion/effects/`: `EffectCatalog.kt`, `EffectDefinition.kt`, `AddedEffects.kt`, `EffectAudio.kt`, `EffectRecommendations.kt`, `EffectSearch.kt`, `Palettes.kt`, `PresetFavourites.kt`.
- `shared/assets/effects/`: **282** effect JSON definitions (951 total files including assets; **622** thumbnails in `shared/assets/effects/thumb/`).
- Existing particle-adjacent assets: `particles.json` (native 2D/pseudo-3D procedural effect), `clouds.json`, `volumetricclouds.json`, `liquidglass.json`.

### 2.5 Existing Physics & Native C++ (`shared/kotlin/app/absentmotion/physics/`, `shared/cpp/`)
- Kotlin: only `PhysicsGeometry.kt` and `TextPhysics.kt` (no 3D particle/fluid/wind/collider engine yet).
- Native C++ (`shared/cpp/CMakeLists.txt`, C++20, NDK):
  - `amengine` links **Skia** (`SK_GANESH`, `SK_GRAPHITE`, `SK_VULKAN`, `SK_GL`), `vulkan`, `EGL`, `GLESv3`, `android`, `nativewindow`, `jnigraphics`, `mediandk`, plus `rnnoise`, `absent_bg`, `motion_tracker`, `face_detector`, `deep_filter`.
  - Existing particle engine: `shared/cpp/particles.h` / `particles.cpp` (`am::particles`) — supports 9 kinds (`kSnow`, `kSparks`, `kConfetti`, `kBubbles`, `kDust`, `kHearts`, `kStars`, `kPetals`, `kLayer`), 4 emitters (`kPoint`, `kLine`, `kArea`, `kOutline`), 3 emission modes (`kContinuous`, `kBurst`, `kBeats`), basic gravity/wind/drag/swirl/zSpeed/perspective. **Not** a full 3D emitter/collider/force-field/SPH/Eulerian fluid engine.
  - Other native libraries: `mp3lame`/`lame_jni`, `ampy` (`py_bridge.c`), `amtool` (`tool_core.c`, `tool_jni.c`, `tool_wasm.c`, QuickJS-NG), `whisper_jni` (CPU variants `fast`, `i8`), `absent_ai` (`ncnn` with `NCNN_VULKAN` + `NCNN_SIMPLEVK` + `rife_warp` compute shaders), `amffamp` (64-bit Android).

### 2.6 Custom Tools Subsystem (`shared/kotlin/app/absentmotion/tools/custom/`)
Exists (11 files):
- `ToolStore.kt` (`Review`, `InstalledTool`, `ToolStore`)
- `ToolRuntime.kt` (`ToolRuntime.execute` dispatching `js`, `wasm`, `python`, `shell`/`command`)
- `ToolPolicy.kt` (`ToolPolicy.Strict`, `ToolPolicy.Unrestricted`, `ToolPolicy.fromSettings`, `toJsLimits`)
- `ToolPackage.kt`, `ToolModels.kt`, `ToolJs.kt`, `ToolRun.kt`, `ToolTrust.kt`, `ToolNet.kt`, `ToolEvents.kt`, `ToolLogo.kt`.

### 2.7 Existing MCP Implementations (CRITICAL GAPS FLAGGED)
| Layer | Files | Status |
|---|---|---|
| Shared Protocol | `shared/kotlin/app/absentmotion/mcp/AndroidMcpProtocol.kt` | **Real** — JSON-RPC 2.0, versions `2024-11-05`/`2025-03-26`/`2025-06-18`, Bearer auth (constant-time), Origin/Host checks, `McpServerConfig`, `McpToolDef` (MCP/OpenAI/Gemini export). |
| Shared Tools & Dispatcher | `shared/kotlin/app/absentmotion/mcp/AndroidMcpTools.kt` | **Partial / Placeholder** — Defines only **19** tools. Uses **`InMemoryMcpCommandHandler`** (fake `"demo"` project, line 176) and **`TinyPng.renderPlaceholder`** (synthetic grid PNG, line 90, invoked line 492). No job manager, no transaction rollback, no capability discovery, no universal 114+ command registry. |
| Android HTTP Server | `android/src/main/kotlin/app/absentmotion/mcp/AndroidMcpServer.kt` | **Real** — Loopback/LAN socket HTTP server exposing `/health`, `/mcp`, `/preview.png`, `/schema`. |
| Android Foreground Service | `android/src/main/kotlin/app/absentmotion/mcp/AndroidMcpService.kt` | **Blocked on placeholder handler** — `McpServiceRuntime.handlerProvider` (line 46) is **never wired anywhere in `android/`** (verified via `rg`), so line 54 always falls back to `InMemoryMcpCommandHandler()`. |
| PC Stdio Server | `pc/src/main/kotlin/app/absentmotion/pc/mcp/McpServer.kt`, `McpProjects.kt`, `McpTools.kt`, `McpMain.kt` | **Real (separate)** — Stdio MCP server with ~20 tools backed by `ProjectStore` + `EngineThread` (real frame rendering). Not unified with Android's shared registry. |

### 2.8 Design System (`shared/kotlin/app/absentmotion/ui/theme/`)
- `Am.kt` defines `Palette` tokens (`TopBar`, `PreviewBg`, `TimelineBg`, `Panel`, `PanelInset`, `Button`, `Field`, `FieldHi`, `Chosen`, `Well`, `Deepest`, `Line`, `Accent`, `AccentLit`, `AccentGlow`, `OnDark`, `OnDarkDim`, `Caption`, `Faint`, `Warning`, etc.).
- Companion theme files: `Motion.kt`, `Themes.kt`, `UiFont.kt`, `WholeWords.kt`.

---

## 3. Target Architecture & Wave 2 Disjoint File Ownership

To enable conflict-free parallel implementation in Wave 2, every module has a strict directory owner and depends only on the shared contracts below.

| Wave 2 Package | Owner Scope | Must NOT Modify |
|---|---|---|
| `shared/kotlin/app/absentmotion/vfx/` | 3D Particle Engine core (`VfxTypes.kt`, `ParticleEmitter.kt`, `ParticleLifecycle.kt`, `ParticleEngine.kt`, `ParticlePresets.kt`, `ParticleCache.kt`, `ParticleXml.kt`) | `physics/`, `mcp/`, `ui/vfx/`, existing `model/` |
| `shared/kotlin/app/absentmotion/vfx/physics/` | Forces, Wind 3D Vector Field, Colliders, PBF/SPH Liquid Solver, Eulerian Stable Fluids Smoke/Fire Solver, GPU/CPU capability selector, Quality profiles (`VfxForces.kt`, `WindField3D.kt`, `VfxColliders.kt`, `LiquidSolver.kt`, `FluidSolver.kt`, `ComputeCapability.kt`, `VfxQualityProfile.kt`) | `vfx/*.kt` (outside `physics/`), `mcp/`, `ui/vfx/` |
| `shared/kotlin/app/absentmotion/mcp/` | Universal Command Registry (114+ commands, groups A–L), JSON Schema validator, `McpJobManager`, structured result envelope, transactions, capability discovery (`McpEnvelope.kt`, `McpRegistry.kt`, `McpCatalog.kt`, `McpJobManager.kt`, `McpTransactions.kt`, `McpCapabilities.kt`, `McpSchemaValidator.kt`) | `AndroidMcpProtocol.kt` breaking changes, `adapters/`, `vfx/`, `ui/vfx/` |
| `shared/kotlin/app/absentmotion/mcp/adapters/` | Real engine adapters implementing command execution interfaces (`ProjectAdapter.kt`, `TimelineAdapter.kt`, `EffectAdapter.kt`, `MediaAdapter.kt`, `AiAdapter.kt`, `ToolAdapter.kt`, `VfxAdapter.kt`, `AdapterHub.kt`) | `mcp/*.kt`, `vfx/`, `ui/vfx/` |
| `shared/kotlin/app/absentmotion/ui/vfx/` | 3D Particle Editor UI following `Am.*` palette (`ParticleEditorScreen.kt`, `EmitterInspector.kt`, `ForceFieldInspector.kt`, `PresetBrowserSheet.kt`, `VfxViewportOverlay.kt`, `QualityStatusBar.kt`) | `vfx/`, `mcp/`, existing `ui/editor/` |

---

## 4. Shared Wave 2 Interface Contracts

### 4.1 VFX Math & Particle State (`app.absentmotion.vfx`)
- `data class Vec3(val x: Float, val y: Float, val z: Float)` with `+`, `-`, `*`, `length()`, `normalized()`, `dot()`, `cross()`.
- `data class VfxParticle(val id: Long, val pos: Vec3, val vel: Vec3, val colorArgb: Int, val size: Float, val age: Float, val maxAge: Float, val rotation: Float, val angularVel: Float, val mass: Float, val alive: Boolean)`.
- `interface ParticleSimulation`: `step(dt: Float, timeSec: Float)`, `seek(timeSec: Float)`, `reset(seed: Long)`, `snapshot(): List<VfxParticle>`, `activeCount: Int`, `config: ParticleSystemConfig`.
- `interface ParticleXmlCodec`: `encode(config: ParticleSystemConfig): XmlNode`, `decode(node: XmlNode): ParticleSystemConfig`.

### 4.2 Physics Extension Points (`app.absentmotion.vfx.physics`)
- `interface ForceField`: `val id: String; val enabled: Boolean; fun sample(pos: Vec3, vel: Vec3, mass: Float, timeSec: Float): Vec3`.
- `interface VfxCollider`: `val id: String; val enabled: Boolean; val restitution: Float; val friction: Float; fun resolve(pos: Vec3, vel: Vec3, radius: Float): ColliderHit?`.
- `interface ComputeBackendSelector`: `fun detect(): ComputeCapability` (reports `CPU_KOTLIN`, `CPU_NATIVE`, `GLES_COMPUTE`, `VULKAN_COMPUTE`, with honest fallback on headless JVM).
- `enum class VfxQualityProfile { LOW, MEDIUM, HIGH, ULTRA }` controlling particle cap, substeps, solver grid resolution, and cache budget.

### 4.3 Universal MCP Contracts (`app.absentmotion.mcp`)
- `data class McpEnvelope(val ok: Boolean, val command: String, val data: JSONObject?, val error: McpEnvelopeError?, val meta: McpEnvelopeMeta)` with `schemaVersion = "1.0"`, `durationMs`, `jobId`, `transactionId`, `warnings`.
- `enum class McpGroup { A_APP, B_PROJECT, C_LAYER, D_TIMELINE, E_KEYFRAME, F_EFFECT, G_TEXT_SHAPE, H_MEDIA, I_AI, J_AUDIO_EXPORT, K_TOOL, L_VFX }` (12 groups, 114+ commands).
- `interface McpCommandExecutor`: `fun execute(command: String, args: JSONObject, ctx: McpCallContext): McpEnvelope`.
- `interface McpJobManager`: `submit(name: String, block: (McpJobProgress) -> JSONObject): McpJobInfo`, `status(jobId: String): McpJobInfo?`, `cancel(jobId: String): Boolean`, `list(): List<McpJobInfo>`.
- `interface McpTransactionManager`: `begin(projectId: String?): String`, `commit(txId: String): McpEnvelope`, `rollback(txId: String): McpEnvelope`.

---

## 5. Honest Constraints & Hardware Dependencies

1. **No GPU compute on headless JVM tests**: Vulkan/GLES3 compute shaders cannot execute in `:app:testFossDebugUnitTest`; all physics solvers MUST run deterministically on pure-Kotlin CPU fallback for JVM verification.
2. **Existing native `amengine` / `absent_ai` / `whisper_jni` libs**: Require prebuilt Skia (`third_party/skia/out/...`), NDK, and on-device Vulkan/GLES hardware for real GPU frame rendering and neural inference.
3. **Android MCP live binding**: Until `MainActivity` or the editor host installs a real `AdapterHub` via `McpServiceRuntime.handlerProvider`, `AndroidMcpService` runs against `InMemoryMcpCommandHandler` and `TinyPng`.
4. **Python/Shell custom tools**: `ToolRuntime` dispatches `python` and `shell`/`command`, which depend on `PyEngine`/runtime availability on device.
