package io.github.kanakaiah.remora.util

/** Plain verse content for previews and memorization, without editorial headings. */
fun memoryVerseText(raw: String, bookId: Int, verse: Int, version: String): String {
    var text = raw
        .replace(Regex("<b\\b[^>]*>[\\s\\S]*?</b>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<sup\\b[^>]*>[\\s\\S]*?</sup>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<S>\\d+</S>", RegexOption.IGNORE_CASE), "")
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), " ")
        .replace(Regex("<[^>]+>"), "")
        .replace("&nbsp;", " ").replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").trim()
    // LSB supplies these Psalm superscriptions as unmarked prefixes. Only
    // remove recognized title phrases, never an arbitrary first sentence.
    if (bookId == 19 && verse == 1 && version.equals("LSB", true)) {
        val title = Regex("^(?:For the choir director\\.|Of David\\.|A Maskil\\.|A Psalm of David\\.)\\s*")
        while (title.containsMatchIn(text)) text = text.replaceFirst(title, "")
    }
    return text.replace(Regex("\\s+"), " ").trim()
}
