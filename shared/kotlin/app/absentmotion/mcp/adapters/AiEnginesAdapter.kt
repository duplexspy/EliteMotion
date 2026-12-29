package app.absentmotion.mcp.adapters

import app.absentmotion.ai.AiAction
import app.absentmotion.ai.AiModel
import app.absentmotion.ai.Chunk
import app.absentmotion.ai.SubtitleFormat
import app.absentmotion.ai.formatSubtitles
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class AiEnginesAdapter(private val ctx: EngineContext) {
    fun execute(command: String, args: JSONObject): AdapterResult = when (command) {
        "ai.list_models" -> listModels(command)
        "ai.captions_generate" -> requireNativeAndModel(
            command = command,
            modelId = "whisper-captions",
            featureName = "Speech-to-text captions generation",
            models = emptyList(),
        )
        "ai.subtitles_export" -> exportSubtitles(command, args)
        "ai.cutout_apply" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.Cutout.folder,
            featureName = "Subject cutout (BestCutout)",
            models = listOf(AiModel.Cutout, AiModel.CutoutSmall),
        )
        "ai.matte_refine" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.Cutout.folder,
            featureName = "Matte edge refinement (MatteRefine)",
            models = listOf(AiModel.Cutout, AiModel.CutoutSmall),
        )
        "ai.object_remove" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.RemoveLight.folder,
            featureName = "Object removal inpainting (ObjectRemoval)",
            models = listOf(AiModel.RemoveLight, AiModel.RemoveStrong),
        )
        "ai.depth_map" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.Depth.folder,
            featureName = "Monocular depth estimation (DepthMap)",
            models = listOf(AiModel.Depth),
        )
        "ai.noise_reduce" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.Noise.folder,
            featureName = "Audio noise reduction (NoiseReduction)",
            models = listOf(AiModel.Noise),
        )
        "ai.sound_split" -> requireNativeAndModel(
            command = command,
            modelId = AiModel.SoundSplit.folder,
            featureName = "Audio stem separation (SoundSplit)",
            models = listOf(AiModel.SoundSplit),
        )
        "ai.beat_detect" -> requireNativeAndModel(
            command = command,
            modelId = "beat-model",
            featureName = "Audio beat detection (BeatModel)",
            models = emptyList(),
        )
        else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled AI command: $command")
    }

    private fun listModels(command: String): AdapterResult {
        val modelsArray = JSONArray()
        var installedCount = 0
        AiModel.entries.forEach { model ->
            val installed = isModelInstalled(model)
            if (installed) installedCount++
            modelsArray.put(modelInfoJson(model, installed))
        }
        val actionsArray = JSONArray()
        AiAction.entries.forEach { action ->
            actionsArray.put(
                JSONObject()
                    .put("name", action.name)
                    .put("offered", action.offered)
                    .put("sound", action.sound)
                    .put("aliases", JSONArray(action.aliases)),
            )
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("nativeAiAvailable", ctx.canExecuteNativeAi() && ctx.androidContext != null)
                .put("androidContextAttached", ctx.androidContext != null)
                .put("installedCount", installedCount)
                .put("totalCount", AiModel.entries.size)
                .put("models", modelsArray)
                .put("actions", actionsArray)
                .put(
                    "pipelines",
                    JSONArray(
                        listOf(
                            "AiTools",
                            "AiEnhance",
                            "AiSmooth",
                            "BestCutout",
                            "CutoutFix",
                            "DepthMap",
                            "MatteRefine",
                            "ObjectRemoval",
                            "SplitLayers",
                            "VideoBackground",
                            "BeatModel",
                            "NoiseReduction",
                            "SoundSplit",
                            "ClipReverse",
                            "ClipSmooth",
                        ),
                    ),
                ),
        )
    }

    private fun exportSubtitles(command: String, args: JSONObject): AdapterResult {
        val formatName = (args.optStringOrNull("format") ?: "srt").lowercase()
        val format = when (formatName) {
            "srt" -> SubtitleFormat.Srt
            "vtt" -> SubtitleFormat.Vtt
            else -> return AdapterResult.invalid(command, "Unsupported subtitle format '$formatName'. Use 'srt' or 'vtt'.")
        }
        val cuesArr = args.optJSONArray("cues")
            ?: return AdapterResult.invalid(command, "cues array is required to export subtitles.")
        val cues = ArrayList<Chunk>(cuesArr.length())
        for (i in 0 until cuesArr.length()) {
            val obj = cuesArr.optJSONObject(i)
                ?: return AdapterResult.invalid(command, "Each cue must be an object with text, startMs, endMs.")
            val text = obj.optStringOrNull("text") ?: continue
            val startMs = obj.optIntOrNull("startMs")
                ?: return AdapterResult.invalid(command, "Cue $i is missing integer startMs.")
            val endMs = obj.optIntOrNull("endMs")
                ?: return AdapterResult.invalid(command, "Cue $i is missing integer endMs.")
            cues.add(Chunk(text, startMs, endMs))
        }
        val rendered = formatSubtitles(cues, format)
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("format", format.extension)
                .put("mimeType", format.mimeType)
                .put("cueCount", cues.size)
                .put("content", rendered),
        )
    }

    private fun requireNativeAndModel(
        command: String,
        modelId: String,
        featureName: String,
        models: List<AiModel>,
    ): AdapterResult {
        val androidCtx = ctx.androidContext
        if (models.isNotEmpty() && models.none(::isModelInstalled)) {
            val primary = models.first()
            val details = JSONObject()
                .put("feature", featureName)
                .put("candidates", JSONArray().apply { models.forEach { put(modelInfoJson(it, false)) } })
                .put("downloadGuidance", "Download ${primary.folder} (${primary.bytes} bytes) from the configured release URLs inside AbsentMotion AI settings.")
            return AdapterResult.modelRequired(
                command = command,
                modelId = primary.folder,
                reason = "$featureName requires model '${primary.folder}' (or compatible variant), which is not installed.",
                details = details,
            )
        }
        if (androidCtx == null) {
            return AdapterResult.unavailable(
                command,
                "$featureName requires an Android Context and native inference runtime.",
                JSONObject().put("feature", featureName).put("modelId", modelId),
            )
        }
        if (!ctx.canExecuteNativeAi()) {
            return AdapterResult.unavailable(
                command,
                "$featureName cannot execute because native AI runtime (absent_ai/whisper) is unavailable in this host.",
                JSONObject().put("feature", featureName).put("modelId", modelId),
            )
        }
        return AdapterResult.unavailable(
            command,
            "$featureName requires an interactive editor AiTools job runner attached to this MCP host.",
            JSONObject().put("feature", featureName).put("modelId", modelId),
        )
    }

    private fun isModelInstalled(model: AiModel): Boolean {
        val androidCtx = ctx.androidContext
        if (androidCtx != null) {
            return runCatching { model.installed(androidCtx) }.getOrDefault(false)
        }
        val dir = ctx.modelDirectory() ?: return false
        val folder = File(dir, model.folder)
        return model.files.all { f ->
            val target = File(folder, f.name)
            target.isFile && target.length() == f.bytes
        }
    }

    private fun modelInfoJson(model: AiModel, installed: Boolean): JSONObject {
        val urls = JSONArray()
        model.files.forEach { f ->
            urls.put(
                JSONObject()
                    .put("name", f.name)
                    .put("bytes", f.bytes)
                    .put("sha256", f.sha256)
                    .put("url", f.url),
            )
        }
        return JSONObject()
            .put("id", model.folder)
            .put("enumName", model.name)
            .put("licence", model.licence)
            .put("bytes", model.bytes)
            .put("gmacPerMegapixel", model.gmacPerMegapixel)
            .put("installed", installed)
            .put("files", urls)
    }
}
