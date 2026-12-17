package il.volunteer.alert.core

/**
 * A small JSON reader/writer with no dependencies, so the core stays
 * portable (Android, JVM server, Kotlin/Native for iOS).
 * Values map to: Map<String, Any?>, List<Any?>, String, Double/Long, Boolean, null.
 */
object Json {

    class ParseException(msg: String) : Exception(msg)

    fun parse(text: String): Any? {
        val p = Parser(text)
        p.ws()
        val v = p.value()
        p.ws()
        if (p.i != text.length) throw ParseException("תו לא צפוי במיקום ${p.i}")
        return v
    }

    fun write(value: Any?, indent: Int = 2): String = StringBuilder().also { writeTo(it, value, indent, 0) }.toString()

    private fun writeTo(sb: StringBuilder, v: Any?, indent: Int, level: Int) {
        val nl = if (indent > 0) "\n" else ""
        fun pad(l: Int) = if (indent > 0) " ".repeat(indent * l) else ""
        when (v) {
            null -> sb.append("null")
            is String -> quote(sb, v)
            is Boolean -> sb.append(v)
            is Int, is Long -> sb.append(v.toString())
            is Number -> {
                val d = v.toDouble()
                if (d == Math.floor(d) && !d.isInfinite() && Math.abs(d) < 1e15) sb.append(d.toLong()) else sb.append(d)
            }
            is Map<*, *> -> {
                if (v.isEmpty()) { sb.append("{}"); return }
                sb.append('{').append(nl)
                var first = true
                for ((k, value) in v) {
                    if (!first) sb.append(',').append(nl)
                    first = false
                    sb.append(pad(level + 1))
                    quote(sb, k.toString())
                    sb.append(if (indent > 0) ": " else ":")
                    writeTo(sb, value, indent, level + 1)
                }
                sb.append(nl).append(pad(level)).append('}')
            }
            is Iterable<*> -> {
                val list = v.toList()
                if (list.isEmpty()) { sb.append("[]"); return }
                val simple = list.all { it == null || it is String || it is Number || it is Boolean }
                if (simple) {
                    sb.append('[')
                    list.forEachIndexed { i, x -> if (i > 0) sb.append(", "); writeTo(sb, x, indent, level + 1) }
                    sb.append(']')
                } else {
                    sb.append('[').append(nl)
                    list.forEachIndexed { i, x ->
                        if (i > 0) sb.append(',').append(nl)
                        sb.append(pad(level + 1))
                        writeTo(sb, x, indent, level + 1)
                    }
                    sb.append(nl).append(pad(level)).append(']')
                }
            }
            else -> quote(sb, v.toString())
        }
    }

    private fun quote(sb: StringBuilder, s: String) {
        sb.append('"')
        for (c in s) {
            when (c) {
                '"' -> sb.append("\\\"")
                '\\' -> sb.append("\\\\")
                '\n' -> sb.append("\\n")
                '\r' -> sb.append("\\r")
                '\t' -> sb.append("\\t")
                else -> if (c < ' ') sb.append(String.format("\\u%04x", c.code)) else sb.append(c)
            }
        }
        sb.append('"')
    }

    private class Parser(val s: String) {
        var i = 0

        fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

        fun value(): Any? {
            ws()
            if (i >= s.length) throw ParseException("JSON נקטע באמצע")
            return when (val c = s[i]) {
                '{' -> obj()
                '[' -> arr()
                '"' -> str()
                't' -> lit("true", true)
                'f' -> lit("false", false)
                'n' -> lit("null", null)
                else -> if (c == '-' || c.isDigit()) num() else throw ParseException("תו לא צפוי '$c' במיקום $i")
            }
        }

        fun lit(word: String, v: Any?): Any? {
            if (!s.startsWith(word, i)) throw ParseException("ציפיתי ל-$word במיקום $i")
            i += word.length
            return v
        }

        fun num(): Any {
            val start = i
            if (s[i] == '-') i++
            while (i < s.length && (s[i].isDigit() || s[i] in ".eE+-")) i++
            val t = s.substring(start, i)
            return t.toLongOrNull() ?: t.toDoubleOrNull() ?: throw ParseException("מספר לא תקין: $t")
        }

        fun str(): String {
            i++ // opening quote
            val sb = StringBuilder()
            while (true) {
                if (i >= s.length) throw ParseException("מחרוזת לא נסגרה")
                val c = s[i++]
                when (c) {
                    '"' -> return sb.toString()
                    '\\' -> {
                        val e = s[i++]
                        when (e) {
                            'n' -> sb.append('\n'); 't' -> sb.append('\t'); 'r' -> sb.append('\r')
                            'b' -> sb.append('\b'); 'f' -> sb.append('\u000C')
                            'u' -> { sb.append(s.substring(i, i + 4).toInt(16).toChar()); i += 4 }
                            else -> sb.append(e)
                        }
                    }
                    else -> sb.append(c)
                }
            }
        }

        fun arr(): List<Any?> {
            i++
            val out = ArrayList<Any?>()
            ws()
            if (s[i] == ']') { i++; return out }
            while (true) {
                out.add(value()); ws()
                when (s[i++]) {
                    ',' -> continue
                    ']' -> return out
                    else -> throw ParseException("ציפיתי ל-, או ] במיקום ${i - 1}")
                }
            }
        }

        fun obj(): Map<String, Any?> {
            i++
            val out = LinkedHashMap<String, Any?>()
            ws()
            if (s[i] == '}') { i++; return out }
            while (true) {
                ws()
                if (s[i] != '"') throw ParseException("ציפיתי לשם שדה במיקום $i")
                val k = str(); ws()
                if (s[i++] != ':') throw ParseException("ציפיתי ל-: במיקום ${i - 1}")
                out[k] = value(); ws()
                when (s[i++]) {
                    ',' -> continue
                    '}' -> return out
                    else -> throw ParseException("ציפיתי ל-, או } במיקום ${i - 1}")
                }
            }
        }
    }
}
