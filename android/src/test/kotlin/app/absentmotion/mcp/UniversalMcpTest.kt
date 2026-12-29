package app.absentmotion.mcp

import app.absentmotion.mcp.adapters.AdapterErrorCode
import app.absentmotion.mcp.adapters.AdapterHub
import app.absentmotion.mcp.adapters.AdapterResult
import app.absentmotion.mcp.adapters.AiEnginesAdapter
import app.absentmotion.mcp.adapters.DefaultEngineContext
import app.absentmotion.mcp.adapters.EffectCatalogAdapter
import app.absentmotion.mcp.adapters.SpeedGraphAdapter
import app.absentmotion.mcp.adapters.VfxAdapterBridge
import app.absentmotion.model.Scene
import app.absentmotion.model.keyframes
import app.absentmotion.model.speedCurve
import app.absentmotion.model.effects
import app.absentmotion.model.PropRef
import app.absentmotion.vfx.VfxEngine
import app.absentmotion.vfx.VfxPresets
import app.absentmotion.vfx.VfxQualityProfile
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

class UniversalMcpTest {

    @Test
    fun registryHas120UniqueCanonicalCommandsAndExportsSchemas() {
        val registry = McpRegistry()
        val all = registry.listCommands()
        assertEquals(120, registry.size())
        assertEquals(120, all.size)

        val uniqueNames = all.map { it.name }.toSet()
        assertEquals(120, uniqueNames.size)

        assertEquals("project.create", registry.resolveName("create_project"))
        assertEquals("layer.add", registry.resolveName("add_layer"))

        val mcpTools = registry.toMcpToolsJson()
        val openAiTools = registry.toOpenAiToolsJson()
        val geminiFns = registry.toGeminiFunctionsJson()
        assertEquals(120, mcpTools.length())
        assertEquals(120, openAiTools.length())
        assertEquals(120, geminiFns.length())

        val firstOpenAi = openAiTools.getJSONObject(0)
        assertEquals("function", firstOpenAi.getString("type"))
        assertTrue(firstOpenAi.getJSONObject("function").has("parameters"))

        val firstGemini = geminiFns.getJSONObject(0)
        assertTrue(firstGemini.has("name"))
        assertTrue(firstGemini.has("parameters"))

        val unbound = registry.dispatch("project.create", JSONObject().put("title", "NoHost"))
        assertFalse(unbound.success)
        assertEquals(McpErrorCode.CAPABILITY_UNAVAILABLE, unbound.errorCode)
    }

    @Test
    fun schemaValidatorReportsTypeRequiredEnumRangeItemsAndAdditionalProperties() {
        val schema = JSONObject()
            .put("type", "object")
            .put("required", JSONArray().put("name").put("mode"))
            .put("additionalProperties", false)
            .put(
                "properties",
                JSONObject()
                    .put("name", JSONObject().put("type", "string").put("minLength", 2))
                    .put("mode", JSONObject().put("type", "string").put("enum", JSONArray().put("fast").put("quality")))
                    .put("fps", JSONObject().put("type", "integer").put("minimum", 1).put("maximum", 120))
                    .put(
                        "tags",
                        JSONObject()
                            .put("type", "array")
                            .put("items", JSONObject().put("type", "string")),
                    ),
            )

        val valid = McpSchemaValidator.validate(
            schema,
            JSONObject()
                .put("name", "Smoke")
                .put("mode", "fast")
                .put("fps", 60)
                .put("tags", JSONArray().put("vfx")),
        )
        assertTrue(valid.valid)
        assertTrue(valid.errors.isEmpty())

        val invalid = McpSchemaValidator.validate(
            schema,
            JSONObject()
                .put("name", "A")
                .put("mode", "turbo")
                .put("fps", 240)
                .put("tags", JSONArray().put(42))
                .put("unexpected", true),
        )
        assertFalse(invalid.valid)
        val codes = invalid.errors.map { it.code }.toSet()
        assertTrue(codes.contains("MIN_LENGTH"))
        assertTrue(codes.contains("ENUM_MISMATCH"))
        assertTrue(codes.contains("MAXIMUM"))
        assertTrue(codes.contains("TYPE_MISMATCH"))
        assertTrue(codes.contains("ADDITIONAL_PROPERTY"))

        val missingReq = McpSchemaValidator.validate(schema, JSONObject())
        assertFalse(missingReq.valid)
        assertEquals(2, missingReq.errors.count { it.code == "REQUIRED" })
    }

    @Test
    fun jobManagerHandlesProgressCompletionCancellationAndHistoryCap() {
        val manager = McpJobManager(maxRetainedJobs = 3, maxWorkers = 2)
        try {
            val doneLatch = CountDownLatch(1)
            val snap = manager.submit("export.video") { ctx ->
                ctx.updateProgress(50, "encoding", "halfway")
                ctx.setOutputPath("/tmp/out.mp4")
                doneLatch.countDown()
                McpJobResult(result = JSONObject().put("frames", 30), outputPath = "/tmp/out.mp4")
            }
            assertTrue(doneLatch.await(3, TimeUnit.SECONDS))
            var completed = manager.getStatus(snap.jobId)
            val deadline = System.currentTimeMillis() + 3000L
            while (completed != null && !completed.isFinished && System.currentTimeMillis() < deadline) {
                Thread.sleep(10L)
                completed = manager.getStatus(snap.jobId)
            }
            assertNotNull(completed)
            assertEquals(McpJobStatus.COMPLETED, completed!!.status)
            assertEquals(100, completed.progress)
            assertEquals("/tmp/out.mp4", completed.outputPath)

            val startedLatch = CountDownLatch(1)
            val cancelSnap = manager.submit("vfx.bake_cache") { ctx ->
                startedLatch.countDown()
                while (!ctx.isCancelled) {
                    Thread.sleep(10L)
                }
                ctx.throwIfCancelled()
                McpJobResult()
            }
            assertTrue(startedLatch.await(3, TimeUnit.SECONDS))
            manager.cancel(cancelSnap.jobId)
            var cancelled = manager.getStatus(cancelSnap.jobId)
            val cancelDeadline = System.currentTimeMillis() + 3000L
            while (cancelled != null && !cancelled.isFinished && System.currentTimeMillis() < cancelDeadline) {
                Thread.sleep(10L)
                cancelled = manager.getStatus(cancelSnap.jobId)
            }
            assertNotNull(cancelled)
            assertEquals(McpJobStatus.CANCELLED, cancelled!!.status)

            repeat(5) { idx ->
                val j = manager.submit("job.cap.$idx") { McpJobResult() }
                val waitEnd = System.currentTimeMillis() + 2000L
                while (manager.getStatus(j.jobId)?.isFinished != true && System.currentTimeMillis() < waitEnd) {
                    Thread.sleep(5L)
                }
            }
            assertTrue(manager.listJobs(includeFinished = true, limit = 10).size <= 3)
        } finally {
            manager.close()
        }
    }

    @Test
    fun transactionManagerRollsBackAndTracksDestructiveFlag() {
        var state = 10
        val hook = object : McpRollbackHook {
            override fun capture(): Any = state
            override fun restore(snapshot: Any?) {
                state = snapshot as Int
            }
        }
        val txMgr = McpTransactionManager(hook)
        val tx = txMgr.begin("edit-sequence")
        assertTrue(tx.hasSnapshot)
        state = 25
        assertTrue(txMgr.recordStep(tx.transactionId, "layer.update", destructive = false))
        val rb = txMgr.rollback(tx.transactionId)
        assertTrue(rb.success)
        assertFalse(rb.destructive)
        assertEquals(10, state)

        val dtx = txMgr.begin("destructive-edit")
        state = 99
        assertTrue(txMgr.recordStep(dtx.transactionId, "layer.delete", destructive = true))
        val dRb = txMgr.rollback(dtx.transactionId)
        assertTrue(dRb.success)
        assertTrue(dRb.destructive)
        assertTrue(dRb.warnings.isNotEmpty())
        assertEquals(10, state)

        val batchFail = txMgr.executeBatch(
            steps = listOf(
                McpBatchStep("layer.update", destructive = false),
                McpBatchStep("layer.bad", destructive = false),
            ),
            stopOnError = true,
            rollbackOnError = true,
        ) { step ->
            if (step.command == "layer.update") {
                state = 77
                McpEnvelope.ok(step.command)
            } else {
                McpEnvelope.error(step.command, McpErrorCode.INTERNAL_ERROR, "boom")
            }
        }
        assertFalse(batchFail.success)
        assertTrue(batchFail.result?.optBoolean("rolled_back") == true)
        assertEquals(10, state)
    }

    @Test
    fun capabilityReportIsHonestAndDefaultsToFalse() {
        val empty = CapabilityReport.empty(platform = "jvm-test")
        assertFalse(empty.realEngineRender)
        assertFalse(empty.vulkanCompute)
        assertFalse(empty.nativeAi)
        assertFalse(empty.vfxCpuEngine)
        assertFalse(empty.vfxGpuCompute)

        val built = CapabilityReport.build(
            platform = "jvm-test",
            aiModelsProvider = { emptyList() },
            gpuBackendsProvider = { emptyList() },
            nativeAi = true,
            vulkanCompute = true,
            vfxGpuCompute = true,
            vfxCpuEngine = true,
        )
        assertFalse("nativeAi must stay false when no AI models exist", built.nativeAi)
        assertFalse("vulkanCompute must stay false when no GPU backend exists", built.vulkanCompute)
        assertFalse("vfxGpuCompute must stay false when no GPU backend exists", built.vfxGpuCompute)
        assertTrue(built.vfxCpuEngine)
    }

    @Test
    fun effectCatalogAdapterLoadsDynamicallyFromAssets() {
        val ctx = DefaultEngineContext()
        val adapter = EffectCatalogAdapter(ctx)
        val res = adapter.execute("effect.list_catalog", JSONObject().put("limit", 20))
        assertTrue("expected effect catalog to load dynamically: ${res.error}", res.ok)
        val data = res.data!!
        val catalogSize = data.getInt("catalogSize")
        val effects = data.getJSONArray("effects")
        assertTrue("expected non-empty catalog", catalogSize > 0)
        assertTrue("expected returned effect entries", effects.length() > 0)

        val firstId = effects.getJSONObject(0).getString("id")
        val desc = adapter.execute("effect.describe", JSONObject().put("effectId", firstId))
        assertTrue(desc.ok)
        assertEquals(firstId, desc.data!!.getString("id"))
        assertTrue(desc.data.has("params"))
    }

    @Test
    fun speedGraphAdapterModifiesRealSpeedCurve() {
        var scene: Scene? = Scene.create("SpeedTest", 1080, 1920, 30, 0xFF000000.toInt())
        val ctx = DefaultEngineContext(
            sceneGetter = { scene },
            sceneSetter = { next, _ ->
                scene = next
                true
            },
        )
        val hub = AdapterHub(ctx)
        val added = hub.dispatch(
            "layer.add",
            JSONObject().put("kind", "video").put("label", "Clip").put("durationMs", 2000).put("mediaUri", "file:///tmp/test.mp4"),
        )
        assertTrue(added.ok)
        val layerId = added.data!!.getLong("id")

        val speedAdapter = SpeedGraphAdapter(ctx)
        val setRes = speedAdapter.execute(
            "timeline.set_speed_curve",
            JSONObject()
                .put("layerId", layerId)
                .put("action", "set")
                .put(
                    "points",
                    JSONArray()
                        .put(JSONObject().put("u", 0.0).put("speed", 1.0))
                        .put(JSONObject().put("u", 0.5).put("speed", 2.0))
                        .put(JSONObject().put("u", 1.0).put("speed", 0.5)),
                ),
        )
        assertTrue("speed curve set failed: ${setRes.error}", setRes.ok)
        val rawKeys = scene?.layer(layerId)?.node?.child("speedMap")?.keyframes.orEmpty()
        assertEquals(3, rawKeys.size)

        val easeRes = speedAdapter.execute(
            "timeline.set_speed_curve",
            JSONObject()
                .put("layerId", layerId)
                .put("action", "set_easing")
                .put("index", 1)
                .put("handles", JSONArray().put(0.25).put(0.1).put(0.25).put(1.0)),
        )
        assertTrue(easeRes.ok)
        assertTrue(scene?.layer(layerId)?.node?.child("speedMap")?.keyframes.orEmpty()[1].e?.startsWith("cubicBezier") == true)
    }

    @Test
    fun aiEnginesAdapterReturnsHonestModelRequiredAndUnavailable() {
        val ctx = DefaultEngineContext(androidContext = null, nativeAiFlag = { false })
        val adapter = AiEnginesAdapter(ctx)

        val list = adapter.execute("ai.list_models", JSONObject())
        assertTrue(list.ok)
        assertFalse(list.data!!.getBoolean("nativeAiAvailable"))
        assertEquals(0, list.data.getInt("installedCount"))
        assertTrue(list.data.getInt("totalCount") > 0)

        val cutout = adapter.execute("ai.cutout_apply", JSONObject())
        assertFalse(cutout.ok)
        assertEquals(AdapterErrorCode.MODEL_REQUIRED, cutout.error?.code)

        val captions = adapter.execute("ai.captions_generate", JSONObject())
        assertFalse(captions.ok)
        assertEquals(AdapterErrorCode.CAPABILITY_UNAVAILABLE, captions.error?.code)

        val srt = adapter.execute(
            "ai.subtitles_export",
            JSONObject()
                .put("format", "srt")
                .put(
                    "cues",
                    JSONArray().put(
                        JSONObject().put("text", "Hello world").put("startMs", 0).put("endMs", 1500),
                    ),
                ),
        )
        assertTrue(srt.ok)
        assertTrue(srt.data!!.getString("content").contains("Hello world"))
    }

    @Test
    fun multiStepAiWorkflowIntegrationAcrossHubAdaptersAndVfxEngine() {
        var scene: Scene? = null
        val vfxEngine = VfxEngine()
        val vfxBridge = object : VfxAdapterBridge {
            override val isAvailable: Boolean = true
            override val gpuComputeAvailable: Boolean = false

            override fun listPresets(category: String?, query: String?): AdapterResult {
                val items = if (query != null) VfxPresets.search(query) else VfxPresets.all()
                return AdapterResult.ok("vfx.list_presets", JSONObject().put("count", items.size))
            }

            override fun createSystem(args: JSONObject): AdapterResult {
                val presetId = args.optString("presetId", "white_smoke")
                val id = args.optString("systemId", "smoke_sys_1")
                val sim = vfxEngine.createFromPreset(presetId, id = id, quality = VfxQualityProfile.PREVIEW)
                    ?: return AdapterResult.notFound("vfx.create_system", "Preset not found: $presetId")
                return AdapterResult.ok(
                    "vfx.create_system",
                    JSONObject()
                        .put("systemId", sim.config.id)
                        .put("presetId", sim.config.presetId)
                        .put("maxParticles", sim.config.maxParticles),
                )
            }

            override fun getSystem(systemId: String): AdapterResult {
                val sim = vfxEngine.getSimulation(systemId)
                    ?: return AdapterResult.notFound("vfx.get_system", "System not found: $systemId")
                return AdapterResult.ok(
                    "vfx.get_system",
                    JSONObject().put("systemId", sim.config.id).put("activeCount", sim.activeCount),
                )
            }

            override fun updateEmitter(systemId: String, args: JSONObject): AdapterResult =
                AdapterResult.unavailable("vfx.update_emitter", "Not needed in test")

            override fun addForce(systemId: String, args: JSONObject): AdapterResult =
                AdapterResult.unavailable("vfx.add_force", "Not needed in test")

            override fun removeForce(systemId: String, forceId: String): AdapterResult =
                AdapterResult.unavailable("vfx.remove_force", "Not needed in test")

            override fun addCollider(systemId: String, args: JSONObject): AdapterResult =
                AdapterResult.unavailable("vfx.add_collider", "Not needed in test")

            override fun removeCollider(systemId: String, colliderId: String): AdapterResult =
                AdapterResult.unavailable("vfx.remove_collider", "Not needed in test")

            override fun stepPreview(systemId: String, timeSec: Float, maxSamples: Int): AdapterResult {
                val snap = vfxEngine.step(systemId, if (timeSec > 0f) timeSec else 1f / 30f)
                    ?: return AdapterResult.notFound("vfx.step_preview", "System not found: $systemId")
                return AdapterResult.ok("vfx.step_preview", JSONObject().put("count", snap.count))
            }

            override fun bakeCache(systemId: String, args: JSONObject): AdapterResult =
                AdapterResult.unavailable("vfx.bake_cache", "Not needed in test")
        }

        val ctx = DefaultEngineContext(
            vfxBridge = vfxBridge,
            sceneGetter = { scene },
            sceneSetter = { next, _ ->
                scene = next
                true
            },
        )
        val hub = AdapterHub(ctx)

        val proj = hub.dispatch(
            "project.create",
            JSONObject().put("title", "AI Smoke Reel").put("width", 1080).put("height", 1920).put("fps", 30).put("durationMs", 4000),
        )
        assertTrue(proj.ok)
        assertNotNull(scene)
        assertEquals("AI Smoke Reel", scene!!.title)

        val layerRes = hub.dispatch(
            "layer.add",
            JSONObject().put("kind", "video").put("label", "HeroCard").put("durationMs", 3000).put("mediaUri", "file:///tmp/hero.mp4"),
        )
        assertTrue(layerRes.ok)
        val layerId = layerRes.data!!.getLong("id")

        val catalogRes = hub.dispatch("effect.list_catalog", JSONObject().put("limit", 1))
        assertTrue(catalogRes.ok)
        val effectId = catalogRes.data!!.getJSONArray("effects").getJSONObject(0).getString("id")

        val addFx = hub.dispatch("effect.add", JSONObject().put("layerId", layerId).put("effectId", effectId))
        assertTrue("effect.add failed: ${addFx.error}", addFx.ok)

        val speedRes = hub.dispatch(
            "timeline.set_speed_curve",
            JSONObject()
                .put("layerId", layerId)
                .put("action", "set")
                .put(
                    "points",
                    JSONArray()
                        .put(JSONObject().put("u", 0.0).put("speed", 1.0))
                        .put(JSONObject().put("u", 0.5).put("speed", 1.5))
                        .put(JSONObject().put("u", 1.0).put("speed", 1.0)),
                ),
        )
        assertTrue(speedRes.ok)

        val kf0 = hub.dispatch(
            "keyframe.set",
            JSONObject().put("layerId", layerId).put("property", "opacity").put("t", 0.0).put("value", "0"),
        )
        val kf1 = hub.dispatch(
            "keyframe.set",
            JSONObject().put("layerId", layerId).put("property", "opacity").put("t", 1.0).put("value", "1"),
        )
        assertTrue(kf0.ok && kf1.ok)

        val ease = hub.dispatch(
            "keyframe.set_easing",
            JSONObject()
                .put("layerId", layerId)
                .put("property", "opacity")
                .put("index", 1)
                .put("easing", "cubicBezier 0.42 0 0.58 1"),
        )
        assertTrue("keyframe.set_easing failed: ${ease.error}", ease.ok)

        val smoke = hub.dispatch(
            "vfx.create_system",
            JSONObject().put("presetId", "white_smoke").put("systemId", "smoke_hero"),
        )
        assertTrue(smoke.ok)
        assertEquals("smoke_hero", smoke.data!!.getString("systemId"))

        val finalLayer = scene.layer(layerId)!!
        assertEquals(1, finalLayer.effects.size)
        assertEquals(3, finalLayer.node.child("speedMap")?.keyframes.orEmpty().size)
        val opacityKeys = finalLayer.element(PropRef.Opacity)!!.keyframes
        assertEquals(2, opacityKeys.size)
        assertTrue(opacityKeys[1].e?.contains("cubicBezier") == true)
        assertNotNull(vfxEngine.getSimulation("smoke_hero"))
    }
}
