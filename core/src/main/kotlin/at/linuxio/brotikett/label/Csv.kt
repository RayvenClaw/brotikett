package at.linuxio.brotikett.label

/** A table whose first line names the columns, as spreadsheets write it. */
class Table(val columns: List<String>, val rows: List<List<String>>) {
    fun row(i: Int): Map<String, String> = columns.indices.associate { columns[it] to rows[i].getOrElse(it) { "" } }
}

object Csv {
    /** Splits at commas, semicolons or tabs, whichever the first line has the most of. Quotes may enclose anything. */
    fun parse(text: String): Table {
        val clean = text.removePrefix("\uFEFF")
        val first = clean.lineSequence().firstOrNull().orEmpty()
        val separator = listOf(';', '\t', ',').maxBy { c -> first.count { it == c } }.takeIf { it in first } ?: ','
        val rows = ArrayList<List<String>>()
        var row = ArrayList<String>()
        val cell = StringBuilder()
        var quoted = false
        var i = 0
        fun endCell() {
            row.add(cell.toString())
            cell.clear()
        }
        fun endRow() {
            endCell()
            if (row.any { it.isNotBlank() }) rows.add(row)
            row = ArrayList()
        }
        while (i < clean.length) {
            val c = clean[i]
            if (quoted) {
                if (c != '"') cell.append(c)
                else if (clean.getOrNull(i + 1) == '"') {
                    cell.append('"')
                    i++
                } else quoted = false
            } else if (c == '"' && cell.isEmpty()) quoted = true
            else if (c == separator) endCell()
            else if (c == '\n') endRow()
            else if (c != '\r') cell.append(c)
            i++
        }
        if (cell.isNotEmpty() || row.isNotEmpty()) endRow()
        if (rows.isEmpty()) return Table(emptyList(), emptyList())
        val columns = rows.first().mapIndexed { n, name -> name.trim().ifEmpty { "column${n + 1}" } }
        return Table(columns, rows.drop(1))
    }
}
