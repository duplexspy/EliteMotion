package app.absentmotion.library

const val APP_BRAND_NAME = "Elite Motion"
const val APP_SHORT_NAME = "Elite"
const val APP_TAGLINE = "Tactical Motion Graphics & Video Studio"

enum class AppIconPreset(
    val id: String,
    val label: String,
    val aliasSuffix: String,
    val drawableName: String,
    val primaryHex: String,
    val accentHex: String,
    val bgHex: String,
) {
    ELITE_BADGE(
        id = "elite_badge",
        label = "Elite Badge",
        aliasSuffix = ".EliteBadgeAlias",
        drawableName = "ic_elite_badge",
        primaryHex = "#C7CEDB",
        accentHex = "#F07850",
        bgHex = "#0B0D12",
    ),
    STEALTH(
        id = "stealth",
        label = "Stealth Ops",
        aliasSuffix = ".StealthAlias",
        drawableName = "ic_elite_badge_stealth",
        primaryHex = "#94A3B8",
        accentHex = "#FFFFFF",
        bgHex = "#0A0A0C",
    ),
    GOLD(
        id = "gold",
        label = "Commander Gold",
        aliasSuffix = ".GoldAlias",
        drawableName = "ic_elite_badge_gold",
        primaryHex = "#F2C14E",
        accentHex = "#FFE082",
        bgHex = "#12110E",
    ),
    NEON(
        id = "neon",
        label = "Cyber Tactical",
        aliasSuffix = ".NeonAlias",
        drawableName = "ic_elite_badge_neon",
        primaryHex = "#7C3AED",
        accentHex = "#38BDF8",
        bgHex = "#070B1E",
    ),
    EMBER(
        id = "ember",
        label = "Crimson Strike",
        aliasSuffix = ".EmberAlias",
        drawableName = "ic_elite_badge_ember",
        primaryHex = "#F87171",
        accentHex = "#FF4D4D",
        bgHex = "#120A0C",
    ),
    CUSTOM(
        id = "custom",
        label = "Custom Logo",
        aliasSuffix = ".CustomAlias",
        drawableName = "ic_elite_badge",
        primaryHex = "#E2E8F0",
        accentHex = "#F07850",
        bgHex = "#0B0D12",
    ),
    ;

    val isBuiltIn: Boolean get() = this != CUSTOM

    companion object {
        val builtIn: List<AppIconPreset> = entries.filter { it.isBuiltIn }

        fun fromId(id: String?): AppIconPreset =
            if (id == null) ELITE_BADGE
            else entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) } ?: ELITE_BADGE
    }
}

enum class LogoShape(val id: String, val label: String) {
    SHIELD("shield", "Shield"),
    SQUIRCLE("squircle", "Squircle"),
    CIRCLE("circle", "Circle"),
    HEXAGON("hexagon", "Hexagon"),
    SQUARE("square", "Square"),
    ;

    companion object {
        fun fromId(id: String?): LogoShape =
            if (id == null) SHIELD
            else entries.firstOrNull { it.id.equals(id, ignoreCase = true) || it.name.equals(id, ignoreCase = true) } ?: SHIELD
    }
}

data class CustomLogoSpec(
    val path: String,
    val label: String = APP_BRAND_NAME,
    val cornerShape: LogoShape = LogoShape.SHIELD,
    val paddingFraction: Float = BrandingConfig.DEFAULT_PADDING,
    val tintHex: String? = null,
) {
    fun validated(): CustomLogoSpec? {
        val cleanPath = path.trim()
        if (!BrandingConfig.isSafeLogoPath(cleanPath)) return null
        return CustomLogoSpec(
            path = cleanPath,
            label = BrandingConfig.sanitizeLabel(label, APP_BRAND_NAME),
            cornerShape = cornerShape,
            paddingFraction = BrandingConfig.clampPadding(paddingFraction),
            tintHex = BrandingConfig.normalizeHex(tintHex),
        )
    }
}

data class BrandingConfig(
    val activePreset: AppIconPreset = AppIconPreset.ELITE_BADGE,
    val customLogo: CustomLogoSpec? = null,
    val displayLabel: String = APP_BRAND_NAME,
    val version: Int = SCHEMA_VERSION,
) {
    fun validated(): BrandingConfig = BrandingConfig(
        activePreset = activePreset,
        customLogo = customLogo?.validated(),
        displayLabel = sanitizeLabel(displayLabel, APP_BRAND_NAME),
        version = version.coerceAtLeast(SCHEMA_VERSION),
    )

    fun toJson(): String = encode(this)

    companion object {
        const val SCHEMA_VERSION = 1
        const val MAX_LABEL_LENGTH = 32
        const val MAX_PATH_LENGTH = 260
        const val MIN_PADDING = 0f
        const val MAX_PADDING = 0.25f
        const val DEFAULT_PADDING = 0.08f
        private val HEX_6 = Regex("^[0-9A-Fa-f]{6}$")
        private val HEX_8 = Regex("^[0-9A-Fa-f]{8}$")

        fun clampPadding(value: Float): Float =
            if (value.isNaN() || value.isInfinite()) DEFAULT_PADDING
            else value.coerceIn(MIN_PADDING, MAX_PADDING)

        fun sanitizeLabel(raw: String, fallback: String = APP_BRAND_NAME): String {
            val cleaned = buildString(raw.length) {
                for (ch in raw) {
                    if (ch >= ' ' && ch != '\u007F') append(ch)
                }
            }.trim()
            if (cleaned.isEmpty()) return fallback
            if (cleaned.length <= MAX_LABEL_LENGTH) return cleaned
            var cut = MAX_LABEL_LENGTH
            if (cut > 0 && cleaned[cut - 1].isHighSurrogate()) cut -= 1
            return cleaned.substring(0, cut).trimEnd().ifEmpty { fallback }
        }

        fun isValidHex(hex: String?): Boolean = normalizeHex(hex) != null

        fun normalizeHex(hex: String?): String? {
            if (hex == null) return null
            val trimmed = hex.trim()
            if (trimmed.isEmpty()) return null
            val raw = if (trimmed.startsWith('#')) trimmed.substring(1) else trimmed
            return when {
                HEX_6.matches(raw) -> "#${raw.uppercase()}"
                HEX_8.matches(raw) -> "#${raw.uppercase()}"
                else -> null
            }
        }

        fun isSafeLogoPath(path: String): Boolean {
            if (path.isBlank() || path.length > MAX_PATH_LENGTH) return false
            for (ch in path) {
                if (ch < ' ' || ch == '\u007F') return false
            }
            if (path.contains("://") || path.startsWith("//")) return false
            if (path.contains("..")) return false
            if (path.contains('\\')) return false
            val segments = path.split('/')
            if (segments.any { it == ".." || it == "." }) return false
            if (segments.lastOrNull().isNullOrBlank()) return false
            return true
        }

        fun encode(config: BrandingConfig): String {
            val safe = config.validated()
            return buildString(192) {
                append('{')
                append("\"version\":").append(safe.version)
                append(",\"activePreset\":").append(quote(safe.activePreset.id))
                append(",\"displayLabel\":").append(quote(safe.displayLabel))
                append(",\"customLogo\":")
                val logo = safe.customLogo
                if (logo == null) {
                    append("null")
                } else {
                    append('{')
                    append("\"path\":").append(quote(logo.path))
                    append(",\"label\":").append(quote(logo.label))
                    append(",\"cornerShape\":").append(quote(logo.cornerShape.id))
                    append(",\"paddingFraction\":").append(formatPadding(logo.paddingFraction))
                    append(",\"tintHex\":")
                    if (logo.tintHex == null) append("null") else append(quote(logo.tintHex))
                    append('}')
                }
                append('}')
            }
        }

        fun decode(raw: String?): BrandingConfig {
            if (raw.isNullOrBlank()) return BrandingConfig()
            val parsed = BrandingJsonParser(raw).parseObjectOrNull() ?: return BrandingConfig()
            val version = (parsed["version"] as? Number)?.toInt() ?: SCHEMA_VERSION
            val preset = AppIconPreset.fromId(parsed["activePreset"] as? String)
            val displayLabel = sanitizeLabel((parsed["displayLabel"] as? String).orEmpty(), APP_BRAND_NAME)
            val logoMap = parsed["customLogo"] as? Map<*, *>
            val customLogo = logoMap?.let { map ->
                val path = map["path"] as? String ?: return@let null
                val label = sanitizeLabel((map["label"] as? String).orEmpty(), displayLabel)
                val shape = LogoShape.fromId(map["cornerShape"] as? String)
                val padding = (map["paddingFraction"] as? Number)?.toFloat() ?: DEFAULT_PADDING
                val tint = normalizeHex(map["tintHex"] as? String)
                CustomLogoSpec(
                    path = path,
                    label = label,
                    cornerShape = shape,
                    paddingFraction = clampPadding(padding),
                    tintHex = tint,
                ).validated()
            }
            return BrandingConfig(
                activePreset = preset,
                customLogo = customLogo,
                displayLabel = displayLabel,
                version = version.coerceAtLeast(SCHEMA_VERSION),
            )
        }

        private fun formatPadding(value: Float): String {
            val clamped = clampPadding(value)
            val scaled = kotlin.math.round(clamped * 10000f).toInt()
            val whole = scaled / 10000
            val frac = (scaled % 10000).toString().padStart(4, '0').trimEnd('0').ifEmpty { "0" }
            return "$whole.$frac"
        }

        private fun quote(value: String): String = buildString(value.length + 2) {
            append('"')
            for (ch in value) {
                when (ch) {
                    '"' -> append("\\\"")
                    '\\' -> append("\\\\")
                    '\b' -> append("\\b")
                    '\u000C' -> append("\\f")
                    '\n' -> append("\\n")
                    '\r' -> append("\\r")
                    '\t' -> append("\\t")
                    else -> if (ch < ' ') {
                        append("\\u")
                        append(ch.code.toString(16).padStart(4, '0'))
                    } else {
                        append(ch)
                    }
                }
            }
            append('"')
        }
    }
}

data class AppIconAliasPlan(
    val activePreset: AppIconPreset,
    val enableComponent: String,
    val disableComponents: List<String>,
) {
    val allComponents: List<String> get() = listOf(enableComponent) + disableComponents

    companion object {
        const val DEFAULT_PACKAGE = "app.absentmotion"

        fun componentName(packageName: String, preset: AppIconPreset): String {
            val cleanPackage = packageName.trim().trimEnd('.').ifEmpty { DEFAULT_PACKAGE }
            val resolved = if (preset.isBuiltIn) preset else AppIconPreset.ELITE_BADGE
            return cleanPackage + resolved.aliasSuffix
        }

        fun forPreset(packageName: String, preset: AppIconPreset): AppIconAliasPlan {
            val effective = if (preset.isBuiltIn) preset else AppIconPreset.ELITE_BADGE
            val enable = componentName(packageName, effective)
            val disable = AppIconPreset.builtIn
                .filter { it != effective }
                .map { componentName(packageName, it) }
            return AppIconAliasPlan(
                activePreset = effective,
                enableComponent = enable,
                disableComponents = disable,
            )
        }
    }
}

private class BrandingJsonParser(private val text: String) {
    private var index = 0

    fun parseObjectOrNull(): Map<String, Any?>? {
        skipWhitespace()
        val obj = readObject() ?: return null
        skipWhitespace()
        return if (index == text.length) obj else null
    }

    private fun readValue(): Any? {
        skipWhitespace()
        if (index >= text.length) return null
        return when (text[index]) {
            '{' -> readObject()
            '[' -> readArray()
            '"' -> readString()
            't' -> if (consumeLiteral("true")) true else null
            'f' -> if (consumeLiteral("false")) false else null
            'n' -> {
                if (consumeLiteral("null")) NULL_SENTINEL else null
            }
            '-', in '0'..'9' -> readNumber()
            else -> null
        }
    }

    private fun readObject(): Map<String, Any?>? {
        if (!consumeChar('{')) return null
        val result = linkedMapOf<String, Any?>()
        skipWhitespace()
        if (peekChar() == '}') {
            index++
            return result
        }
        while (index < text.length) {
            skipWhitespace()
            val key = readString() ?: return null
            skipWhitespace()
            if (!consumeChar(':')) return null
            val raw = readValue() ?: return null
            result[key] = if (raw === NULL_SENTINEL) null else raw
            skipWhitespace()
            when {
                consumeChar(',') -> Unit
                consumeChar('}') -> return result
                else -> return null
            }
        }
        return null
    }

    private fun readArray(): List<Any?>? {
        if (!consumeChar('[')) return null
        val result = mutableListOf<Any?>()
        skipWhitespace()
        if (peekChar() == ']') {
            index++
            return result
        }
        while (index < text.length) {
            val raw = readValue() ?: return null
            result.add(if (raw === NULL_SENTINEL) null else raw)
            skipWhitespace()
            when {
                consumeChar(',') -> Unit
                consumeChar(']') -> return result
                else -> return null
            }
        }
        return null
    }

    private fun readString(): String? {
        if (!consumeChar('"')) return null
        val out = StringBuilder()
        while (index < text.length) {
            val ch = text[index++]
            when (ch) {
                '"' -> return out.toString()
                '\\' -> {
                    if (index >= text.length) return null
                    val esc = text[index++]
                    when (esc) {
                        '"' -> out.append('"')
                        '\\' -> out.append('\\')
                        '/' -> out.append('/')
                        'b' -> out.append('\b')
                        'f' -> out.append('\u000C')
                        'n' -> out.append('\n')
                        'r' -> out.append('\r')
                        't' -> out.append('\t')
                        'u' -> {
                            if (index + 4 > text.length) return null
                            val hex = text.substring(index, index + 4)
                            val code = hex.toIntOrNull(16) ?: return null
                            out.append(code.toChar())
                            index += 4
                        }
                        else -> return null
                    }
                }
                else -> {
                    if (ch < ' ') return null
                    out.append(ch)
                }
            }
        }
        return null
    }

    private fun readNumber(): Number? {
        val start = index
        if (peekChar() == '-') index++
        if (index >= text.length) return null
        if (text[index] == '0') {
            index++
        } else if (text[index] in '1'..'9') {
            while (index < text.length && text[index] in '0'..'9') index++
        } else {
            return null
        }
        var isFloat = false
        if (peekChar() == '.') {
            isFloat = true
            index++
            val fracStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == fracStart) return null
        }
        val expChar = peekChar()
        if (expChar == 'e' || expChar == 'E') {
            isFloat = true
            index++
            val sign = peekChar()
            if (sign == '+' || sign == '-') index++
            val expStart = index
            while (index < text.length && text[index] in '0'..'9') index++
            if (index == expStart) return null
        }
        val token = text.substring(start, index)
        return if (isFloat) token.toDoubleOrNull() else token.toLongOrNull() ?: token.toDoubleOrNull()
    }

    private fun skipWhitespace() {
        while (index < text.length) {
            when (text[index]) {
                ' ', '\t', '\r', '\n' -> index++
                else -> return
            }
        }
    }

    private fun peekChar(): Char? = if (index < text.length) text[index] else null

    private fun consumeChar(expected: Char): Boolean {
        if (index < text.length && text[index] == expected) {
            index++
            return true
        }
        return false
    }

    private fun consumeLiteral(expected: String): Boolean {
        if (text.startsWith(expected, index)) {
            index += expected.length
            return true
        }
        return false
    }

    private companion object {
        val NULL_SENTINEL = Any()
    }
}
