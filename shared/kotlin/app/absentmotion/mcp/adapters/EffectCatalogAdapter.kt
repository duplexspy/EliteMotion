package app.absentmotion.mcp.adapters

import app.absentmotion.effects.EffectCatalog
import app.absentmotion.effects.EffectDefinition
import app.absentmotion.effects.EffectParam
import app.absentmotion.model.Keyframe
import app.absentmotion.model.XmlNode
import app.absentmotion.model.addEffect
import app.absentmotion.model.effectProperty
import app.absentmotion.model.effects
import app.absentmotion.model.keyframes
import app.absentmotion.model.moveEffect
import app.absentmotion.model.removeEffect
import app.absentmotion.model.takesEffects
import app.absentmotion.model.withEffect
import app.absentmotion.model.withEffectProperty
import app.absentmotion.model.withKeyframes
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

class EffectCatalogAdapter(private val ctx: EngineContext) {
    @Volatile private var cachedDiskCatalog: EffectCatalog? = null

    fun resolveCatalog(): EffectCatalog? {
        ctx.effectCatalog?.let { return it }
        ctx.androidContext?.let { androidCtx ->
            val loaded = runCatching { EffectCatalog.read(androidCtx) }.getOrNull()
            if (loaded != null && loaded.definitions.isNotEmpty()) return loaded
        }
        cachedDiskCatalog?.let { return it }
        val diskRoot = findEffectsAssetDirectory() ?: return null
        val loaded = runCatching {
            EffectCatalog.parse("en") { rel -> File(diskRoot, rel).inputStream() }
        }.getOrNull()
        if (loaded != null && loaded.definitions.isNotEmpty() && loaded.message == null) {
            cachedDiskCatalog = loaded
            return loaded
        }
        return null
    }

    private fun findEffectsAssetDirectory(): File? {
        val candidates = listOf(
            File("shared/assets/effects"),
            File("../shared/assets/effects"),
            File("/home/antigravity/AbsentMotion/shared/assets/effects"),
        )
        return candidates.firstOrNull { File(it, "index.json").isFile }
    }

    fun execute(command: String, args: JSONObject): AdapterResult = when (command) {
        "effect.list_catalog" -> listCatalog(command, args)
        "effect.describe" -> describeEffect(command, args)
        "effect.list_layer" -> listLayerEffects(command, args)
        "effect.add" -> addEffect(command, args)
        "effect.update" -> updateEffect(command, args)
        "effect.remove" -> removeEffect(command, args)
        "effect.reorder" -> reorderEffect(command, args)
        "effect.toggle" -> toggleEffect(command, args)
        "effect.list_favorites" -> listFavorites(command)
        "effect.toggle_favorite" -> toggleFavorite(command, args)
        else -> AdapterResult.fail(command, AdapterErrorCode.UNKNOWN_COMMAND, "Unhandled effect command: $command")
    }

    private fun listCatalog(command: String, args: JSONObject): AdapterResult {
        val catalog = resolveCatalog()
            ?: return AdapterResult.unavailable(
                command,
                "Effect catalog assets (index.json) are not available in this runtime.",
            )
        val query = args.optStringOrNull("query")
        val category = args.optStringOrNull("category")
        val offset = (args.optIntOrNull("offset") ?: 0).coerceAtLeast(0)
        val limit = (args.optIntOrNull("limit") ?: 100).coerceIn(1, 500)
        val matched = when {
            query != null -> {
                val searched = catalog.search(query)
                if (category != null) searched.filter { it.category == category || category in it.alsoIn } else searched
            }
            else -> catalog.listed(category)
        }
        val slice = matched.drop(offset).take(limit)
        val effectsJson = JSONArray()
        slice.forEach { effectsJson.put(effectSummaryJson(it)) }
        val categoriesJson = JSONArray()
        catalog.categories.forEach { (id, label) ->
            categoriesJson.put(JSONObject().put("id", id).put("label", label))
        }
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("total", matched.size)
                .put("catalogSize", catalog.definitions.size)
                .put("offset", offset)
                .put("limit", limit)
                .put("categories", categoriesJson)
                .put("effects", effectsJson),
        )
    }

    private fun describeEffect(command: String, args: JSONObject): AdapterResult {
        val effectId = args.optStringOrNull("effectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "effectId is required.")
        val catalog = resolveCatalog()
            ?: return AdapterResult.unavailable(command, "Effect catalog assets are not available.")
        val def = findDefinition(catalog, effectId)
            ?: return AdapterResult.notFound(command, "Effect not found in catalog: $effectId")
        val paramsJson = JSONArray()
        def.params.forEach { paramsJson.put(paramSchemaJson(it)) }
        val presetsJson = JSONArray()
        def.presets.forEach { preset ->
            val values = JSONObject()
            preset.values.forEach { (k, v) -> values.put(k, v) }
            presetsJson.put(
                JSONObject()
                    .put("name", preset.name)
                    .put("slug", preset.slug)
                    .put("values", values)
                    .put("keyframedParams", JSONArray(preset.keys.keys.toList())),
            )
        }
        val shortcutsJson = JSONArray()
        def.shortcuts.forEach { sc ->
            shortcutsJson.put(
                JSONObject()
                    .put("key", sc.key)
                    .put("name", sc.name)
                    .put("description", sc.description),
            )
        }
        return AdapterResult.ok(
            command,
            effectSummaryJson(def)
                .put("available", def.available)
                .put("status", def.status)
                .put("aliases", JSONArray(def.aliases))
                .put("alsoIn", JSONArray(def.alsoIn))
                .put("params", paramsJson)
                .put("presets", presetsJson)
                .put("shortcuts", shortcutsJson),
        )
    }

    private fun listLayerEffects(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val catalog = resolveCatalog()
        val arr = JSONArray()
        layer.effects.forEachIndexed { index, node ->
            val id = node["id"].orEmpty()
            val def = catalog?.let { findDefinition(it, id) }
            val props = JSONArray()
            node.children.filter { it.name == "property" }.forEach { prop ->
                val keys = JSONArray()
                prop.keyframes.forEach { kf ->
                    keys.put(
                        JSONObject()
                            .put("t", kf.t.toDouble())
                            .put("v", kf.v)
                            .put("e", kf.e ?: JSONObject.NULL),
                    )
                }
                props.put(
                    JSONObject()
                        .put("name", prop["name"].orEmpty())
                        .put("type", prop["type"].orEmpty())
                        .put("value", prop["value"] ?: JSONObject.NULL)
                        .put("keyframes", keys),
                )
            }
            arr.put(
                JSONObject()
                    .put("index", index)
                    .put("id", id)
                    .put("name", def?.name ?: node["name"] ?: id)
                    .put("hidden", node["hidden"] == "true")
                    .put("properties", props),
            )
        }
        return AdapterResult.ok(command, JSONObject().put("layerId", layerId).put("effects", arr))
    }

    private fun addEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val effectId = args.optStringOrNull("effectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "effectId is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        if (!layer.takesEffects) {
            return AdapterResult.invalid(command, "Layer kind '${layer.kind}' does not accept effects.")
        }
        val catalog = resolveCatalog()
            ?: return AdapterResult.unavailable(command, "Effect catalog assets are not available to instantiate $effectId.")
        val def = findDefinition(catalog, effectId)
            ?: return AdapterResult.notFound(command, "Effect not found in catalog: $effectId")
        val presetSlug = args.optStringOrNull("preset")
        val preset = if (presetSlug != null) {
            def.presets.firstOrNull { it.slug == presetSlug || it.name.equals(presetSlug, ignoreCase = true) }
                ?: return AdapterResult.notFound(command, "Preset '$presetSlug' not found for effect '${def.id}'.")
        } else {
            null
        }
        val lengthMs = (layer.endTime - layer.startTime).coerceAtLeast(1)
        var node = def.instance(preset, lengthMs)
        val initialParams = args.optJSONObject("params")
        if (initialParams != null) {
            val t = args.optFloatOrNull("t") ?: 0f
            initialParams.keys().forEach { key ->
                val rawValue = initialParams.opt(key)?.toString() ?: return@forEach
                val paramDef = def.params.firstOrNull { it.id == key }
                val propType = paramDef?.type ?: "float"
                node = node.withEffectProperty(key, propType, rawValue, t, t..t)
            }
        }
        val addedIndex = layer.effects.size
        val result = ctx.updateScene(command, "MCP add effect ${def.id}") { s ->
            s.update(layerId) { it.addEffect(node) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("effectId", def.id)
                .put("name", def.name)
                .put("index", addedIndex)
                .put("preset", preset?.slug ?: JSONObject.NULL),
        )
    }

    private fun updateEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val index = args.optIntOrNull("index") ?: args.optIntOrNull("effectIndex")
            ?: return AdapterResult.invalid(command, "index is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val existing = layer.effects.getOrNull(index)
            ?: return AdapterResult.notFound(command, "Effect index $index not found on layer $layerId.")
        val params = args.optJSONObject("params")
        val keyframesObj = args.optJSONObject("keyframes")
        val hiddenFlag = if (args.has("hidden") && !args.isNull("hidden")) args.optBoolean("hidden") else null
        val t = args.optFloatOrNull("t") ?: 0f
        val def = resolveCatalog()?.let { cat -> existing["id"]?.let { findDefinition(cat, it) } }
        val updatedResult = ctx.updateScene(command, "MCP update effect") { s ->
            s.update(layerId) { l ->
                l.withEffect(index) { ef ->
                    var next = ef
                    if (hiddenFlag != null) next = next.with("hidden", if (hiddenFlag) "true" else "false")
                    if (params != null) {
                        params.keys().forEach { key ->
                            val value = params.opt(key)?.toString() ?: return@forEach
                            val type = def?.params?.firstOrNull { it.id == key }?.type
                                ?: next.effectProperty(key)?.get("type")
                                ?: "float"
                            next = next.withEffectProperty(key, type, value, t, t..t)
                        }
                    }
                    if (keyframesObj != null) {
                        keyframesObj.keys().forEach { key ->
                            val arr = keyframesObj.optJSONArray(key) ?: return@forEach
                            val keys = ArrayList<Keyframe>(arr.length())
                            for (i in 0 until arr.length()) {
                                val ko = arr.optJSONObject(i) ?: continue
                                val kt = ko.optFloatOrNull("t") ?: continue
                                val kv = ko.opt("v")?.toString() ?: continue
                                val ke = ko.optStringOrNull("e")
                                keys.add(Keyframe(kt, kv, ke))
                            }
                            val oldProp = next.effectProperty(key)
                            val type = def?.params?.firstOrNull { it.id == key }?.type
                                ?: oldProp?.get("type")
                                ?: "float"
                            val newProp = (oldProp ?: XmlNode("property", mapOf("name" to key, "type" to type)))
                                .withKeyframes(keys)
                            next = if (oldProp == null) {
                                next.copy(children = next.children + newProp)
                            } else {
                                next.copy(children = next.children.map { if (it === oldProp) newProp else it })
                            }
                        }
                    }
                    next
                }
            }
        }
        if (!updatedResult.ok) return updatedResult
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("index", index)
                .put("effectId", existing["id"].orEmpty()),
        )
    }

    private fun removeEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val index = args.optIntOrNull("index") ?: args.optIntOrNull("effectIndex")
            ?: return AdapterResult.invalid(command, "index is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val target = layer.effects.getOrNull(index)
            ?: return AdapterResult.notFound(command, "Effect index $index not found on layer $layerId.")
        val result = ctx.updateScene(command, "MCP remove effect") { s ->
            s.update(layerId) { it.removeEffect(index) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject()
                .put("layerId", layerId)
                .put("removedIndex", index)
                .put("effectId", target["id"].orEmpty()),
        )
    }

    private fun reorderEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val from = args.optIntOrNull("fromIndex") ?: args.optIntOrNull("from")
            ?: return AdapterResult.invalid(command, "fromIndex is required.")
        val to = args.optIntOrNull("toIndex") ?: args.optIntOrNull("to")
            ?: return AdapterResult.invalid(command, "toIndex is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        if (from !in layer.effects.indices || to !in layer.effects.indices) {
            return AdapterResult.invalid(command, "Effect indices out of range (0..${layer.effects.lastIndex}).")
        }
        val result = ctx.updateScene(command, "MCP reorder effect") { s ->
            s.update(layerId) { it.moveEffect(from, to) }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject().put("layerId", layerId).put("fromIndex", from).put("toIndex", to),
        )
    }

    private fun toggleEffect(command: String, args: JSONObject): AdapterResult {
        val layerId = args.optLongOrNull("layerId")
            ?: return AdapterResult.invalid(command, "layerId is required.")
        val index = args.optIntOrNull("index") ?: args.optIntOrNull("effectIndex")
            ?: return AdapterResult.invalid(command, "index is required.")
        val scene = ctx.activeScene()
            ?: return AdapterResult.notFound(command, "No active project scene is open.")
        val layer = scene.layer(layerId)
            ?: return AdapterResult.notFound(command, "Layer not found: $layerId")
        val target = layer.effects.getOrNull(index)
            ?: return AdapterResult.notFound(command, "Effect index $index not found on layer $layerId.")
        val currentlyHidden = target["hidden"] == "true"
        val enabled = if (args.has("enabled") && !args.isNull("enabled")) {
            args.optBoolean("enabled")
        } else {
            currentlyHidden
        }
        val result = ctx.updateScene(command, "MCP toggle effect") { s ->
            s.update(layerId) { l -> l.withEffect(index) { it.with("hidden", if (enabled) "false" else "true") } }
        }
        if (!result.ok) return result
        return AdapterResult.ok(
            command,
            JSONObject().put("layerId", layerId).put("index", index).put("enabled", enabled),
        )
    }

    private fun listFavorites(command: String): AdapterResult {
        val favs = ctx.effectFavorites().sorted()
        return AdapterResult.ok(command, JSONObject().put("favorites", JSONArray(favs)))
    }

    private fun toggleFavorite(command: String, args: JSONObject): AdapterResult {
        if (!ctx.allowRemoteEdits) {
            return AdapterResult.forbidden(command, "Remote edits are disabled by server policy.")
        }
        val effectId = args.optStringOrNull("effectId") ?: args.optStringOrNull("id")
            ?: return AdapterResult.invalid(command, "effectId is required.")
        val current = effectId in ctx.effectFavorites()
        val next = if (args.has("favorite") && !args.isNull("favorite")) args.optBoolean("favorite") else !current
        if (!ctx.setEffectFavorite(effectId, next)) {
            return AdapterResult.unavailable(command, "Host does not support persisting effect favorites.")
        }
        return AdapterResult.ok(command, JSONObject().put("effectId", effectId).put("favorite", next))
    }

    private fun findDefinition(catalog: EffectCatalog, rawId: String): EffectDefinition? =
        catalog.find(rawId)
            ?: catalog.find("absent.$rawId")
            ?: catalog.definitions.firstOrNull { it.key.equals(rawId, ignoreCase = true) }

    private fun effectSummaryJson(def: EffectDefinition): JSONObject = JSONObject()
        .put("id", def.id)
        .put("key", def.key)
        .put("name", def.name)
        .put("category", def.category ?: JSONObject.NULL)
        .put("description", def.description)
        .put("native", def.native)
        .put("paramCount", def.params.size)
        .put("presetCount", def.presets.size)
        .put("since", def.since ?: JSONObject.NULL)

    private fun paramSchemaJson(p: EffectParam): JSONObject = JSONObject()
        .put("id", p.id)
        .put("label", p.label)
        .put("kind", p.kind)
        .put("type", p.type)
        .put("default", p.default)
        .put("min", if (p.min > -Float.MAX_VALUE / 2) p.min.toDouble() else JSONObject.NULL)
        .put("max", if (p.max < Float.MAX_VALUE / 2) p.max.toDouble() else JSONObject.NULL)
        .put("step", p.step.toDouble())
        .put("percent", p.percent)
        .put("pixels", p.pixels)
        .put("unit", p.unit)
        .put("options", JSONArray(p.options))
        .put("section", p.section ?: JSONObject.NULL)
}
