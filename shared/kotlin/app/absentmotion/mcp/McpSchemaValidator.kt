package app.absentmotion.mcp

import org.json.JSONArray
import org.json.JSONObject

data class McpFieldError(
    val path: String,
    val message: String,
    val code: String = "SCHEMA_VIOLATION",
) {
    fun toJson(): JSONObject = JSONObject()
        .put("path", path)
        .put("message", message)
        .put("code", code)
}

data class McpValidationResult(
    val valid: Boolean,
    val errors: List<McpFieldError> = emptyList(),
) {
    fun toJson(): JSONObject {
        val array = JSONArray()
        for (err in errors) {
            array.put(err.toJson())
        }
        return JSONObject()
            .put("valid", valid)
            .put("errors", array)
    }

    fun summaryMessage(): String =
        if (valid || errors.isEmpty()) {
            ""
        } else {
            errors.joinToString("; ") { err ->
                if (err.path.isEmpty() || err.path == "$") err.message else "${err.path}: ${err.message}"
            }
        }
}

object McpSchemaValidator {
    fun validate(schema: JSONObject, value: Any?): McpValidationResult {
        val errors = mutableListOf<McpFieldError>()
        validateNode(schema, value, "$", errors)
        return McpValidationResult(valid = errors.isEmpty(), errors = errors)
    }

    fun validateArgs(schema: JSONObject, args: JSONObject): McpValidationResult = validate(schema, args)

    private fun validateNode(
        schema: JSONObject,
        value: Any?,
        path: String,
        errors: MutableList<McpFieldError>,
    ) {
        val normalized = if (value === JSONObject.NULL) null else value

        if (schema.has("type")) {
            val typeSpec = schema.opt("type")
            if (!matchesTypeSpec(typeSpec, normalized)) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Expected type ${describeTypeSpec(typeSpec)}, got ${describeValueType(normalized)}",
                        code = "TYPE_MISMATCH",
                    ),
                )
                return
            }
        }

        if (schema.has("enum")) {
            val enumArr = schema.optJSONArray("enum")
            if (enumArr != null && !matchesEnum(enumArr, normalized)) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Value must be one of ${enumArr.toString()}",
                        code = "ENUM_MISMATCH",
                    ),
                )
            }
        }

        when (normalized) {
            is String -> validateString(schema, normalized, path, errors)
            is Number -> validateNumber(schema, normalized, path, errors)
            is JSONObject -> validateObject(schema, normalized, path, errors)
            is JSONArray -> validateArray(schema, normalized, path, errors)
        }
    }

    private fun validateString(
        schema: JSONObject,
        value: String,
        path: String,
        errors: MutableList<McpFieldError>,
    ) {
        if (schema.has("minLength")) {
            val minLen = schema.optInt("minLength", 0)
            if (value.length < minLen) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "String length ${value.length} is less than minLength $minLen",
                        code = "MIN_LENGTH",
                    ),
                )
            }
        }
        if (schema.has("maxLength")) {
            val maxLen = schema.optInt("maxLength", Int.MAX_VALUE)
            if (value.length > maxLen) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "String length ${value.length} exceeds maxLength $maxLen",
                        code = "MAX_LENGTH",
                    ),
                )
            }
        }
        if (schema.has("pattern")) {
            val pattern = schema.optString("pattern", "")
            if (pattern.isNotEmpty()) {
                val regex = runCatching { Regex(pattern) }.getOrNull()
                if (regex != null && !regex.containsMatchIn(value)) {
                    errors.add(
                        McpFieldError(
                            path = path,
                            message = "String does not match required pattern '$pattern'",
                            code = "PATTERN_MISMATCH",
                        ),
                    )
                }
            }
        }
    }

    private fun validateNumber(
        schema: JSONObject,
        value: Number,
        path: String,
        errors: MutableList<McpFieldError>,
    ) {
        val numeric = value.toDouble()
        if (numeric.isNaN() || numeric.isInfinite()) {
            errors.add(
                McpFieldError(
                    path = path,
                    message = "Number must be finite",
                    code = "INVALID_NUMBER",
                ),
            )
            return
        }
        if (schema.has("minimum")) {
            val min = schema.optDouble("minimum", Double.NEGATIVE_INFINITY)
            if (numeric < min) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Value $value is less than minimum $min",
                        code = "MINIMUM",
                    ),
                )
            }
        }
        if (schema.has("maximum")) {
            val max = schema.optDouble("maximum", Double.POSITIVE_INFINITY)
            if (numeric > max) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Value $value exceeds maximum $max",
                        code = "MAXIMUM",
                    ),
                )
            }
        }
    }

    private fun validateObject(
        schema: JSONObject,
        obj: JSONObject,
        path: String,
        errors: MutableList<McpFieldError>,
    ) {
        val required = schema.optJSONArray("required")
        if (required != null) {
            for (i in 0 until required.length()) {
                val field = required.optString(i, "")
                if (field.isNotEmpty() && (!obj.has(field) || obj.isNull(field))) {
                    val childPath = joinPath(path, field)
                    errors.add(
                        McpFieldError(
                            path = childPath,
                            message = "Required field '$field' is missing",
                            code = "REQUIRED",
                        ),
                    )
                }
            }
        }

        val properties = schema.optJSONObject("properties")
        if (properties != null) {
            val keys = properties.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                if (obj.has(key)) {
                    val propSchema = properties.optJSONObject(key)
                    if (propSchema != null) {
                        validateNode(propSchema, obj.opt(key), joinPath(path, key), errors)
                    }
                }
            }
        }

        if (schema.has("additionalProperties")) {
            val additionalSpec = schema.opt("additionalProperties")
            val keys = obj.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val known = properties != null && properties.has(key)
                if (!known) {
                    if (additionalSpec is Boolean && !additionalSpec) {
                        errors.add(
                            McpFieldError(
                                path = joinPath(path, key),
                                message = "Unexpected property '$key'",
                                code = "ADDITIONAL_PROPERTY",
                            ),
                        )
                    } else if (additionalSpec is JSONObject) {
                        validateNode(additionalSpec, obj.opt(key), joinPath(path, key), errors)
                    }
                }
            }
        }
    }

    private fun validateArray(
        schema: JSONObject,
        array: JSONArray,
        path: String,
        errors: MutableList<McpFieldError>,
    ) {
        if (schema.has("minItems")) {
            val minItems = schema.optInt("minItems", 0)
            if (array.length() < minItems) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Array length ${array.length()} is less than minItems $minItems",
                        code = "MIN_ITEMS",
                    ),
                )
            }
        }
        if (schema.has("maxItems")) {
            val maxItems = schema.optInt("maxItems", Int.MAX_VALUE)
            if (array.length() > maxItems) {
                errors.add(
                    McpFieldError(
                        path = path,
                        message = "Array length ${array.length()} exceeds maxItems $maxItems",
                        code = "MAX_ITEMS",
                    ),
                )
            }
        }
        val itemsSchema = schema.optJSONObject("items")
        if (itemsSchema != null) {
            for (i in 0 until array.length()) {
                validateNode(itemsSchema, array.opt(i), "$path[$i]", errors)
            }
        }
    }

    private fun matchesTypeSpec(typeSpec: Any?, value: Any?): Boolean = when (typeSpec) {
        is String -> matchesSingleType(typeSpec, value)
        is JSONArray -> {
            var matched = false
            for (i in 0 until typeSpec.length()) {
                val candidate = typeSpec.optString(i, "")
                if (candidate.isNotEmpty() && matchesSingleType(candidate, value)) {
                    matched = true
                    break
                }
            }
            matched
        }
        else -> true
    }

    private fun matchesSingleType(expected: String, value: Any?): Boolean = when (expected) {
        "null" -> value == null
        "boolean" -> value is Boolean
        "string" -> value is String
        "object" -> value is JSONObject
        "array" -> value is JSONArray
        "number" -> value is Number
        "integer" -> when (value) {
            is Byte, is Short, is Int, is Long, is java.math.BigInteger -> true
            is Double -> value.isFinite() && value % 1.0 == 0.0
            is Float -> value.isFinite() && value % 1.0f == 0.0f
            is java.math.BigDecimal -> value.stripTrailingZeros().scale() <= 0
            else -> false
        }
        else -> true
    }

    private fun matchesEnum(enumArr: JSONArray, value: Any?): Boolean {
        for (i in 0 until enumArr.length()) {
            val raw = enumArr.opt(i)
            val candidate = if (raw === JSONObject.NULL) null else raw
            if (jsonValuesEqual(candidate, value)) return true
        }
        return false
    }

    private fun jsonValuesEqual(a: Any?, b: Any?): Boolean {
        if (a == null && b == null) return true
        if (a == null || b == null) return false
        if (a is Number && b is Number) {
            return a.toDouble() == b.toDouble()
        }
        if (a is JSONObject && b is JSONObject) {
            return a.toString() == b.toString()
        }
        if (a is JSONArray && b is JSONArray) {
            return a.toString() == b.toString()
        }
        return a == b
    }

    private fun describeTypeSpec(typeSpec: Any?): String = when (typeSpec) {
        is String -> typeSpec
        is JSONArray -> (0 until typeSpec.length()).joinToString("|") { typeSpec.optString(it, "") }
        else -> "any"
    }

    private fun describeValueType(value: Any?): String = when (value) {
        null -> "null"
        is Boolean -> "boolean"
        is String -> "string"
        is JSONObject -> "object"
        is JSONArray -> "array"
        is Byte, is Short, is Int, is Long, is java.math.BigInteger -> "integer"
        is Number -> "number"
        else -> value::class.java.simpleName
    }

    private fun joinPath(parent: String, field: String): String =
        if (parent == "$" || parent.isEmpty()) "$.$field" else "$parent.$field"
}
