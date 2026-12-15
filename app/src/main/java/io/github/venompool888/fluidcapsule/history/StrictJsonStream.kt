package io.github.venompool888.fluidcapsule.history

import java.io.Closeable
import java.io.Reader
import java.io.Writer

/**
 * Validating streaming filter for JSON input that enforces strict RFC 8259 string escapes,
 * rejects unescaped control characters, bounds single string/literal lengths, and caps
 * structural nesting depth across the entire stream (including skipped extension fields).
 */
internal class StrictJsonInput(
    private val input: Reader,
    private val maxStringLength: Int = DEFAULT_MAX_STRING_LENGTH,
    private val maxNestingDepth: Int = DEFAULT_MAX_NESTING_DEPTH,
    private val maxLiteralLength: Int = DEFAULT_MAX_LITERAL_LENGTH,
) : Reader() {
    private var quoted = false
    private var escaped = false
    private var unicodeRemaining = 0
    private var tokenLength = 0
    private var nestingDepth = 0

    init {
        require(maxStringLength > 0) { "maxStringLength must be positive" }
        require(maxNestingDepth > 0) { "maxNestingDepth must be positive" }
        require(maxLiteralLength > 0) { "maxLiteralLength must be positive" }
    }

    override fun read(buffer: CharArray, offset: Int, length: Int): Int {
        val count = input.read(buffer, offset, length)
        if (count <= 0) return count
        for (i in offset until offset + count) {
            val character = buffer[i]
            if (quoted) {
                when {
                    unicodeRemaining > 0 -> {
                        require(++tokenLength <= maxStringLength) {
                            "Backup string field exceeds maximum length ($maxStringLength)"
                        }
                        require(isHexDigit(character)) { "Invalid Unicode escape in JSON" }
                        unicodeRemaining--
                    }
                    escaped -> {
                        require(++tokenLength <= maxStringLength) {
                            "Backup string field exceeds maximum length ($maxStringLength)"
                        }
                        escaped = false
                        require(character in "\"\\/bfnrtu") { "Invalid JSON escape" }
                        if (character == 'u') unicodeRemaining = 4
                    }
                    character == '"' -> {
                        quoted = false
                        tokenLength = 0
                    }
                    character == '\\' -> {
                        require(++tokenLength <= maxStringLength) {
                            "Backup string field exceeds maximum length ($maxStringLength)"
                        }
                        escaped = true
                    }
                    else -> {
                        require(++tokenLength <= maxStringLength) {
                            "Backup string field exceeds maximum length ($maxStringLength)"
                        }
                        require(character >= ' ') { "Unescaped control character in JSON string" }
                    }
                }
            } else {
                when (character) {
                    '"' -> {
                        quoted = true
                        tokenLength = 0
                    }
                    '{', '[' -> {
                        tokenLength = 0
                        require(++nestingDepth <= maxNestingDepth) {
                            "Backup JSON nesting depth exceeds limit ($maxNestingDepth)"
                        }
                    }
                    '}', ']' -> {
                        tokenLength = 0
                        require(nestingDepth > 0) { "Unexpected closing JSON delimiter" }
                        nestingDepth--
                    }
                    ',', ':', ' ', '\t', '\r', '\n' -> {
                        tokenLength = 0
                    }
                    else -> {
                        require(++tokenLength <= maxLiteralLength) {
                            "Backup number or literal too long"
                        }
                    }
                }
            }
        }
        return count
    }

    override fun close() = input.close()

    companion object {
        const val DEFAULT_MAX_STRING_LENGTH = 2 * 1024 * 1024
        const val DEFAULT_MAX_NESTING_DEPTH = 32
        const val DEFAULT_MAX_LITERAL_LENGTH = 1024

        private fun isHexDigit(character: Char): Boolean =
            character in '0'..'9' || character in 'a'..'f' || character in 'A'..'F'
    }
}

internal enum class StrictJsonToken {
    BEGIN_OBJECT,
    END_OBJECT,
    BEGIN_ARRAY,
    END_ARRAY,
    STRING,
    NUMBER,
    BOOLEAN,
    NULL,
    END_DOCUMENT,
}

/**
 * Pure-JVM, RFC 8259 strict streaming JSON reader with constant memory footprint,
 * bounded string length, and bounded nesting depth.
 */
internal class StrictJsonReader(
    input: Reader,
    private val maxStringLength: Int = StrictJsonInput.DEFAULT_MAX_STRING_LENGTH,
    private val maxNestingDepth: Int = StrictJsonInput.DEFAULT_MAX_NESTING_DEPTH,
) : Closeable {
    private val source = StrictJsonInput(
        input = input,
        maxStringLength = maxStringLength,
        maxNestingDepth = maxNestingDepth,
    )
    private val buffer = CharArray(8192)
    private var bufferPos = 0
    private var bufferLimit = 0
    private var eof = false

    private val stack = ByteArray(maxNestingDepth + 2)
    private val stackHasElement = BooleanArray(maxNestingDepth + 2)
    private var stackSize = 0

    fun peek(): StrictJsonToken {
        skipWhitespace()
        val ch = peekChar()
        return when (ch) {
            -1 -> StrictJsonToken.END_DOCUMENT
            '{'.code -> StrictJsonToken.BEGIN_OBJECT
            '}'.code -> StrictJsonToken.END_OBJECT
            '['.code -> StrictJsonToken.BEGIN_ARRAY
            ']'.code -> StrictJsonToken.END_ARRAY
            '"'.code -> StrictJsonToken.STRING
            't'.code, 'f'.code -> StrictJsonToken.BOOLEAN
            'n'.code -> StrictJsonToken.NULL
            '-'.code, in '0'.code..'9'.code -> StrictJsonToken.NUMBER
            else -> throw IllegalArgumentException("Unexpected JSON character")
        }
    }

    fun beginObject() {
        skipWhitespace()
        require(nextChar() == '{'.code) { "Expected '{'" }
        pushContainer(CONTAINER_OBJECT)
    }

    fun hasNextObjectEntry(): Boolean {
        require(stackSize > 0 && stack[stackSize - 1] == CONTAINER_OBJECT) { "Not inside JSON object" }
        skipWhitespace()
        val ch = peekChar()
        if (ch == '}'.code) return false
        if (stackHasElement[stackSize - 1]) {
            require(ch == ','.code) { "Expected ',' or '}' in JSON object" }
            nextChar()
            skipWhitespace()
            require(peekChar() == '"'.code) { "Expected string property name after ','" }
        } else {
            require(ch == '"'.code) { "Expected string property name in JSON object" }
            stackHasElement[stackSize - 1] = true
        }
        return true
    }

    fun nextName(): String {
        val name = nextString()
        skipWhitespace()
        require(nextChar() == ':'.code) { "Expected ':' after object property name" }
        skipWhitespace()
        return name
    }

    fun endObject() {
        require(stackSize > 0 && stack[stackSize - 1] == CONTAINER_OBJECT) { "Not inside JSON object" }
        skipWhitespace()
        require(nextChar() == '}'.code) { "Expected '}'" }
        stackSize--
    }

    fun beginArray() {
        skipWhitespace()
        require(nextChar() == '['.code) { "Expected '['" }
        pushContainer(CONTAINER_ARRAY)
    }

    fun hasNextArrayElement(): Boolean {
        require(stackSize > 0 && stack[stackSize - 1] == CONTAINER_ARRAY) { "Not inside JSON array" }
        skipWhitespace()
        val ch = peekChar()
        if (ch == ']'.code) return false
        if (stackHasElement[stackSize - 1]) {
            require(ch == ','.code) { "Expected ',' or ']' in JSON array" }
            nextChar()
            skipWhitespace()
            require(peekChar() != ']'.code && peekChar() != -1) { "Trailing comma or EOF in JSON array" }
        } else {
            require(ch != -1) { "Unexpected EOF in JSON array" }
            stackHasElement[stackSize - 1] = true
        }
        return true
    }

    fun endArray() {
        require(stackSize > 0 && stack[stackSize - 1] == CONTAINER_ARRAY) { "Not inside JSON array" }
        skipWhitespace()
        require(nextChar() == ']'.code) { "Expected ']'" }
        stackSize--
    }

    fun nextString(): String {
        skipWhitespace()
        require(nextChar() == '"'.code) { "Expected string" }
        val sb = StringBuilder()
        while (true) {
            val ch = nextChar()
            require(ch != -1) { "Unterminated JSON string" }
            when (ch) {
                '"'.code -> return sb.toString()
                '\\'.code -> sb.append(readEscapeChar())
                else -> {
                    require(ch >= ' '.code) { "Unescaped control character in JSON string" }
                    sb.append(ch.toChar())
                }
            }
            require(sb.length <= maxStringLength) {
                "Backup string field exceeds maximum length ($maxStringLength)"
            }
        }
    }

    fun skipString() {
        skipWhitespace()
        require(nextChar() == '"'.code) { "Expected string" }
        var decodedLength = 0
        while (true) {
            val ch = nextChar()
            require(ch != -1) { "Unterminated JSON string" }
            when (ch) {
                '"'.code -> return
                '\\'.code -> {
                    readEscapeChar()
                    decodedLength++
                }
                else -> {
                    require(ch >= ' '.code) { "Unescaped control character in JSON string" }
                    decodedLength++
                }
            }
            require(decodedLength <= maxStringLength) {
                "Backup string field exceeds maximum length ($maxStringLength)"
            }
        }
    }

    fun nextNumberRaw(): String {
        skipWhitespace()
        val sb = StringBuilder()
        var ch = peekChar()
        if (ch == '-'.code) {
            sb.append('-')
            nextChar()
            ch = peekChar()
        }
        when {
            ch == '0'.code -> {
                sb.append('0')
                nextChar()
                val afterZero = peekChar()
                require(afterZero !in '0'.code..'9'.code) { "Leading zero in JSON number" }
            }
            ch in '1'.code..'9'.code -> {
                while (peekChar() in '0'.code..'9'.code) {
                    sb.append(nextChar().toChar())
                    require(sb.length <= StrictJsonInput.DEFAULT_MAX_LITERAL_LENGTH) { "JSON number too long" }
                }
            }
            else -> throw IllegalArgumentException("Invalid JSON number")
        }
        if (peekChar() == '.'.code) {
            sb.append(nextChar().toChar())
            require(peekChar() in '0'.code..'9'.code) { "Expected digit after decimal point" }
            while (peekChar() in '0'.code..'9'.code) {
                sb.append(nextChar().toChar())
                require(sb.length <= StrictJsonInput.DEFAULT_MAX_LITERAL_LENGTH) { "JSON number too long" }
            }
        }
        if (peekChar() == 'e'.code || peekChar() == 'E'.code) {
            sb.append(nextChar().toChar())
            if (peekChar() == '+'.code || peekChar() == '-'.code) {
                sb.append(nextChar().toChar())
            }
            require(peekChar() in '0'.code..'9'.code) { "Expected digit in exponent" }
            while (peekChar() in '0'.code..'9'.code) {
                sb.append(nextChar().toChar())
                require(sb.length <= StrictJsonInput.DEFAULT_MAX_LITERAL_LENGTH) { "JSON number too long" }
            }
        }
        val delimiter = peekChar()
        require(
            delimiter == -1 ||
                delimiter == ' '.code ||
                delimiter == '\t'.code ||
                delimiter == '\r'.code ||
                delimiter == '\n'.code ||
                delimiter == ','.code ||
                delimiter == '}'.code ||
                delimiter == ']'.code,
        ) { "Unexpected character after JSON number" }
        return sb.toString()
    }

    fun nextBoolean(): Boolean {
        skipWhitespace()
        return when (peekChar()) {
            't'.code -> {
                expectLiteral("true")
                true
            }
            'f'.code -> {
                expectLiteral("false")
                false
            }
            else -> throw IllegalArgumentException("Expected JSON boolean")
        }
    }

    fun nextNull() {
        skipWhitespace()
        expectLiteral("null")
    }

    fun skipValue() {
        when (peek()) {
            StrictJsonToken.BEGIN_OBJECT -> {
                beginObject()
                while (hasNextObjectEntry()) {
                    nextName()
                    skipValue()
                }
                endObject()
            }
            StrictJsonToken.BEGIN_ARRAY -> {
                beginArray()
                while (hasNextArrayElement()) {
                    skipValue()
                }
                endArray()
            }
            StrictJsonToken.STRING -> skipString()
            StrictJsonToken.NUMBER -> nextNumberRaw()
            StrictJsonToken.BOOLEAN -> nextBoolean()
            StrictJsonToken.NULL -> nextNull()
            else -> throw IllegalArgumentException("Expected JSON value")
        }
    }

    fun expectEndDocument() {
        require(stackSize == 0) { "Unclosed JSON container" }
        require(peek() == StrictJsonToken.END_DOCUMENT) { "Trailing content after JSON document" }
    }

    override fun close() = source.close()

    private fun pushContainer(type: Byte) {
        require(stackSize < maxNestingDepth) {
            "Backup JSON nesting depth exceeds limit ($maxNestingDepth)"
        }
        stack[stackSize] = type
        stackHasElement[stackSize] = false
        stackSize++
    }

    private fun expectLiteral(literal: String) {
        for (expected in literal) {
            require(nextChar() == expected.code) { "Expected JSON literal '$literal'" }
        }
        val delimiter = peekChar()
        require(
            delimiter == -1 ||
                delimiter == ' '.code ||
                delimiter == '\t'.code ||
                delimiter == '\r'.code ||
                delimiter == '\n'.code ||
                delimiter == ','.code ||
                delimiter == '}'.code ||
                delimiter == ']'.code,
        ) { "Unexpected character after JSON literal '$literal'" }
    }

    private fun readEscapeChar(): Char {
        val esc = nextChar()
        require(esc != -1) { "Unterminated escape in JSON string" }
        return when (esc) {
            '"'.code -> '"'
            '\\'.code -> '\\'
            '/'.code -> '/'
            'b'.code -> '\b'
            'f'.code -> '\u000C'
            'n'.code -> '\n'
            'r'.code -> '\r'
            't'.code -> '\t'
            'u'.code -> {
                var codeUnit = 0
                repeat(4) {
                    val hex = nextChar()
                    val digit = hexValue(hex)
                    require(digit >= 0) { "Invalid Unicode escape in JSON" }
                    codeUnit = (codeUnit shl 4) or digit
                }
                codeUnit.toChar()
            }
            else -> throw IllegalArgumentException("Invalid JSON escape")
        }
    }

    private fun hexValue(ch: Int): Int = when (ch) {
        in '0'.code..'9'.code -> ch - '0'.code
        in 'a'.code..'f'.code -> ch - 'a'.code + 10
        in 'A'.code..'F'.code -> ch - 'A'.code + 10
        else -> -1
    }

    private fun skipWhitespace() {
        while (true) {
            when (peekChar()) {
                ' '.code, '\t'.code, '\r'.code, '\n'.code -> nextChar()
                else -> return
            }
        }
    }

    private fun peekChar(): Int {
        if (bufferPos >= bufferLimit) {
            if (!refill()) return -1
        }
        return buffer[bufferPos].code
    }

    private fun nextChar(): Int {
        if (bufferPos >= bufferLimit) {
            if (!refill()) return -1
        }
        return buffer[bufferPos++].code
    }

    private fun refill(): Boolean {
        if (eof) return false
        bufferPos = 0
        bufferLimit = 0
        while (bufferLimit == 0) {
            val read = source.read(buffer, 0, buffer.size)
            if (read == -1) {
                eof = true
                return false
            }
            bufferLimit = read
        }
        return true
    }

    companion object {
        private const val CONTAINER_OBJECT: Byte = 1
        private const val CONTAINER_ARRAY: Byte = 2
    }
}

/**
 * Pure-JVM streaming pretty JSON writer producing deterministic 2-space indented UTF-8 JSON.
 */
internal class StrictJsonWriter(
    private val output: Writer,
    private val indent: String = "  ",
) : Closeable {
    private val stack = ByteArray(64)
    private val stackHasElement = BooleanArray(64)
    private var stackSize = 0
    private var pendingName = false

    fun beginObject(): StrictJsonWriter {
        beforeValue()
        output.write('{'.code)
        push(CONTAINER_OBJECT)
        return this
    }

    fun endObject(): StrictJsonWriter {
        require(!pendingName && stackSize > 0 && stack[stackSize - 1] == CONTAINER_OBJECT)
        val nonEmpty = stackHasElement[stackSize - 1]
        stackSize--
        if (nonEmpty && indent.isNotEmpty()) {
            writeNewlineAndIndent()
        }
        output.write('}'.code)
        return this
    }

    fun beginArray(): StrictJsonWriter {
        beforeValue()
        output.write('['.code)
        push(CONTAINER_ARRAY)
        return this
    }

    fun endArray(): StrictJsonWriter {
        require(!pendingName && stackSize > 0 && stack[stackSize - 1] == CONTAINER_ARRAY)
        val nonEmpty = stackHasElement[stackSize - 1]
        stackSize--
        if (nonEmpty && indent.isNotEmpty()) {
            writeNewlineAndIndent()
        }
        output.write(']'.code)
        return this
    }

    fun name(name: String): StrictJsonWriter {
        require(!pendingName && stackSize > 0 && stack[stackSize - 1] == CONTAINER_OBJECT)
        if (stackHasElement[stackSize - 1]) {
            output.write(','.code)
        } else {
            stackHasElement[stackSize - 1] = true
        }
        if (indent.isNotEmpty()) {
            writeNewlineAndIndent()
        }
        writeEscapedString(name)
        output.write(if (indent.isNotEmpty()) ": " else ":")
        pendingName = true
        return this
    }

    fun value(value: String): StrictJsonWriter {
        beforeValue()
        writeEscapedString(value)
        return this
    }

    fun value(value: Long): StrictJsonWriter {
        beforeValue()
        output.write(value.toString())
        return this
    }

    fun value(value: Int): StrictJsonWriter {
        beforeValue()
        output.write(value.toString())
        return this
    }

    fun value(value: Boolean): StrictJsonWriter {
        beforeValue()
        output.write(if (value) "true" else "false")
        return this
    }

    fun nullValue(): StrictJsonWriter {
        beforeValue()
        output.write("null")
        return this
    }

    override fun close() {
        output.flush()
        output.close()
    }

    private fun push(type: Byte) {
        require(stackSize < stack.size) { "JSON writer nesting limit exceeded" }
        stack[stackSize] = type
        stackHasElement[stackSize] = false
        stackSize++
    }

    private fun beforeValue() {
        if (pendingName) {
            pendingName = false
            return
        }
        if (stackSize > 0 && stack[stackSize - 1] == CONTAINER_ARRAY) {
            if (stackHasElement[stackSize - 1]) {
                output.write(','.code)
            } else {
                stackHasElement[stackSize - 1] = true
            }
            if (indent.isNotEmpty()) {
                writeNewlineAndIndent()
            }
        }
    }

    private fun writeNewlineAndIndent() {
        output.write('\n'.code)
        repeat(stackSize) { output.write(indent) }
    }

    private fun writeEscapedString(value: String) {
        output.write('"'.code)
        for (i in value.indices) {
            val ch = value[i]
            when (ch) {
                '"' -> output.write("\\\"")
                '\\' -> output.write("\\\\")
                '\b' -> output.write("\\b")
                '\u000C' -> output.write("\\f")
                '\n' -> output.write("\\n")
                '\r' -> output.write("\\r")
                '\t' -> output.write("\\t")
                else -> {
                    if (ch < ' ') {
                        val code = ch.code
                        output.write("\\u00")
                        output.write(HEX_CHARS[(code ushr 4) and 0xF].code)
                        output.write(HEX_CHARS[code and 0xF].code)
                    } else {
                        output.write(ch.code)
                    }
                }
            }
        }
        output.write('"'.code)
    }

    companion object {
        private const val CONTAINER_OBJECT: Byte = 1
        private const val CONTAINER_ARRAY: Byte = 2
        private const val HEX_CHARS = "0123456789abcdef"
    }
}
