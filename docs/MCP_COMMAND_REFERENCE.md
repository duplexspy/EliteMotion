# AbsentMotion — Universal MCP Command Reference (Groups A–L, 120 Commands)

All commands return `McpEnvelope` (`ok`, `command`, `schemaVersion`, `data`, `error`, `meta`).
Flags: `R` = read-only, `W` = mutating, `D` = destructive, `A` = async job (`McpJobManager`).

> **Note**: Existing `AndroidMcpTools.kt` implements 19 legacy snake_case aliases (`app_status`, `list_projects`, etc.). The universal registry exposes dotted canonical names below and maps legacy aliases transparently for backwards compatibility.

---

## Group A — App, Capabilities, Jobs & Transactions (10)
1. `app.status` [R] — App version, active project, playhead, server config.
2. `app.capabilities` [R] — Honest runtime flags (`realEngineRender`, `vulkanCompute`, `nativeAi`, `vfxCpuEngine`, `vfxGpuCompute`).
3. `app.list_commands` [R] — List registered commands filtered by group or capability.
4. `app.describe_command` [R] — Return full JSON Schema and metadata for one command.
5. `app.batch` [W] — Execute ordered batch of commands with optional `stopOnError`.
6. `job.status` [R] — Query status/progress/result of an async job.
7. `job.list` [R] — List recent/active background jobs.
8. `job.cancel` [W] — Request cooperative cancellation of a job.
9. `tx.begin` [W] — Start a rollback-capable edit transaction.
10. `tx.commit` [W] — Commit an active transaction.
11. `tx.rollback` [W] — Revert project state to transaction snapshot.

*(Note: 11 commands in Group A)*

## Group B — Projects & Scene Settings (10)
12. `project.list` [R] — List stored projects.
13. `project.open` [W] — Open project as active target.
14. `project.create` [W] — Create a new project (`title`, `width`, `height`, `fps`, `duration`, `background`).
15. `project.duplicate` [W] — Duplicate an existing project.
16. `project.delete` [W, D] — Delete a project.
17. `project.info` [R] — Return full scene metadata, layer count, bookmarks, undo/redo counts.
18. `project.update_settings` [W] — Change resolution, fps, duration, background, depthOrder.
19. `project.save` [W] — Persist current project XML.
20. `project.export_xml` [R] — Export scene XML string.
21. `project.import_xml` [W] — Import/validate scene XML string.

## Group C — Layers & Hierarchy (12)
22. `layer.list` [R] — List layers ordered bottom-to-top.
23. `layer.get` [R] — Detailed transform, properties, keyframes, effects, expressions.
24. `layer.add` [W] — Add `text`, `shape`, `image`, `video`, `audio`, `null`, `group`, or `vfx_particles`.
25. `layer.update` [W] — Update name, bounds, transform, opacity, blend, hidden, parent, order.
26. `layer.delete` [W, D] — Delete layer (optionally unparent children).
27. `layer.duplicate` [W] — Duplicate layer above original.
28. `layer.reorder` [W] — Move layer to target z-index.
29. `layer.group` [W] — Nest selected layers into an `embedScene` group.
30. `layer.ungroup` [W] — Flatten group back into parent scene.
31. `layer.set_parent` [W] — Set or clear parent layer ID.
32. `layer.set_mask` [W] — Configure layer matte/mask relationship.
33. `layer.set_blend_mode` [W] — Set compositing blend mode.

## Group D — Timeline, Playback & Bookmarks (10)
34. `timeline.set_playhead` [W] — Seek playhead to `timeMs`.
35. `timeline.get_playhead` [R] — Read current playhead and frame index.
36. `timeline.split_layer` [W] — Split layer at `timeMs`.
37. `timeline.trim_layer` [W] — Trim layer `startMs` / `endMs`.
38. `timeline.shift_layer` [W] — Shift layer timing by `deltaMs`.
39. `timeline.set_speed_curve` [W] — Apply `SpeedCurve` points (`CurvePoint`).
40. `timeline.add_bookmark` [W] — Add timeline/beat marker.
41. `timeline.remove_bookmark` [W, D] — Remove marker at timestamp.
42. `timeline.undo` [W] — Undo last edit.
43. `timeline.redo` [W] — Redo last undone edit.

## Group E — Keyframes, Easing & Expressions (10)
44. `keyframe.list` [R] — List keyframes for a layer/property.
45. `keyframe.set` [W] — Set or update keyframe (`timeMs`, `value`, `easing`).
46. `keyframe.delete` [W, D] — Delete single keyframe by time.
47. `keyframe.clear_property` [W, D] — Remove all keyframes on a property.
48. `keyframe.set_easing` [W] — Update easing curve between keyframes.
49. `keyframe.shift_range` [W] — Offset keyframes in a time range.
50. `keyframe.copy_easing` [R] — Copy easing definition from a keyframe.
51. `expression.apply` [W] — Attach or replace property expression.
52. `expression.remove` [W, D] — Remove property expression.
53. `expression.validate` [R] — Syntax/safety check an expression string.

## Group F — Effects & Presets (10)
54. `effect.list_catalog` [R] — Search/filter all 282 built-in effects by query or category.
55. `effect.describe` [R] — Return parameter schema, defaults, min/max ranges.
56. `effect.list_layer` [R] — List effects attached to a layer.
57. `effect.add` [W] — Attach effect with optional initial parameter map.
58. `effect.update` [W] — Update effect parameter values or hidden flag.
59. `effect.remove` [W, D] — Remove effect by index.
60. `effect.reorder` [W] — Move effect in layer stack.
61. `effect.toggle` [W] — Enable/disable effect.
62. `effect.list_favorites` [R] — List favorite effects/presets.
63. `effect.toggle_favorite` [W] — Add/remove effect favorite.

## Group G — Text, Shapes & Vector Paths (10)
64. `text.set_content` [W] — Update text string on a text layer.
65. `text.set_style` [W] — Font family, size, color, alignment, spacing, stroke.
66. `text.list_fonts` [R] — List available fonts.
67. `shape.list_catalog` [R] — List built-in shapes from `ShapeCatalog`.
68. `shape.create` [W] — Add shape layer with dimensions and fill/stroke.
69. `shape.set_fill` [W] — Solid/gradient fill update.
70. `shape.set_stroke` [W] — Stroke color, width, cap, join, dashes.
71. `vector.get_path` [R] — Inspect vector path points/curves.
72. `vector.set_path` [W] — Replace vector path geometry.
73. `vector.import_svg` [W] — Import SVG string as vector layer(s).

## Group H — Media, Proxies, 3D Models & Tracking (10)
74. `media.list` [R] — List project media declarations and missing flags.
75. `media.import` [W] — Import image/video/audio file by path.
76. `media.replace` [W] — Replace media reference while keeping edits/effects.
77. `media.remove` [W, D] — Remove unused media declaration.
78. `media.info` [R] — Resolution, duration, fps, codec metadata.
79. `media.create_proxy` [W, A] — Generate lightweight playback proxy.
80. `media.import_3d_model` [W] — Import OBJ/GLTF mesh metadata (`ObjReader`/`GltfReader`).
81. `media.detect_faces` [R, A] — Face detection (`FaceDetector`, `[HW]`/`CAPABILITY_UNAVAILABLE` if native absent).
82. `media.track_motion` [W, A] — Motion tracking job (`MotionTracker`).
83. `media.track_object` [W, A] — Object tracking job (`ObjectTracker`).

## Group I — AI Features (10)
84. `ai.list_models` [R] — List bundled/downloaded AI models and status.
85. `ai.captions_generate` [W, A] — Transcribe speech to `Word`/`Chunk` captions.
86. `ai.subtitles_export` [R] — Export SRT/VTT from captions (`SubtitleExport`).
87. `ai.cutout_apply` [W, A] — Subject cutout (`BestCutout`).
88. `ai.matte_refine` [W, A] — Refine cutout matte (`MatteRefine`).
89. `ai.object_remove` [W, A] — Inpaint/remove masked object (`ObjectRemoval`).
90. `ai.depth_map` [W, A] — Estimate depth map (`DepthMap`).
91. `ai.noise_reduce` [W, A] — Denoise audio (`NoiseReduction`).
92. `ai.sound_split` [W, A] — Separate stems (`SoundSplit`).
93. `ai.beat_detect` [R, A] — Detect beat timestamps (`BeatModel`).

## Group J — Audio, Preview & Export (9)
94. `audio.set_volume` [W] — Set layer/clip gain and mute state.
95. `audio.set_fade` [W] — Set fade-in/fade-out durations.
96. `audio.add_effect` [W] — Attach audio DSP effect (EQ/compressor/reverb).
97. `preview.render_frame` [R] — Render frame as base64 image (flags `isPlaceholder` if engine unavailable).
98. `preview.color_scopes` [R] — Return histogram/scope summary if available.
99. `export.list_presets` [R] — List export codec/container/resolution presets.
100. `export.video` [W, A] — Start async video export job.
101. `export.image` [W, A] — Export still PNG/JPEG/WebP frame.
102. `export.status` [R] — Poll export job status and output path.

## Group K — Custom Tools Runtime (8)
103. `tool.list` [R] — List installed custom tools (`ToolStore`).
104. `tool.describe` [R] — Inspect tool manifest, permissions, runtime, and entry file.
105. `tool.run` [W, A] — Execute tool via `ToolRuntime` respecting `ToolPolicy`.
106. `tool.validate` [R] — Validate manifest and package structure.
107. `tool.install` [W] — Install tool package (subject to `ToolPolicy`).
108. `tool.uninstall` [W, D] — Remove installed tool.
109. `tool.get_policy` [R] — Inspect active `ToolPolicy` flags and resource limits.
110. `tool.update_policy` [W] — Update policy settings.

## Group L — 3D Particle, Physics & VFX Engine (10)
111. `vfx.list_presets` [R] — List built-in particle/fluid presets.
112. `vfx.create_system` [W] — Create a new 3D particle system (optionally from preset).
113. `vfx.get_system` [R] — Read full emitter/lifecycle/force/collider/quality config.
114. `vfx.update_emitter` [W] — Configure emitter shape, emission mode, rate, velocity, spread.
115. `vfx.add_force` [W] — Add gravity, radial, vortex, drag, turbulence, or 3D wind field.
116. `vfx.remove_force` [W, D] — Remove force field by ID.
117. `vfx.add_collider` [W] — Add plane, sphere, box, or capsule collider.
118. `vfx.remove_collider` [W, D] — Remove collider by ID.
119. `vfx.step_preview` [R] — Deterministically simulate to `timeSec` and return summary/bounds/sample particles.
120. `vfx.bake_cache` [W, A] — Bake frame range into `ParticleCache` with progress reporting.

---

**Total canonical commands**: **120** (exceeds 114+ requirement across all 12 groups A–L).
