package at.linuxio.brotikett.label

import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/**
 * The placeholders in texts and codes: `{date}`, `{time}`, `{n}` (the counter), `{date+14}` (in fourteen days),
 * `{date:dd.MM.yy}` and the names of the columns of a table. What is not known stays as it is written.
 */
class Fill(
    private val now: LocalDateTime,
    private val counter: Counter = Counter(),
    private val index: Int = 0,
    private val row: Map<String, String> = emptyMap(),
    private val locale: Locale = Locale.getDefault(),
) {
    fun apply(text: String): String = PLACE.replace(text) { found -> value(found.groupValues[1]) ?: found.value }

    private fun value(name: String): String? {
        row.entries.firstOrNull { it.key.equals(name, ignoreCase = true) }?.let { return it.value }
        if (name.equals("n", ignoreCase = true)) return counter.at(index)
        val date = DATE.matchEntire(name) ?: return null
        val (what, shift, pattern) = date.destructured
        val at = if (shift.isEmpty()) now else now.plusDays(shift.toLongOrNull() ?: return null)
        val format = if (pattern.isNotEmpty()) runCatching { DateTimeFormatter.ofPattern(pattern, locale) }.getOrNull() ?: return null
        else if (what.equals("time", true)) DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale)
        else DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale)
        return runCatching { at.format(format) }.getOrNull()
    }

    companion object {
        private val PLACE = Regex("""\{([^{}\n]+)\}""")
        private val DATE = Regex("""(date|time)([+-]\d{1,5})?(?::(.+))?""", RegexOption.IGNORE_CASE)

        /** The names between braces that are none of the built-in ones: columns a table has to give. */
        fun columns(label: Label): List<String> = texts(label)
            .flatMap { PLACE.findAll(it).map { found -> found.groupValues[1] } }
            .filterNot { it.equals("n", true) || DATE.matches(it) }
            .distinct()

        fun counts(label: Label): Boolean = texts(label).any { it.contains("{n}", ignoreCase = true) }

        private fun texts(label: Label) = label.elements.mapNotNull {
            when (it) {
                is Element.Text -> it.text
                is Element.Code -> it.content
                else -> null
            }
        }
    }
}
