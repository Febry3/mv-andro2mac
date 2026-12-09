package dev.febry.tray.testutil

import java.io.File

/** Minimal JSON reader for the canonical vector; tests must not add a JSON library. */
object TinyJson {
    fun parse(text: String): Any? = Reader(text).parseValue()

    private class Reader(private val text: String) {
        private var i = 0

        fun parseValue(): Any? {
            skipSpace()
            if (i >= text.length) fail()
            return when (val c = text[i]) {
                '{' -> parseObject()
                '[' -> parseArray()
                '"' -> parseString()
                't' -> literal("true", true)
                'f' -> literal("false", false)
                'n' -> literal("null", null)
                else -> if (c == '-' || c in '0'..'9') parseNumber() else fail()
            }
        }

        private fun parseObject(): Map<String, Any?> {
            expect('{')
            val out = LinkedHashMap<String, Any?>()
            skipSpace()
            if (peek('}')) {
                i++
                return out
            }
            while (true) {
                skipSpace()
                val key = parseString()
                skipSpace()
                expect(':')
                out[key] = parseValue()
                skipSpace()
                if (peek('}')) {
                    i++
                    return out
                }
                expect(',')
            }
        }

        private fun parseArray(): List<Any?> {
            expect('[')
            val out = ArrayList<Any?>()
            skipSpace()
            if (peek(']')) {
                i++
                return out
            }
            while (true) {
                out.add(parseValue())
                skipSpace()
                if (peek(']')) {
                    i++
                    return out
                }
                expect(',')
            }
        }

        private fun parseString(): String {
            expect('"')
            val out = StringBuilder()
            while (i < text.length) {
                val c = text[i++]
                when {
                    c == '"' -> return out.toString()
                    c == '\\' -> {
                        if (i >= text.length) fail()
                        when (val e = text[i++]) {
                            '"' -> out.append('"')
                            '\\' -> out.append('\\')
                            '/' -> out.append('/')
                            'b' -> out.append('\b')
                            'f' -> out.append('\u000C')
                            'n' -> out.append('\n')
                            'r' -> out.append('\r')
                            't' -> out.append('\t')
                            'u' -> {
                                if (i + 4 > text.length) fail()
                                out.append(text.substring(i, i + 4).toInt(16).toChar())
                                i += 4
                            }
                            else -> fail()
                        }
                    }
                    c.code < 0x20 -> fail()
                    else -> out.append(c)
                }
            }
            fail()
        }

        private fun parseNumber(): Number {
            val start = i
            if (peek('-')) i++
            while (i < text.length && text[i] in '0'..'9') i++
            var floating = false
            if (peek('.')) {
                floating = true
                i++
                while (i < text.length && text[i] in '0'..'9') i++
            }
            if (peek('e') || peek('E')) {
                floating = true
                i++
                if (peek('+') || peek('-')) i++
                while (i < text.length && text[i] in '0'..'9') i++
            }
            val raw = text.substring(start, i)
            return if (floating) raw.toDouble() else raw.toLong()
        }

        private fun <T> literal(word: String, value: T): T {
            if (!text.startsWith(word, i)) fail()
            i += word.length
            return value
        }

        private fun expect(c: Char) {
            if (i >= text.length || text[i] != c) fail()
            i++
        }

        private fun peek(c: Char): Boolean = i < text.length && text[i] == c

        private fun skipSpace() {
            while (i < text.length && text[i] in listOf(' ', '\n', '\r', '\t')) i++
        }

        private fun fail(): Nothing = throw IllegalArgumentException("invalid JSON at $i")
    }
}

object VectorFile {
    val root: Map<String, Any?> by lazy {
        val candidates = buildList {
            System.getProperty("tray.vector")?.let { add(File(it)) }
            add(File("../../protocol/test-vector.json"))
            add(File("../protocol/test-vector.json"))
            add(File("protocol/test-vector.json"))
        }
        val file = candidates.firstOrNull { it.isFile }
            ?: error("test-vector.json not found; looked in $candidates")
        @Suppress("UNCHECKED_CAST")
        TinyJson.parse(file.readText()) as Map<String, Any?>
    }

    @Suppress("UNCHECKED_CAST")
    fun obj(vararg path: String): Map<String, Any?> {
        var current: Any? = root
        for (part in path) {
            current = (current as? Map<String, Any?>)?.get(part)
                ?: error("missing vector path ${path.joinToString(".")}")
        }
        return current as Map<String, Any?>
    }

    fun string(vararg path: String): String {
        var current: Any? = root
        for (part in path) {
            current = (current as? Map<String, Any?>)?.get(part)
                ?: error("missing vector path ${path.joinToString(".")}")
        }
        return current as? String ?: error("not a string: ${path.joinToString(".")}")
    }

    fun int(vararg path: String): Int = (stringOrNumber(path) as Number).toInt()

    private fun stringOrNumber(path: Array<out String>): Any? {
        var current: Any? = root
        for (part in path) {
            current = (current as? Map<String, Any?>)?.get(part)
                ?: error("missing vector path ${path.joinToString(".")}")
        }
        return current
    }
}
