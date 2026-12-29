package app.absentmotion.mcp.adapters

import org.json.JSONObject

class VfxAdapter(private val ctx: EngineContext) {
    fun execute(command: String, args: JSONObject): AdapterResult {
        val bridge = ctx.vfxBridge
        if (bridge == null || !bridge.isAvailable) {
            return AdapterResult.unavailable(
                command,
                "3D Particle & Physics VFX engine bridge is not connected in this runtime.",
                JSONObject()
                    .put("vfxBridgeAttached", bridge != null)
                    .put("gpuComputeAvailable", ctx.canExecuteGpuCompute()),
            )
        }
        return when (command) {
            "vfx.list_presets" -> bridge.listPresets(
                category = args.optStringOrNull("category"),
                query = args.optStringOrNull("query"),
            )
            "vfx.create_system" -> requireWrite(command) { bridge.createSystem(args) }
            "vfx.get_system" -> {
                val id = args.optStringOrNull("systemId")
                    ?: return AdapterResult.invalid(command, "systemId is required.")
                bridge.getSystem(id)
            }
            "vfx.update_emitter" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                bridge.updateEmitter(id, args)
            }
            "vfx.add_force" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                bridge.addForce(id, args)
            }
            "vfx.remove_force" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                val forceId = args.optStringOrNull("forceId")
                    ?: return@requireWrite AdapterResult.invalid(command, "forceId is required.")
                bridge.removeForce(id, forceId)
            }
            "vfx.add_collider" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                bridge.addCollider(id, args)
            }
            "vfx.remove_collider" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                val colliderId = args.optStringOrNull("colliderId")
                    ?: return@requireWrite AdapterResult.invalid(command, "colliderId is required.")
                bridge.removeCollider(id, colliderId)
            }
            "vfx.step_preview" -> {
                val id = args.optStringOrNull("systemId")
                    ?: return AdapterResult.invalid(command, "systemId is required.")
                val timeSec = args.optFloatOrNull("timeSec") ?: 0f
                val maxSamples = (args.optIntOrNull("maxSamples") ?: 64).coerceIn(0, 1024)
                bridge.stepPreview(id, timeSec, maxSamples)
            }
            "vfx.bake_cache" -> requireWrite(command) {
                val id = args.optStringOrNull("systemId")
                    ?: return@requireWrite AdapterResult.invalid(command, "systemId is required.")
                bridge.bakeCache(id, args)
            }
            else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled VFX command: $command")
        }
    }

    private fun requireWrite(command: String, block: () -> AdapterResult): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        return block()
    }
}
