package dev.relay.music

/**
 * Text as search compares it: lower case and without accents, so "celesi" finds "Çelësi" and the
 * other way round. Accents that are written as marks of their own are left out too.
 */
internal fun searchText(text: String): String {
    if (text.all { it.code < 0x80 }) return text.lowercase()
    return buildString(text.length) {
        text.lowercase().forEach { char ->
            when {
                char.code < 0x80 -> append(char)
                char in '\u0300'..'\u036F' -> Unit
                else -> append(PLAIN_LETTERS[char] ?: char)
            }
        }
    }
}

/** What someone typed into a search field. An empty search matches everything. */
internal class Search(typed: String) {
    private val needle = searchText(typed.trim())
    val isEmpty: Boolean get() = needle.isEmpty()
    fun matches(vararg texts: String?): Boolean = isEmpty || texts.any { it != null && searchText(it).contains(needle) }
}

private val PLAIN_LETTERS: Map<Char, String> = buildMap {
    listOf(
        "a" to "àáâãäåāăąǎ", "ae" to "æ", "c" to "çćĉċč", "d" to "ďđð", "e" to "èéêëēĕėęěẽ", "g" to "ĝğġģ",
        "h" to "ĥħ", "i" to "ìíîïĩīĭįıǐ", "j" to "ĵ", "k" to "ķ", "l" to "ĺļľŀł", "n" to "ñńņňŉ",
        "o" to "òóôõöøōŏőǒ", "oe" to "œ", "r" to "ŕŗř", "s" to "śŝşšș", "ss" to "ß", "t" to "ţťŧț", "th" to "þ",
        "u" to "ùúûüũūŭůűųǔ", "w" to "ŵ", "y" to "ýÿŷỳ", "z" to "źżž",
    ).forEach { (plain, letters) -> letters.forEach { put(it, plain) } }
}
