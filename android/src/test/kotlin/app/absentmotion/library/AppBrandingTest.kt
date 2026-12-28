package app.absentmotion.library

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AppBrandingTest {
    @Test fun brandConstantsMatchEliteMotion() {
        assertEquals("Elite Motion", APP_BRAND_NAME)
        assertEquals("Elite", APP_SHORT_NAME)
        assertTrue(APP_TAGLINE.isNotBlank())
    }

    @Test fun allPresetsHaveUniqueIdsAliasSuffixesAndValidColors() {
        val all = AppIconPreset.entries
        assertEquals(6, all.size)
        assertEquals(5, AppIconPreset.builtIn.size)
        assertEquals(all.size, all.map { it.id }.toSet().size)
        assertEquals(all.size, all.map { it.aliasSuffix }.toSet().size)
        assertEquals(all.size, all.map { it.label }.toSet().size)
        for (preset in all) {
            assertTrue("aliasSuffix must start with dot for $preset", preset.aliasSuffix.startsWith("."))
            assertTrue("drawableName must be non-blank for $preset", preset.drawableName.isNotBlank())
            assertTrue("primaryHex invalid for $preset", BrandingConfig.isValidHex(preset.primaryHex))
            assertTrue("accentHex invalid for $preset", BrandingConfig.isValidHex(preset.accentHex))
            assertTrue("bgHex invalid for $preset", BrandingConfig.isValidHex(preset.bgHex))
        }
    }

    @Test fun aliasPlanAlwaysEnablesExactlyOneComponentAndDisablesOthers() {
        val pkg = "app.absentmotion"
        val expectedAll = AppIconPreset.builtIn.map { "$pkg${it.aliasSuffix}" }.toSet()
        for (preset in AppIconPreset.entries) {
            val plan = AppIconAliasPlan.forPreset(pkg, preset)
            assertTrue(plan.enableComponent.startsWith("$pkg."))
            assertEquals(4, plan.disableComponents.size)
            assertFalse(plan.enableComponent in plan.disableComponents)
            assertEquals(expectedAll, plan.allComponents.toSet())
            if (preset == AppIconPreset.CUSTOM) {
                assertEquals(AppIconPreset.ELITE_BADGE, plan.activePreset)
                assertEquals("$pkg.EliteBadgeAlias", plan.enableComponent)
            } else {
                assertEquals(preset, plan.activePreset)
                assertEquals("$pkg${preset.aliasSuffix}", plan.enableComponent)
            }
        }
        val normalized = AppIconAliasPlan.forPreset("  app.absentmotion.  ", AppIconPreset.GOLD)
        assertEquals("app.absentmotion.GoldAlias", normalized.enableComponent)
        val defaulted = AppIconAliasPlan.forPreset("", AppIconPreset.STEALTH)
        assertEquals("app.absentmotion.StealthAlias", defaulted.enableComponent)
    }

    @Test fun brandingConfigJsonRoundTripPreservesAllFields() {
        val builtIn = BrandingConfig(
            activePreset = AppIconPreset.NEON,
            customLogo = null,
            displayLabel = "Elite \"Pro\" Studio",
        )
        val builtInDecoded = BrandingConfig.decode(BrandingConfig.encode(builtIn))
        assertEquals(AppIconPreset.NEON, builtInDecoded.activePreset)
        assertNull(builtInDecoded.customLogo)
        assertEquals("Elite \"Pro\" Studio", builtInDecoded.displayLabel)

        val custom = BrandingConfig(
            activePreset = AppIconPreset.CUSTOM,
            customLogo = CustomLogoSpec(
                path = "branding/custom_logo.png",
                label = "Squad \\ Alpha",
                cornerShape = LogoShape.HEXAGON,
                paddingFraction = 0.145f,
                tintHex = "#38bdf8",
            ),
            displayLabel = "Elite Motion HQ",
        )
        val encoded = custom.toJson()
        val decoded = BrandingConfig.decode(encoded)
        assertEquals(AppIconPreset.CUSTOM, decoded.activePreset)
        assertEquals("Elite Motion HQ", decoded.displayLabel)
        val logo = decoded.customLogo
        assertNotNull(logo)
        assertEquals("branding/custom_logo.png", logo!!.path)
        assertEquals("Squad \\ Alpha", logo.label)
        assertEquals(LogoShape.HEXAGON, logo.cornerShape)
        assertEquals(0.145f, logo.paddingFraction, 0.0005f)
        assertEquals("#38BDF8", logo.tintHex)
    }

    @Test fun malformedAndEmptyJsonFallbackSafelyToDefaults() {
        val defaults = BrandingConfig()
        assertEquals(defaults, BrandingConfig.decode(null))
        assertEquals(defaults, BrandingConfig.decode(""))
        assertEquals(defaults, BrandingConfig.decode("   "))
        assertEquals(defaults, BrandingConfig.decode("{not json"))
        assertEquals(defaults, BrandingConfig.decode("[]"))
        assertEquals(defaults, BrandingConfig.decode("{\"activePreset\":\"gold\"} trailing"))

        val unknownEnums = BrandingConfig.decode(
            "{\"activePreset\":\"unknown_icon\",\"displayLabel\":\"\",\"customLogo\":{\"path\":\"branding/x.png\",\"cornerShape\":\"star\",\"paddingFraction\":9.9,\"tintHex\":\"nope\"}}",
        )
        assertEquals(AppIconPreset.ELITE_BADGE, unknownEnums.activePreset)
        assertEquals(APP_BRAND_NAME, unknownEnums.displayLabel)
        assertEquals(LogoShape.SHIELD, unknownEnums.customLogo!!.cornerShape)
        assertEquals(BrandingConfig.MAX_PADDING, unknownEnums.customLogo!!.paddingFraction, 0.0001f)
        assertNull(unknownEnums.customLogo!!.tintHex)
    }

    @Test fun validationClampsPaddingAndCapsLabelLength() {
        assertEquals(0f, BrandingConfig.clampPadding(-0.5f), 0.0001f)
        assertEquals(0.25f, BrandingConfig.clampPadding(0.95f), 0.0001f)
        assertEquals(0.12f, BrandingConfig.clampPadding(0.12f), 0.0001f)
        assertEquals(BrandingConfig.DEFAULT_PADDING, BrandingConfig.clampPadding(Float.NaN), 0.0001f)
        assertEquals(BrandingConfig.DEFAULT_PADDING, BrandingConfig.clampPadding(Float.POSITIVE_INFINITY), 0.0001f)

        val longLabel = "A".repeat(BrandingConfig.MAX_LABEL_LENGTH + 20)
        assertEquals(BrandingConfig.MAX_LABEL_LENGTH, BrandingConfig.sanitizeLabel(longLabel).length)
        assertEquals("Elite Ops", BrandingConfig.sanitizeLabel("Elite\u0000\n\t Ops\u007F"))
        assertEquals(APP_BRAND_NAME, BrandingConfig.sanitizeLabel("   \n\t  "))

        val prefix = "E".repeat(BrandingConfig.MAX_LABEL_LENGTH - 1)
        val withSurrogate = prefix + "\uD83D\uDE80"
        assertEquals(BrandingConfig.MAX_LABEL_LENGTH - 1, BrandingConfig.sanitizeLabel(withSurrogate).length)

        val invalidConfig = BrandingConfig(
            activePreset = AppIconPreset.CUSTOM,
            customLogo = CustomLogoSpec(
                path = "../evil.png",
                label = longLabel,
                cornerShape = LogoShape.CIRCLE,
                paddingFraction = 2f,
                tintHex = "bad",
            ),
            displayLabel = longLabel,
        ).validated()
        assertNull(invalidConfig.customLogo)
        assertEquals(BrandingConfig.MAX_LABEL_LENGTH, invalidConfig.displayLabel.length)
    }

    @Test fun hexValidationAcceptsValidFormatsAndRejectsInvalid() {
        assertTrue(BrandingConfig.isValidHex("#F07850"))
        assertTrue(BrandingConfig.isValidHex("#f07850"))
        assertTrue(BrandingConfig.isValidHex("38bdf8"))
        assertTrue(BrandingConfig.isValidHex("#80FF4D4D"))
        assertEquals("#F07850", BrandingConfig.normalizeHex("f07850"))
        assertEquals("#80FF4D4D", BrandingConfig.normalizeHex(" #80ff4d4d "))

        assertFalse(BrandingConfig.isValidHex(null))
        assertFalse(BrandingConfig.isValidHex(""))
        assertFalse(BrandingConfig.isValidHex("#123"))
        assertFalse(BrandingConfig.isValidHex("#12345"))
        assertFalse(BrandingConfig.isValidHex("#ZZZZZZ"))
        assertFalse(BrandingConfig.isValidHex("orange"))
        assertFalse(BrandingConfig.isValidHex("#123456789"))
    }

    @Test fun safeLogoPathRejectsTraversalSchemesAndControlChars() {
        assertTrue(BrandingConfig.isSafeLogoPath("branding/custom_logo.png"))
        assertTrue(BrandingConfig.isSafeLogoPath("/data/user/0/app.absentmotion/files/branding/custom_logo.png"))

        assertFalse(BrandingConfig.isSafeLogoPath(""))
        assertFalse(BrandingConfig.isSafeLogoPath("   "))
        assertFalse(BrandingConfig.isSafeLogoPath("../secret.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/../../etc/passwd"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/./custom_logo.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding\\custom_logo.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/logo\u0000.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/logo\n.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/logo\u007F.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("file:///etc/passwd"))
        assertFalse(BrandingConfig.isSafeLogoPath("https://evil.com/icon.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("//server/share/icon.png"))
        assertFalse(BrandingConfig.isSafeLogoPath("branding/"))
        assertFalse(BrandingConfig.isSafeLogoPath("a".repeat(BrandingConfig.MAX_PATH_LENGTH + 1) + ".png"))
    }
}
