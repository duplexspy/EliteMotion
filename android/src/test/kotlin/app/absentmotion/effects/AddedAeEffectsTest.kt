package app.absentmotion.effects

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AddedAeEffectsTest {
    private val pack = File("../shared/assets/effects")
    private val addedKeys = listOf(
        "tiltshift",
        "opticscomp",
        "infinitezoom",
        "glint",
        "colorama",
        "bleachbypass",
        "tritone",
        "tvdamage",
        "posterizetime",
        "trails",
        "zap",
    )

    @Test
    fun allAddedEffectsParseWithValidSchemaAndUniqueNames() {
        val seenNames = mutableSetOf<String>()
        val declared = Regex("""(layout\s*\(\s*color\s*\)\s*)?uniform\s+(\w+)\s+(\w+)\s*;""")
        val reservedBuiltins = setOf(
            "mix", "length", "distance", "smoothstep", "step", "abs", "sin", "cos",
            "pow", "clamp", "dot", "mod", "fract", "floor", "sqrt", "exp", "log", "min", "max",
        )
        for (key in addedKeys) {
            val file = File(pack, "$key.json")
            assertTrue("$key.json should exist", file.isFile)
            val json = JSONObject(file.readText())
            val def = EffectDefinition.parse(json)
            assertEquals("absent.$key", def.id)
            assertEquals(key, def.key)
            assertTrue("$key category", def.category in EffectCatalog.Categories)
            assertTrue("$key name", def.name.isNotBlank())
            assertTrue("$key unique name ${def.name}", seenNames.add(def.name))
            assertTrue("$key description ends with punctuation", def.description.endsWith(".") || def.description.endsWith("!") || def.description.endsWith("?"))
            assertFalse("$key must not be native", def.native)
            assertNotNull("$key sksl", def.sksl)
            val sksl = def.sksl!!
            assertFalse("$key sksl must not contain //", sksl.contains("//"))
            assertFalse("$key sksl must not contain /*", sksl.contains("/*"))
            assertTrue("$key main signature", Regex("""half4\s+main\s*\(\s*float2\s+\w+\s*\)""").containsMatchIn(sksl))
            assertFalse("$key must not declare pos", Regex("""\b(float2|half2|float|half)\s+pos\b""").containsMatchIn(sksl))

            val paramIds = def.params.map { it.id }
            assertEquals("$key duplicate param ids", paramIds.size, paramIds.toSet().size)
            for (p in def.params) {
                assertTrue("$key.${p.id} label", p.label.isNotBlank())
                assertFalse("$key.${p.id} shadows SkSL builtin", p.id in reservedBuiltins)
                if (p.kind == "float" || p.kind == "angle") {
                    val value = p.default.toFloat()
                    assertTrue("$key.${p.id} min <= max", p.min <= p.max)
                    assertTrue("$key.${p.id} default in range", value in p.min..p.max)
                    assertTrue("$key.${p.id} step > 0", p.step > 0f)
                }
            }

            val uniforms = declared.findAll(sksl).associate { it.groupValues[3] to (it.groupValues[2] to it.groupValues[1].isNotEmpty()) }
            val expected = mapOf("image" to ("shader" to false), "size" to ("float2" to false), "time" to ("float" to false)) +
                def.params.filter { it.kind != "text" }.associate { p ->
                    p.id to when (p.kind) {
                        "point" -> "float2" to false
                        "color" -> "half4" to true
                        else -> "float" to false
                    }
                }
            assertEquals("$key uniforms contract", expected, uniforms)

            val instance = def.instance()
            assertEquals("effect", instance.name)
            assertEquals("absent.$key", instance["id"])
        }
    }

    @Test
    fun addedEffectNamesDoNotCollideWithExistingEffects() {
        val existingNames = pack.listFiles()!!
            .filter { it.extension == "json" && it.name !in setOf("index.json", "releases.json", "foreign.json") && it.nameWithoutExtension !in addedKeys }
            .mapNotNull { JSONObject(it.readText()).optString("name").takeIf(String::isNotBlank) }
            .toSet()
        for (key in addedKeys) {
            val name = JSONObject(File(pack, "$key.json").readText()).getString("name")
            assertFalse("$key collides with existing effect name $name", name in existingNames)
        }
    }
}
