<p align="center">
  <img src="docs/logo.png" alt="Elite Motion" width="144" height="144">
</p>

<h1 align="center">Elite Motion</h1>

<p align="center">
  <strong>Tactical Motion Graphics, 3D VFX Physics &amp; AI-Controllable Video Studio for Android</strong>
</p>

<p align="center">
  <a href="https://github.com/duplexspy/EliteMotion/releases/latest"><img alt="Latest Release" src="https://img.shields.io/github/v/release/duplexspy/EliteMotion?label=latest%20version&style=for-the-badge&color=f07850"></a>
  <a href="https://github.com/duplexspy/EliteMotion/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/duplexspy/EliteMotion/total?label=downloads&style=for-the-badge&color=2b2b33"></a>
  <a href="LICENSE"><img alt="Licence: Apache-2.0" src="https://img.shields.io/badge/licence-Apache--2.0-2b2b33?style=for-the-badge"></a>
  <a href="#requirements"><img alt="Android 13+" src="https://img.shields.io/badge/Android-13%2B%20arm64-3DDC84?style=for-the-badge&logo=android&logoColor=white"></a>
</p>

<p align="center">
  <a href="https://github.com/duplexspy/EliteMotion/releases/latest"><img alt="Download APK" src="https://img.shields.io/badge/Download-Android%20APK-f07850?style=for-the-badge&logo=android&logoColor=white"></a>
  <a href="docs/IMPLEMENTATION_ROADMAP.md"><img alt="Roadmap" src="https://img.shields.io/badge/Roadmap-what%27s%20next-7b61ff?style=for-the-badge"></a>
  <a href="docs/MASTER_ARCHITECTURE.md"><img alt="Architecture" src="https://img.shields.io/badge/Docs-Architecture-2b2b33?style=for-the-badge"></a>
  <a href="docs/MCP_COMMAND_REFERENCE.md"><img alt="MCP Reference" src="https://img.shields.io/badge/MCP-120%20Commands-0ea5e9?style=for-the-badge"></a>
  <a href="https://github.com/duplexspy/EliteMotion/releases"><img alt="All Versions" src="https://img.shields.io/badge/All-Versions-2b2b33?style=for-the-badge"></a>
  <a href="https://github.com/duplexspy/EliteMotion/issues"><img alt="Report a Bug" src="https://img.shields.io/badge/Report-a%20Bug-2b2b33?style=for-the-badge"></a>
</p>

**Elite Motion** is an open-source, offline-first motion graphics, 3D VFX physics, and video editing studio for Android (built on AbsentMotion v6.0.0) — with **no subscription, no ads, no watermark, and no account required**.

---

## Download &amp; Install

1. Open the [**Latest Release**](https://github.com/duplexspy/EliteMotion/releases/latest).
2. Download `EliteMotion-*-android-arm64.apk`.
3. Tap the APK to install (allow *"Install unknown apps"* if prompted).
4. Launch **Elite Motion** — pick your favorite tactical soldier-badge icon in **Settings → Advanced → App Icon &amp; Branding**.

> **Updating note:** Uninstall any older build signed with a different temporary key first (back up your projects before uninstalling). Persistent release signing is documented in [`docs/IMPLEMENTATION_ROADMAP.md`](docs/IMPLEMENTATION_ROADMAP.md).

---

## What Makes Elite Motion Different

### 1. Unrestricted Multi-Language Custom Tools
- Opt-in **Unrestricted Mode** in **Settings → Advanced → Custom Tools** (safe strict defaults remain on until enabled).
- Upload **unsigned `.amtool` / `.zip` packages or raw `.js`, `.mjs`, `.py`, `.wasm`, and `.sh` files**.
- **JavaScript (QuickJS-NG)**: unlocks `eval`, `new Function`, `Date`, `Proxy`, `TypedArrays`, `Promise`/`async`/`await`, `queueMicrotask`, `setTimeout`/`setInterval`, `BigInt`, nested ES module imports, mutable `am`, and configurable/unlimited memory &amp; timeouts.
- **WebAssembly &amp; WASI**: relaxed module/code/memory/fuel caps, custom JS host imports (`am.wasm.load(name, imports)`), and minimal `wasi_snapshot_preview1` support (`fd_write`, `fd_read`, `args_*`, `environ_*`, `clock_time_get`, `random_get`, `proc_exit`).
- **Python 3.14 &amp; Shell**: mutex-protected shared CPython runtime bridge plus `/system/bin/sh` execution.
- Built-in **in-app file browser, monospace code/manifest editor, and scrollable run log viewer**.

### 2. Universal 120-Command Android MCP Server + Cloudflare Tunnel
- Built-in local HTTP/1.1 JSON-RPC 2.0 **MCP server** (`GET /health`, `POST /mcp`, `GET /preview.png`, `GET /schema?format=openai|gemini|openapi|mcp`) so **Gemini, ChatGPT, or any AI agent** can inspect, edit, animate, and preview projects directly on your phone.
- **120 canonical commands across Groups A–L**: app/capabilities/jobs/transactions, projects, layers, timeline/speed curves, keyframes/easing/expressions, dynamic effects catalog, text/shapes/paths, media/3D/tracking, AI tools, audio/export, custom tools, and 3D VFX simulation.
- **Cloudflare Tunnel integration**: supports free **Quick Tunnel** (`*.trycloudflare.com`) and **Named Tunnel** (masked token + custom hostname), automatic URL extraction, token redaction, auto-start/stop with MCP, and copyable HTTPS endpoints.

### 3. 3D VFX Particle &amp; Physics Studio
- Open via **Settings → Advanced → 3D VFX Particle Studio**.
- **10 Emitter Types**: Point, Box, Sphere, Cone, Mesh Surface, Mesh Volume, Directional, Volume, Object-Attached, and Animated.
- **60 Built-in Presets** across 10 categories: Water, Smoke, Fire, Dust &amp; Debris, Explosion, Weather, Energy &amp; Sci-Fi, Nature &amp; Organic, Material &amp; Surface, and Atmospheric.
- **Physics &amp; Fluid Solvers**: Gravity, buoyancy, drag, curl turbulence, vorticity, shockwaves, independent 3D `WindField3D`, 5 collider types, **3D PBF/SPH Liquid Solver**, and **3D Eulerian Stable Fluids Smoke/Fire Solver** (semi-Lagrangian &amp; MacCormack advection + vorticity confinement + pressure projection).
- Fixed-pool lifecycle, sub-emission, trails, depth sorting, LOD, binary LRU bake/cache, native XML persistence, and honest backend/quality reporting (`KOTLIN_CPU` fallback when Vulkan compute isn't available).

### 4. Customizable Layout, Timeline &amp; Instant Laptop Landscape Mode
- **Layout Customizer**: `Mobile Portrait`, `Laptop Landscape`, `Studio Wide`, `Left-Handed`, and `Compact` presets with dock positions, split ratios, toolbar reorder/visibility, live wireframe preview, and JSON import/export.
- **Timeline Customizer**: track density, waveform style, snap/ruler units, keyframe diamond size, playhead styling, and 16 reorderable controls.
- **Instant Laptop Landscape Mode**: flips Android phones straight into `SCREEN_ORIENTATION_SENSOR_LANDSCAPE` and activates the side-by-side desktop/laptop editor workspace immediately without restarting.

### 5. Dedicated "Elite Motion" Effect Category &amp; 20 Added Features
- **11 new After Effects-style effects** grouped in the **Elite Motion** tab with custom preview thumbnails: *Tilt-Shift*, *Optics Compensation*, *Infinite Zoom*, *Glint*, *Colorama*, *Bleach Bypass*, *Tritone*, *TV Damage*, *Posterize Time*, *Trails*, and *Zap*.
- **20 added features wired into the UI**:
  - Property Expressions Engine (`wiggle`, `loopOut`, `time`, `valueAtTime`)
  - One-Click Adjustment / Control Block Layer
  - Interactive Parametric EQ Curve &amp; Audio FX Sub-Tabs
  - Multi-Bus Audio Mixer (pan, mute/solo, LUFS)
  - SRT / VTT Subtitle Export &amp; Text-Based Transcript Editing
  - Smart Folder Auto-Relink for XML Missing Media
  - Missing Font Auto-Search &amp; Fetch Dialog
  - Batch Export Queue &amp; Platform Presets (TikTok, Reels, Shorts, YouTube, Lossless Alpha WebM)
  - Freeze-Frame PNG &amp; Single-Layer Export
  - Social &amp; Aspect-Ratio Safe-Zone Overlays
  - Live Color Scopes (Histogram, Waveform, RGB Parade, Vectorscope)
  - Full-Layer Onion Skinning &amp; Timing Chart Overlay
  - Keyframe Batch Selection, Reverse &amp; Time-Stretch
  - Easing Curve Preset Library Manager
  - Project Tags, Notes, Pins &amp; Storyboard View
  - Custom FPS Input (1–240) with Exact BPM Sync Helper
  - Convert Standard Shapes to Editable Bézier Paths
  - Seamless Phone Landscape &amp; External Keyboard/Mouse Support
  - Timeline Marker Export (YouTube Chapters / CSV / Audacity) + Extend Layer to Playhead

### 6. Changeable Tactical Soldier-Badge App Icons
- 5 adaptive vector soldier-badge presets (**Elite Badge**, **Stealth Ops**, **Commander Gold**, **Cyber Tactical**, **Crimson Strike**) + **Custom Logo Upload** with shape masking (*Shield*, *Squircle*, *Circle*, *Hexagon*, *Square*) and pinned home-screen shortcut.

---

## Core Editor Capabilities
- **Layers &amp; Timeline**: shapes, text, images, video, audio, freehand drawings, groups, reusable elements, 3D models, lights, cameras, null objects, parenting, clipping masks, markers, and Layers/Tracks modes.
- **Keyframes &amp; 279+ Effects**: cubic Bézier, bounce, elastic, cyclic, random, and stepped curves; color, blur, distort, stylize, noise, keying, move, repeat, 3D, text, 2D bones, audio react/spectrum, and **Elite Motion** effects.
- **Audio &amp; AI**: waveforms, volume up to 500%, EQ/reverb/echo/compressor/limiter/Rotate8D, beat markers &amp; beat link, voice recording, offline TTS, auto captions (`whisper.cpp`), AI background removal, smooth slow-mo, enhancement, object removal, depth map, and motion/face/object tracking.
- **Imports**: Alight Motion XML, Photoshop (`.psd`, `.psb`), Lottie (`.json`, `.lottie`), Adobe Animate (`.fla`), Final Cut Pro (`.fcpxml`), DaVinci/Premiere (`.edl`, `.otio`).
- **Exports**: MP4, MOV, MKV, WebM (transparent alpha supported), audio-only (WAV, FLAC, M4A, OGG, MP3), animated GIF, and image sequences.

---

## Requirements
- **Android 13 (API 33) or newer**
- **64-bit ARM (`arm64-v8a`)**
- Vulkan 1.1 or OpenGL ES 3.0

---

## Documentation
- [`docs/MASTER_ARCHITECTURE.md`](docs/MASTER_ARCHITECTURE.md) — overall repository &amp; subsystem architecture
- [`docs/IMPLEMENTATION_ROADMAP.md`](docs/IMPLEMENTATION_ROADMAP.md) — phased engineering roadmap
- [`docs/PARTICLE_ENGINE_SPEC.md`](docs/PARTICLE_ENGINE_SPEC.md) — 3D particle &amp; physics solver specification
- [`docs/MCP_ARCHITECTURE.md`](docs/MCP_ARCHITECTURE.md) — universal MCP backend architecture
- [`docs/MCP_COMMAND_REFERENCE.md`](docs/MCP_COMMAND_REFERENCE.md) — all 120 canonical MCP commands
- [`docs/PERFORMANCE_STRATEGY.md`](docs/PERFORMANCE_STRATEGY.md) — GPU/CPU fallback &amp; memory budgeting
- [`docs/TESTING_STRATEGY.md`](docs/TESTING_STRATEGY.md) — automated testing &amp; verification guide
- [`docs/BUILD.md`](docs/BUILD.md) — building from source

---

## Credits &amp; Licence
Elite Motion is built on top of [**AbsentMotion**](https://github.com/Comett1225/AbsentMotion) (open-source). See [`LICENSE`](LICENSE), [`NOTICE`](NOTICE), and [`THIRD_PARTY_NOTICES.md`](THIRD_PARTY_NOTICES.md) for licence details.
