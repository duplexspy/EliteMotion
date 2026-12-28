package app.absentmotion.editor

import app.absentmotion.model.Easing
import app.absentmotion.model.HoldEasing
import app.absentmotion.model.Keyframe
import app.absentmotion.model.XmlNode
import app.absentmotion.model.expression
import app.absentmotion.model.finiteDouble
import app.absentmotion.model.keyframes
import app.absentmotion.model.valueAt
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToLong
import kotlin.math.sin
import kotlin.math.sqrt
import kotlin.math.tan

data class ExprError(val message: String, val position: Int = -1)

data class ExpressionParseResult(val ast: ExprNode?, val error: ExprError?) {
    val isOk: Boolean get() = ast != null && error == null
}

data class ExprEvalResult(val value: Double, val error: ExprError? = null) {
    val isOk: Boolean get() = error == null
}

data class ExpressionContext(
    val time: Double,
    val value: Double,
    val index: Int = 0,
    val duration: Double = 1.0,
    val keyframes: List<Keyframe> = emptyList(),
    val vectorValue: List<Double> = listOf(value),
    val valueAtTimeProvider: ((Double) -> Double)? = null,
    val maxSteps: Int = ExpressionEngine.DEFAULT_MAX_STEPS,
    val maxDepth: Int = ExpressionEngine.DEFAULT_MAX_DEPTH,
    val seed: Int = 0,
)

sealed interface ExprNode {
    data class Num(val value: Double, val pos: Int) : ExprNode
    data class Str(val value: String, val pos: Int) : ExprNode
    data class Ident(val name: String, val pos: Int) : ExprNode
    data class Unary(val op: String, val operand: ExprNode, val pos: Int) : ExprNode
    data class Binary(val op: String, val left: ExprNode, val right: ExprNode, val pos: Int) : ExprNode
    data class Ternary(val condition: ExprNode, val whenTrue: ExprNode, val whenFalse: ExprNode, val pos: Int) : ExprNode
    data class Call(val name: String, val args: List<ExprNode>, val pos: Int) : ExprNode
}

private enum class TokenKind {
    Number,
    String,
    Ident,
    Plus,
    Minus,
    Star,
    Slash,
    Percent,
    Caret,
    LParen,
    RParen,
    Comma,
    Question,
    Colon,
    Bang,
    EqEq,
    BangEq,
    Lt,
    LtEq,
    Gt,
    GtEq,
    AndAnd,
    OrOr,
    End,
}

private data class Token(val kind: TokenKind, val text: String, val pos: Int)

private class ExprException(val error: ExprError) : RuntimeException(error.message)

private class Lexer(private val input: String) {
    private var pos = 0

    fun tokenize(): List<Token> {
        val out = ArrayList<Token>()
        while (pos < input.length) {
            val c = input[pos]
            if (c.isWhitespace()) {
                pos++
                continue
            }
            if (c.isDigit() || (c == '.' && pos + 1 < input.length && input[pos + 1].isDigit())) {
                out += readNumber()
                continue
            }
            if (c == '"' || c == '\'') {
                out += readString(c)
                continue
            }
            if (c.isLetter() || c == '_') {
                out += readIdent()
                continue
            }
            val start = pos
            val two = if (pos + 1 < input.length) input.substring(pos, pos + 2) else ""
            when (two) {
                "==" -> { out += Token(TokenKind.EqEq, two, start); pos += 2; continue }
                "!=" -> { out += Token(TokenKind.BangEq, two, start); pos += 2; continue }
                "<=" -> { out += Token(TokenKind.LtEq, two, start); pos += 2; continue }
                ">=" -> { out += Token(TokenKind.GtEq, two, start); pos += 2; continue }
                "&&" -> { out += Token(TokenKind.AndAnd, two, start); pos += 2; continue }
                "||" -> { out += Token(TokenKind.OrOr, two, start); pos += 2; continue }
            }
            val kind = when (c) {
                '+' -> TokenKind.Plus
                '-' -> TokenKind.Minus
                '*' -> TokenKind.Star
                '/' -> TokenKind.Slash
                '%' -> TokenKind.Percent
                '^' -> TokenKind.Caret
                '(' -> TokenKind.LParen
                ')' -> TokenKind.RParen
                ',' -> TokenKind.Comma
                '?' -> TokenKind.Question
                ':' -> TokenKind.Colon
                '!' -> TokenKind.Bang
                '<' -> TokenKind.Lt
                '>' -> TokenKind.Gt
                else -> throw ExprException(ExprError("Unexpected character '$c'", start))
            }
            out += Token(kind, c.toString(), start)
            pos++
        }
        out += Token(TokenKind.End, "", input.length)
        return out
    }

    private fun readNumber(): Token {
        val start = pos
        var hasDot = false
        while (pos < input.length) {
            val c = input[pos]
            if (c.isDigit()) {
                pos++
            } else if (c == '.' && !hasDot) {
                hasDot = true
                pos++
            } else {
                break
            }
        }
        if (pos < input.length && (input[pos] == 'e' || input[pos] == 'E')) {
            val expPos = pos
            pos++
            if (pos < input.length && (input[pos] == '+' || input[pos] == '-')) pos++
            val digitsStart = pos
            while (pos < input.length && input[pos].isDigit()) pos++
            if (pos == digitsStart) {
                throw ExprException(ExprError("Invalid exponent in number", expPos))
            }
        }
        val text = input.substring(start, pos)
        if (text.finiteDouble() == null) {
            throw ExprException(ExprError("Invalid number '$text'", start))
        }
        return Token(TokenKind.Number, text, start)
    }

    private fun readString(quote: Char): Token {
        val start = pos
        pos++
        val sb = StringBuilder()
        while (pos < input.length) {
            val c = input[pos]
            if (c == '\\' && pos + 1 < input.length) {
                val next = input[pos + 1]
                when (next) {
                    '\\' -> sb.append('\\')
                    '"' -> sb.append('"')
                    '\'' -> sb.append('\'')
                    'n' -> sb.append('\n')
                    't' -> sb.append('\t')
                    else -> sb.append(next)
                }
                pos += 2
                continue
            }
            if (c == quote) {
                pos++
                return Token(TokenKind.String, sb.toString(), start)
            }
            sb.append(c)
            pos++
        }
        throw ExprException(ExprError("Unterminated string literal", start))
    }

    private fun readIdent(): Token {
        val start = pos
        while (pos < input.length && (input[pos].isLetterOrDigit() || input[pos] == '_')) {
            pos++
        }
        return Token(TokenKind.Ident, input.substring(start, pos), start)
    }
}

private val KnownFunctions = setOf(
    "clamp",
    "lerp",
    "linear",
    "ease",
    "sin",
    "cos",
    "tan",
    "abs",
    "sqrt",
    "pow",
    "min",
    "max",
    "floor",
    "ceil",
    "round",
    "random",
    "noise",
    "wiggle",
    "loopOut",
    "valueAtTime",
)

private val KnownIdentifiers = setOf(
    "time",
    "value",
    "index",
    "duration",
    "pi",
    "PI",
    "e",
    "E",
    "true",
    "false",
)

private class Parser(private val tokens: List<Token>, private val maxDepth: Int) {
    private var idx = 0
    private var depth = 0

    private fun peek(): Token = tokens[idx]
    private fun advance(): Token = tokens[idx++]

    private inline fun <T> nested(pos: Int, block: () -> T): T {
        depth++
        if (depth > maxDepth) {
            throw ExprException(ExprError("Expression nesting limit exceeded", pos))
        }
        return try {
            block()
        } finally {
            depth--
        }
    }

    fun parse(): ExprNode {
        if (peek().kind == TokenKind.End) {
            throw ExprException(ExprError("Expression is empty", 0))
        }
        val expr = parseTernary()
        if (peek().kind != TokenKind.End) {
            val tok = peek()
            throw ExprException(ExprError("Unexpected token '${tok.text}'", tok.pos))
        }
        return expr
    }

    private fun parseTernary(): ExprNode {
        val cond = parseOr()
        if (peek().kind != TokenKind.Question) return cond
        val q = advance()
        return nested(q.pos) {
            val whenTrue = parseTernary()
            if (peek().kind != TokenKind.Colon) {
                throw ExprException(ExprError("Expected ':' in conditional expression", peek().pos))
            }
            advance()
            val whenFalse = parseTernary()
            ExprNode.Ternary(cond, whenTrue, whenFalse, q.pos)
        }
    }

    private fun parseOr(): ExprNode {
        var left = parseAnd()
        while (peek().kind == TokenKind.OrOr) {
            val op = advance()
            val right = parseAnd()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parseAnd(): ExprNode {
        var left = parseEquality()
        while (peek().kind == TokenKind.AndAnd) {
            val op = advance()
            val right = parseEquality()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parseEquality(): ExprNode {
        var left = parseComparison()
        while (peek().kind == TokenKind.EqEq || peek().kind == TokenKind.BangEq) {
            val op = advance()
            val right = parseComparison()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parseComparison(): ExprNode {
        var left = parseAdditive()
        while (peek().kind == TokenKind.Lt || peek().kind == TokenKind.LtEq ||
            peek().kind == TokenKind.Gt || peek().kind == TokenKind.GtEq
        ) {
            val op = advance()
            val right = parseAdditive()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parseAdditive(): ExprNode {
        var left = parseMultiplicative()
        while (peek().kind == TokenKind.Plus || peek().kind == TokenKind.Minus) {
            val op = advance()
            val right = parseMultiplicative()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parseMultiplicative(): ExprNode {
        var left = parsePower()
        while (peek().kind == TokenKind.Star || peek().kind == TokenKind.Slash || peek().kind == TokenKind.Percent) {
            val op = advance()
            val right = parsePower()
            left = ExprNode.Binary(op.text, left, right, op.pos)
        }
        return left
    }

    private fun parsePower(): ExprNode {
        val left = parseUnary()
        if (peek().kind != TokenKind.Caret) return left
        val op = advance()
        return nested(op.pos) {
            ExprNode.Binary(op.text, left, parsePower(), op.pos)
        }
    }

    private fun parseUnary(): ExprNode {
        val tok = peek()
        if (tok.kind == TokenKind.Minus || tok.kind == TokenKind.Plus || tok.kind == TokenKind.Bang) {
            advance()
            return nested(tok.pos) {
                ExprNode.Unary(tok.text, parseUnary(), tok.pos)
            }
        }
        return parsePrimary()
    }

    private fun parsePrimary(): ExprNode {
        val tok = peek()
        return when (tok.kind) {
            TokenKind.Number -> {
                advance()
                val v = tok.text.finiteDouble() ?: throw ExprException(ExprError("Invalid number '${tok.text}'", tok.pos))
                ExprNode.Num(v, tok.pos)
            }
            TokenKind.String -> {
                advance()
                ExprNode.Str(tok.text, tok.pos)
            }
            TokenKind.Ident -> {
                advance()
                if (peek().kind == TokenKind.LParen) {
                    if (tok.text !in KnownFunctions) {
                        throw ExprException(ExprError("Unknown function '${tok.text}'", tok.pos))
                    }
                    parseCall(tok)
                } else {
                    if (tok.text !in KnownIdentifiers) {
                        throw ExprException(ExprError("Unknown identifier '${tok.text}'", tok.pos))
                    }
                    ExprNode.Ident(tok.text, tok.pos)
                }
            }
            TokenKind.LParen -> {
                advance()
                nested(tok.pos) {
                    val inner = parseTernary()
                    if (peek().kind != TokenKind.RParen) {
                        throw ExprException(ExprError("Expected ')'", peek().pos))
                    }
                    advance()
                    inner
                }
            }
            else -> throw ExprException(ExprError("Expected expression, found '${tok.text.ifEmpty { "end" }}'", tok.pos))
        }
    }

    private fun parseCall(nameTok: Token): ExprNode.Call {
        val lparen = advance()
        return nested(lparen.pos) {
            val args = ArrayList<ExprNode>()
            if (peek().kind != TokenKind.RParen) {
                while (true) {
                    args += parseTernary()
                    if (peek().kind == TokenKind.Comma) {
                        advance()
                    } else {
                        break
                    }
                }
            }
            if (peek().kind != TokenKind.RParen) {
                throw ExprException(ExprError("Expected ')' after arguments to '${nameTok.text}'", peek().pos))
            }
            advance()
            validateArity(nameTok.text, args, nameTok.pos)
            ExprNode.Call(nameTok.text, args, nameTok.pos)
        }
    }

    private fun validateArity(name: String, args: List<ExprNode>, pos: Int) {
        val n = args.size
        val ok = when (name) {
            "sin", "cos", "tan", "abs", "sqrt", "floor", "ceil", "round", "valueAtTime" -> n == 1
            "pow" -> n == 2
            "clamp", "lerp" -> n == 3
            "linear", "ease" -> n == 3 || n == 5
            "min", "max" -> n >= 1
            "random" -> n in 0..2
            "noise" -> n in 1..3
            "wiggle" -> n == 2 || n == 3
            "loopOut" -> n == 0 || n == 1
            else -> false
        }
        if (!ok) {
            throw ExprException(ExprError("Invalid argument count ($n) for '$name'", pos))
        }
        if (name == "loopOut" && n == 1 && args[0] !is ExprNode.Str) {
            throw ExprException(ExprError("loopOut mode must be a string literal", args[0].pos()))
        }
        if (name == "loopOut" && n == 1) {
            val mode = (args[0] as ExprNode.Str).value.lowercase()
            if (mode !in setOf("cycle", "pingpong", "offset", "continue")) {
                throw ExprException(ExprError("Unknown loopOut mode '$mode'", args[0].pos()))
            }
        }
    }
}

private fun ExprNode.pos(): Int = when (this) {
    is ExprNode.Num -> pos
    is ExprNode.Str -> pos
    is ExprNode.Ident -> pos
    is ExprNode.Unary -> pos
    is ExprNode.Binary -> pos
    is ExprNode.Ternary -> pos
    is ExprNode.Call -> pos
}

private class Evaluator(private val context: ExpressionContext) {
    private var steps = 0
    private var depth = 0
    private var randomCalls = 0
    private var valueAtTimeDepth = 0

    fun eval(node: ExprNode): Double {
        val raw = evalNode(node)
        return sanitize(raw)
    }

    private fun tick(pos: Int) {
        steps++
        if (steps > context.maxSteps) {
            throw ExprException(ExprError("Expression step limit exceeded", pos))
        }
    }

    private inline fun <T> enter(pos: Int, block: () -> T): T {
        depth++
        if (depth > context.maxDepth) {
            throw ExprException(ExprError("Expression recursion limit exceeded", pos))
        }
        return try {
            block()
        } finally {
            depth--
        }
    }

    private fun evalNode(node: ExprNode): Double {
        tick(node.pos())
        return enter(node.pos()) {
            when (node) {
                is ExprNode.Num -> node.value
                is ExprNode.Str -> throw ExprException(ExprError("Unexpected string literal '${node.value}'", node.pos))
                is ExprNode.Ident -> when (node.name) {
                    "time" -> context.time
                    "value" -> context.value
                    "index" -> context.index.toDouble()
                    "duration" -> context.duration
                    "pi", "PI" -> PI
                    "e", "E" -> kotlin.math.E
                    "true" -> 1.0
                    "false" -> 0.0
                    else -> throw ExprException(ExprError("Unknown identifier '${node.name}'", node.pos))
                }
                is ExprNode.Unary -> {
                    val v = evalNode(node.operand)
                    when (node.op) {
                        "-" -> -v
                        "+" -> v
                        "!" -> if (v == 0.0) 1.0 else 0.0
                        else -> throw ExprException(ExprError("Unknown operator '${node.op}'", node.pos))
                    }
                }
                is ExprNode.Binary -> evalBinary(node)
                is ExprNode.Ternary -> {
                    val cond = evalNode(node.condition)
                    if (cond != 0.0) evalNode(node.whenTrue) else evalNode(node.whenFalse)
                }
                is ExprNode.Call -> evalCall(node)
            }
        }
    }

    private fun evalBinary(node: ExprNode.Binary): Double {
        if (node.op == "&&") {
            val l = evalNode(node.left)
            return if (l == 0.0) 0.0 else if (evalNode(node.right) != 0.0) 1.0 else 0.0
        }
        if (node.op == "||") {
            val l = evalNode(node.left)
            return if (l != 0.0) 1.0 else if (evalNode(node.right) != 0.0) 1.0 else 0.0
        }
        val l = evalNode(node.left)
        val r = evalNode(node.right)
        return sanitize(
            when (node.op) {
                "+" -> l + r
                "-" -> l - r
                "*" -> l * r
                "/" -> if (abs(r) < 1e-12) 0.0 else l / r
                "%" -> if (abs(r) < 1e-12) 0.0 else l % r
                "^" -> l.pow(r)
                "==" -> if (abs(l - r) <= 1e-9) 1.0 else 0.0
                "!=" -> if (abs(l - r) > 1e-9) 1.0 else 0.0
                "<" -> if (l < r) 1.0 else 0.0
                "<=" -> if (l <= r) 1.0 else 0.0
                ">" -> if (l > r) 1.0 else 0.0
                ">=" -> if (l >= r) 1.0 else 0.0
                else -> throw ExprException(ExprError("Unknown operator '${node.op}'", node.pos))
            },
        )
    }

    private fun evalCall(node: ExprNode.Call): Double {
        val args = node.args
        return sanitize(
            when (node.name) {
                "clamp" -> {
                    val x = evalNode(args[0])
                    val a = evalNode(args[1])
                    val b = evalNode(args[2])
                    val lo = min(a, b)
                    val hi = max(a, b)
                    x.coerceIn(lo, hi)
                }
                "lerp" -> {
                    val a = evalNode(args[0])
                    val b = evalNode(args[1])
                    val t = evalNode(args[2])
                    a + (b - a) * t
                }
                "linear" -> {
                    if (args.size == 3) {
                        val u = evalNode(args[0]).coerceIn(0.0, 1.0)
                        val v1 = evalNode(args[1])
                        val v2 = evalNode(args[2])
                        v1 + (v2 - v1) * u
                    } else {
                        val t = evalNode(args[0])
                        val t0 = evalNode(args[1])
                        val t1 = evalNode(args[2])
                        val v1 = evalNode(args[3])
                        val v2 = evalNode(args[4])
                        val span = t1 - t0
                        val u = if (abs(span) < 1e-12) 0.0 else ((t - t0) / span).coerceIn(0.0, 1.0)
                        v1 + (v2 - v1) * u
                    }
                }
                "ease" -> {
                    val uRaw: Double
                    val v1: Double
                    val v2: Double
                    if (args.size == 3) {
                        uRaw = evalNode(args[0]).coerceIn(0.0, 1.0)
                        v1 = evalNode(args[1])
                        v2 = evalNode(args[2])
                    } else {
                        val t = evalNode(args[0])
                        val t0 = evalNode(args[1])
                        val t1 = evalNode(args[2])
                        v1 = evalNode(args[3])
                        v2 = evalNode(args[4])
                        val span = t1 - t0
                        uRaw = if (abs(span) < 1e-12) 0.0 else ((t - t0) / span).coerceIn(0.0, 1.0)
                    }
                    val eased = uRaw * uRaw * (3.0 - 2.0 * uRaw)
                    v1 + (v2 - v1) * eased
                }
                "sin" -> sin(evalNode(args[0]))
                "cos" -> cos(evalNode(args[0]))
                "tan" -> {
                    val v = tan(evalNode(args[0]))
                    if (v.isFinite() && abs(v) < 1e9) v else 0.0
                }
                "abs" -> abs(evalNode(args[0]))
                "sqrt" -> {
                    val x = evalNode(args[0])
                    if (x < 0.0) 0.0 else sqrt(x)
                }
                "pow" -> evalNode(args[0]).pow(evalNode(args[1]))
                "min" -> {
                    var best = evalNode(args[0])
                    for (i in 1 until args.size) best = min(best, evalNode(args[i]))
                    best
                }
                "max" -> {
                    var best = evalNode(args[0])
                    for (i in 1 until args.size) best = max(best, evalNode(args[i]))
                    best
                }
                "floor" -> floor(evalNode(args[0]))
                "ceil" -> ceil(evalNode(args[0]))
                "round" -> evalNode(args[0]).roundToLong().toDouble()
                "random" -> {
                    val h = deterministicUnit(context.seed, context.index, ++randomCalls, (context.time * 1000.0).roundToLong())
                    when (args.size) {
                        0 -> h
                        1 -> h * evalNode(args[0])
                        else -> {
                            val lo = evalNode(args[0])
                            val hi = evalNode(args[1])
                            lo + (hi - lo) * h
                        }
                    }
                }
                "noise" -> when (args.size) {
                    1 -> smoothNoise1D(evalNode(args[0]), context.seed)
                    2 -> smoothNoise2D(evalNode(args[0]), evalNode(args[1]), context.seed)
                    else -> smoothNoise2D(evalNode(args[0]), evalNode(args[1]), evalNode(args[2]).toInt())
                }
                "wiggle" -> {
                    val freq = evalNode(args[0])
                    val amp = evalNode(args[1])
                    val seed = if (args.size == 3) evalNode(args[2]).toInt() else context.seed + context.index * 997
                    context.value + smoothNoise1D(context.time * freq, seed) * amp
                }
                "loopOut" -> {
                    val mode = if (args.isEmpty()) "cycle" else (args[0] as ExprNode.Str).value.lowercase()
                    evalLoopOut(mode)
                }
                "valueAtTime" -> {
                    val targetTime = evalNode(args[0])
                    valueAtTimeDepth++
                    if (valueAtTimeDepth > 16) {
                        throw ExprException(ExprError("valueAtTime recursion limit exceeded", node.pos))
                    }
                    try {
                        context.valueAtTimeProvider?.invoke(targetTime) ?: sampleKeyframesAtTime(targetTime)
                    } finally {
                        valueAtTimeDepth--
                    }
                }
                else -> throw ExprException(ExprError("Unknown function '${node.name}'", node.pos))
            },
        )
    }

    private fun evalLoopOut(mode: String): Double {
        val keys = context.keyframes.sortedBy { it.t }
        if (keys.size < 2) return context.value
        val dur = if (context.duration.isFinite() && context.duration > 1e-9) context.duration else 1.0
        val firstT = keys.first().t.toDouble() * dur
        val lastT = keys.last().t.toDouble() * dur
        val span = lastT - firstT
        if (span <= 1e-9) return keys.last().numericValue() ?: context.value
        val t = context.time
        if (t <= firstT) return keys.first().numericValue() ?: context.value
        if (t <= lastT) return sampleKeyframesAtTime(t)
        return when (mode) {
            "cycle" -> {
                val phase = (t - firstT) % span
                sampleKeyframesAtTime(firstT + phase)
            }
            "pingpong" -> {
                val doubleSpan = span * 2.0
                val phase = (t - firstT) % doubleSpan
                val mapped = if (phase <= span) firstT + phase else firstT + (doubleSpan - phase)
                sampleKeyframesAtTime(mapped)
            }
            "offset" -> {
                val firstV = keys.first().numericValue() ?: return context.value
                val lastV = keys.last().numericValue() ?: return context.value
                val elapsed = t - firstT
                val cycles = floor(elapsed / span)
                val phase = elapsed - cycles * span
                sampleKeyframesAtTime(firstT + phase) + cycles * (lastV - firstV)
            }
            "continue" -> {
                val lastKey = keys.last()
                val lastV = lastKey.numericValue() ?: return context.value
                val prevKey = keys.dropLast(1).lastOrNull { (lastKey.t - it.t) > 1e-6f } ?: return lastV
                val prevV = prevKey.numericValue() ?: return lastV
                val dt = (lastKey.t - prevKey.t).toDouble() * dur
                if (dt <= 1e-9) return lastV
                val slope = (lastV - prevV) / dt
                lastV + slope * (t - lastT)
            }
            else -> sampleKeyframesAtTime(t)
        }
    }

    private fun sampleKeyframesAtTime(timeSec: Double): Double {
        val keys = context.keyframes.sortedBy { it.t }
        if (keys.isEmpty()) return context.value
        val dur = if (context.duration.isFinite() && context.duration > 1e-9) context.duration else 1.0
        val uTime = (timeSec / dur).toFloat()
        if (uTime <= keys.first().t) return keys.first().numericValue() ?: context.value
        if (uTime >= keys.last().t) return keys.last().numericValue() ?: context.value
        val next = keys.indexOfFirst { it.t > uTime }
        if (next <= 0) return keys.last().numericValue() ?: context.value
        val a = keys[next - 1]
        val b = keys[next]
        val av = a.numericValue() ?: return context.value
        val bv = b.numericValue() ?: return av
        val span = b.t - a.t
        if (span <= 1e-9f) return bv
        val u = ((uTime - a.t) / span).coerceIn(0f, 1f)
        if (b.e == HoldEasing) return av
        val factor = if (b.e.isNullOrEmpty()) u.toDouble() else {
            val parsed = Easing.parse(b.e)
            if (parsed.type == "cubicBezier") parsed.at(u).toDouble() else u.toDouble()
        }
        return av + (bv - av) * factor
    }
}

private fun Keyframe.numericValue(): Double? =
    v.substringBefore(',').trim().finiteDouble()

private fun sanitize(value: Double): Double = if (value.isFinite()) value else 0.0

private fun hashMix(input: Long): Long {
    var x = input
    x = x xor (x ushr 33)
    x *= -0xae502812aa7333L
    x = x xor (x ushr 33)
    x *= -0x3b314601e57a13adL
    x = x xor (x ushr 33)
    return x
}

private fun deterministicUnit(seed: Int, index: Int, call: Int, bucket: Long): Double {
    var h = hashMix(seed.toLong() * 0x9E3779B97F4A7C15UL.toLong())
    h = hashMix(h xor (index.toLong() * 0xBF58476D1CE4E5B9UL.toLong()))
    h = hashMix(h xor (call.toLong() * 0x94D049BB133111EBUL.toLong()))
    h = hashMix(h xor bucket)
    val mantissa = (h ushr 11) and 0x1FFFFFFFFFFFFFL
    return mantissa.toDouble() / 9007199254740992.0
}

private fun latticeNoise1D(i: Long, seed: Int): Double {
    val h = hashMix(i * 0x9E3779B97F4A7C15UL.toLong() xor seed.toLong() * 0xBF58476D1CE4E5B9UL.toLong())
    val u = ((h ushr 11) and 0x1FFFFFFFFFFFFFL).toDouble() / 9007199254740992.0
    return u * 2.0 - 1.0
}

private fun fade(t: Double): Double = t * t * t * (t * (t * 6.0 - 15.0) + 10.0)

private fun smoothNoise1D(x: Double, seed: Int): Double {
    val clamped = if (x.isFinite()) x else 0.0
    val i = floor(clamped).toLong()
    val f = clamped - i
    val u = fade(f)
    val a = latticeNoise1D(i, seed)
    val b = latticeNoise1D(i + 1L, seed)
    return (a + (b - a) * u).coerceIn(-1.0, 1.0)
}

private fun latticeNoise2D(ix: Long, iy: Long, seed: Int): Double {
    var h = hashMix(ix * 0x9E3779B97F4A7C15UL.toLong())
    h = hashMix(h xor (iy * 0xBF58476D1CE4E5B9UL.toLong()))
    h = hashMix(h xor (seed.toLong() * 0x94D049BB133111EBUL.toLong()))
    val u = ((h ushr 11) and 0x1FFFFFFFFFFFFFL).toDouble() / 9007199254740992.0
    return u * 2.0 - 1.0
}

private fun smoothNoise2D(x: Double, y: Double, seed: Int): Double {
    val cx = if (x.isFinite()) x else 0.0
    val cy = if (y.isFinite()) y else 0.0
    val ix = floor(cx).toLong()
    val iy = floor(cy).toLong()
    val fx = cx - ix
    val fy = cy - iy
    val ux = fade(fx)
    val uy = fade(fy)
    val n00 = latticeNoise2D(ix, iy, seed)
    val n10 = latticeNoise2D(ix + 1L, iy, seed)
    val n01 = latticeNoise2D(ix, iy + 1L, seed)
    val n11 = latticeNoise2D(ix + 1L, iy + 1L, seed)
    val nx0 = n00 + (n10 - n00) * ux
    val nx1 = n01 + (n11 - n01) * ux
    return (nx0 + (nx1 - nx0) * uy).coerceIn(-1.0, 1.0)
}

object ExpressionEngine {
    const val DEFAULT_MAX_STEPS = 10_000
    const val DEFAULT_MAX_DEPTH = 48

    fun parse(source: String, maxDepth: Int = DEFAULT_MAX_DEPTH): ExpressionParseResult = try {
        val tokens = Lexer(source).tokenize()
        val ast = Parser(tokens, maxDepth.coerceAtLeast(1)).parse()
        ExpressionParseResult(ast = ast, error = null)
    } catch (e: ExprException) {
        ExpressionParseResult(ast = null, error = e.error)
    }

    fun validate(source: String, maxDepth: Int = DEFAULT_MAX_DEPTH): ExprError? =
        parse(source, maxDepth).error

    fun evaluate(source: String, context: ExpressionContext): ExprEvalResult {
        val parsed = parse(source, context.maxDepth)
        val ast = parsed.ast ?: return ExprEvalResult(context.value, parsed.error)
        return evaluate(ast, context)
    }

    fun evaluate(ast: ExprNode, context: ExpressionContext): ExprEvalResult = try {
        val value = Evaluator(context).eval(ast)
        ExprEvalResult(value = value, error = null)
    } catch (e: ExprException) {
        ExprEvalResult(value = sanitize(context.value), error = e.error)
    }

    fun evaluateNode(
        node: XmlNode,
        timeSec: Double,
        durationSec: Double,
        index: Int = 0,
        seed: Int = 0,
    ): ExprEvalResult? {
        val expr = node.expression ?: return null
        if (!expr.enabled) return null
        val safeDur = if (durationSec.isFinite() && durationSec > 1e-9) durationSec else 1.0
        val u = (timeSec / safeDur).toFloat().coerceIn(0f, 1f)
        val base = node.valueAt(u)?.substringBefore(',')?.trim()?.finiteDouble() ?: 0.0
        return evaluate(
            expr.source,
            ExpressionContext(
                time = timeSec,
                value = base,
                index = index,
                duration = safeDur,
                keyframes = node.keyframes,
                seed = seed,
            ),
        )
    }
}
