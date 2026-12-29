# AbsentMotion — Universal MCP Architecture

## 1. Current State & Honest Gaps (v6.0.0)

Inspected files:
- `shared/kotlin/app/absentmotion/mcp/AndroidMcpProtocol.kt`: Solid JSON-RPC 2.0 protocol (`2024-11-05`, `2025-03-26`, `2025-06-18`), constant-time Bearer token auth, loopback/LAN Origin & Host enforcement, MCP/OpenAI/Gemini tool schema serialization.
- `shared/kotlin/app/absentmotion/mcp/AndroidMcpTools.kt`:
  - Only **19** tool definitions (`app_status`, `list_projects`, `open_project`, `create_project`, `get_project_info`, `list_layers`, `add_layer`, `update_layer`, `delete_layer`, `set_keyframe`, `add_effect`, `remove_effect`, `apply_expression`, `set_playhead`, `undo`, `redo`, `export_preview`, `run_tool`, `batch_commands`).
  - Contains **`InMemoryMcpCommandHandler`** (line 176) seeded with a fake `"demo"` project.
  - Contains **`TinyPng.renderPlaceholder`** (line 90, used at line 492) generating a synthetic blue/grey grid PNG instead of real rendered frames.
- `android/src/main/kotlin/app/absentmotion/mcp/AndroidMcpServer.kt`: Real socket HTTP server (`/health`, `/mcp`, `/preview.png`, `/schema`).
- `android/src/main/kotlin/app/absentmotion/mcp/AndroidMcpService.kt`: **CRITICAL GAP** — `McpServiceRuntime.handlerProvider` (line 46) is never assigned anywhere in `android/`. Line 54 always falls back to `InMemoryMcpCommandHandler()`.
- `pc/src/main/kotlin/app/absentmotion/pc/mcp/`: Separate stdio MCP server (`McpServer.kt`, `McpProjects.kt`, `McpTools.kt`, `McpMain.kt`) with real `ProjectStore` + `EngineThread` rendering, not yet sharing the Android/shared registry.

---

## 2. Target Universal MCP Architecture

```
HTTP (/mcp, /schema, /preview.png)   OR   PC Stdio
                │
                ▼
      AndroidMcpProtocol (JSON-RPC 2.0 + Auth + CORS/Host)
                │
                ▼
      McpRegistry (114+ Commands, Groups A–L)
         ├── McpSchemaValidator (strict JSON Schema validation)
         ├── McpCapabilities (feature & hardware flags)
         ├── McpTransactionManager (atomic multi-edit rollback)
         ├── McpJobManager (async long-running jobs + cancel/progress)
         └── McpEnvelope (consistent ok/data/error/meta response)
                │
                ▼
      AdapterHub (`shared/kotlin/app/absentmotion/mcp/adapters/`)
         ├── ProjectAdapter   (Scene / ProjectStore)
         ├── TimelineAdapter  (playhead, split, trim, markers, undo/redo)
         ├── EffectAdapter    (EffectCatalog + 282 effects)
         ├── MediaAdapter     (MediaLibrary + models + tracking)
         ├── AiAdapter        (AiTools / AiMark / captions / cutout / depth)
         ├── ToolAdapter      (ToolStore / ToolRuntime / ToolPolicy)
         └── VfxAdapter       (ParticleEngine / physics / presets / cache)
```

---

## 3. Structured Result Envelope (`McpEnvelope`)

Every command in the universal registry returns a consistent JSON envelope:
```json
{
  "ok": true,
  "command": "vfx.create_system",
  "schemaVersion": "1.0",
  "data": { "systemId": "vfx-1", "preset": "sparks" },
  "error": null,
  "meta": {
    "durationMs": 4,
    "jobId": null,
    "transactionId": null,
    "warnings": []
  }
}
```
On failure:
```json
{
  "ok": false,
  "command": "ai.cutout_apply",
  "schemaVersion": "1.0",
  "data": null,
  "error": {
    "code": "CAPABILITY_UNAVAILABLE",
    "message": "Native AI model execution requires an Android device runtime.",
    "retryable": false
  },
  "meta": { "durationMs": 1, "warnings": [] }
}
```

Standard error codes:
- `INVALID_PARAMS`
- `UNKNOWN_COMMAND`
- `NOT_FOUND`
- `FORBIDDEN`
- `DISABLED`
- `CAPABILITY_UNAVAILABLE`
- `TRANSACTION_CONFLICT`
- `JOB_FAILED`
- `INTERNAL_ERROR`

---

## 4. Key Subsystems

### 4.1 `McpRegistry` & `McpCatalog`
- Single source of truth for **114+** commands organized into groups `A`–`L`.
- Exports schemas in MCP (`tools/list`), OpenAI function-calling, Gemini function declarations, and OpenAPI formats.
- Supports filtering by group, read-only status, and capability availability.

### 4.2 `McpSchemaValidator`
- Validates `type` (including union types), `required`, `additionalProperties: false`, numeric `minimum`/`maximum`, string `maxLength`/`enum`/`pattern`, array `minItems`/`maxItems`/`items`, and recursive object properties.

### 4.3 `McpJobManager`
- Handles asynchronous operations (exports, AI jobs, heavy VFX cache bakes, media transcoding).
- Thread-safe state machine: `QUEUED → RUNNING → SUCCEEDED | FAILED | CANCELLED`.
- Tracks `progress` (`0f..1f`), `message`, timestamps, result payload, and cooperative cancellation token.

### 4.4 `McpTransactionManager`
- Wraps multi-step edits (`tx.begin`, commands with `transactionId`, `tx.commit`, `tx.rollback`).
- Uses immutable `Scene` snapshots (already cheap in AbsentMotion thanks to structural sharing on `XmlNode`) for O(1) rollback on failure.

### 4.5 `McpCapabilities`
- Reports honestly what is available in the current runtime:
  - `realEngineRender`: `Boolean` (`false` in headless JVM / `InMemoryMcpCommandHandler`)
  - `vulkanCompute`: `Boolean`
  - `nativeAi`: `Boolean`
  - `customToolsPython` / `customToolsWasm` / `customToolsJs`: `Boolean`
  - `vfxCpuEngine`: `true`
  - `vfxGpuCompute`: `Boolean`

---

## 5. Security Model
- Loopback binding (`127.0.0.1`) by default; LAN (`0.0.0.0`) requires explicit opt-in.
- Constant-time Bearer token comparison (`McpAuth.constantTimeEquals`).
- Origin and Host header allowlisting.
- `allowRemoteEdits` toggle gates all mutating (`readOnly = false`) commands.
- Destructive commands flagged with `destructiveHint = true`.
- Request body capped at 4 MB (`McpProtocolConstants.MAX_BODY_BYTES`).
