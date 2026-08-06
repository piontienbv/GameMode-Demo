package pion.tech.pionbase.feature.gfxtool.data.config

internal class IniDocument private constructor(
    private val lines: MutableList<String>,
    private val newline: String,
    private val trailingNewline: Boolean,
) {
    fun put(
        key: String,
        value: String,
    ) {
        val keyPattern = Regex("""^(\s*)${Regex.escape(key)}(\s*)=(.*)$""", RegexOption.IGNORE_CASE)
        val index = lines.indexOfLast { keyPattern.matches(it) }
        if (index >= 0) {
            val match = checkNotNull(keyPattern.matchEntire(lines[index]))
            lines[index] = "${match.groupValues[1]}$key${match.groupValues[2]}=$value"
        } else {
            lines += "$key=$value"
        }
    }

    fun encode(): ByteArray {
        val body = lines.joinToString(newline)
        return (body + if (trailingNewline) newline else "").toByteArray(Charsets.UTF_8)
    }

    companion object {
        fun parse(bytes: ByteArray): IniDocument? {
            if (bytes.isEmpty()) return null
            val text = bytes.toString(Charsets.UTF_8)
            if (text.indexOf('\u0000') >= 0) return null
            val newline = if ("\r\n" in text) "\r\n" else "\n"
            val trailingNewline = text.endsWith("\n")
            val normalized = text.removeSuffix("\n").removeSuffix("\r")
            return IniDocument(
                lines = if (normalized.isEmpty()) mutableListOf() else normalized.split(Regex("""\r?\n""")).toMutableList(),
                newline = newline,
                trailingNewline = trailingNewline,
            )
        }
    }
}

