package com.tony.dawwen

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.FileOutputStream
import java.io.OutputStream
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/** مشاركة الملاحظات كنص، وتصديرها كملف Excel حقيقي (.xlsx) من غير أي مكتبات خارجية. */
object Exporter {

    const val XLSX_MIME = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"

    private fun day(): String = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    private fun stamp(t: Long): String = SimpleDateFormat("yyyy-MM-dd HH:mm", Locale.US).format(Date(t))

    fun fileName() = "notes-${day()}.xlsx"

    // ---------------- نص ----------------

    fun shareText(ctx: Context, text: String, subject: String) {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            putExtra(Intent.EXTRA_SUBJECT, subject)
        }
        ctx.startActivity(Intent.createChooser(send, "مشاركة عن طريق"))
    }

    fun zoneText(zone: Zone, notes: List<Note>): String = buildString {
        append("■ ").append(zone.name).append(" (").append(notes.size).append(")\n")
        for (n in notes) append("• ").append(n.text).append('\n')
    }.trimEnd()

    fun allText(zones: List<Zone>, notes: List<Note>): String = buildString {
        append("📝 ملاحظاتي — ").append(day()).append("\n\n")
        for (z in zones) {
            val items = notes.filter { it.zoneId == z.id && !it.done }.sortedBy { it.position }
            if (items.isEmpty()) continue
            append(zoneText(z, items)).append("\n\n")
        }
        val done = notes.filter { it.done }.sortedByDescending { it.doneAt }
        if (done.isNotEmpty()) {
            val names = zones.associate { it.id to it.name }
            append("✓ اتعملت (").append(done.size).append(")\n")
            for (n in done) {
                append("• ").append(n.text).append("  — من: ").append(names[n.zoneId] ?: "-").append('\n')
            }
        }
    }.trimEnd()

    // ---------------- Excel ----------------

    fun shareXlsx(ctx: Context, zones: List<Zone>, notes: List<Note>) {
        val dir = File(ctx.cacheDir, "exports").apply { mkdirs() }
        val file = File(dir, fileName())
        FileOutputStream(file).use { writeXlsx(it, zones, notes) }
        val uri = FileProvider.getUriForFile(ctx, ctx.packageName + ".fileprovider", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = XLSX_MIME
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newRawUri(file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        ctx.startActivity(Intent.createChooser(send, "إرسال ملف Excel"))
    }

    /**
     * شيت «كل الملاحظات» + شيت لكل قسم.
     * الأعمدة: القسم | الملاحظة | الحالة | اتكتبت | اتعملت — والشيت من اليمين للشمال.
     */
    fun writeXlsx(out: OutputStream, zones: List<Zone>, notes: List<Note>) {
        val names = zones.associate { it.id to it.name }
        val header = listOf("القسم", "الملاحظة", "الحالة", "اتكتبت", "اتعملت")
        val order = compareBy<Note>({ it.done }, { it.position })

        fun row(n: Note) = listOf(
            names[n.zoneId] ?: "",
            n.text,
            if (n.done) "اتعملت" else "لسه",
            stamp(n.createdAt),
            if (n.done) stamp(n.doneAt) else "",
        )

        val sheets = ArrayList<Pair<String, List<List<String>>>>()
        val used = HashSet<String>()
        val allName = uniqueSheetName("كل الملاحظات", used)
        sheets.add(allName to zones.flatMap { z -> notes.filter { it.zoneId == z.id }.sortedWith(order) }.map { row(it) })
        for (z in zones) {
            val rows = notes.filter { it.zoneId == z.id }.sortedWith(order).map { row(it) }
            sheets.add(uniqueSheetName(z.name, used) to rows)
        }

        ZipOutputStream(out).use { zip ->
            fun put(path: String, content: String) {
                zip.putNextEntry(ZipEntry(path))
                zip.write(content.toByteArray(Charsets.UTF_8))
                zip.closeEntry()
            }

            put("[Content_Types].xml", buildString {
                append(XML_HEAD)
                append("<Types xmlns=\"http://schemas.openxmlformats.org/package/2006/content-types\">")
                append("<Default Extension=\"rels\" ContentType=\"application/vnd.openxmlformats-package.relationships+xml\"/>")
                append("<Default Extension=\"xml\" ContentType=\"application/xml\"/>")
                append("<Override PartName=\"/xl/workbook.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml\"/>")
                append("<Override PartName=\"/xl/styles.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.styles+xml\"/>")
                for (i in sheets.indices) {
                    append("<Override PartName=\"/xl/worksheets/sheet${i + 1}.xml\" ContentType=\"application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml\"/>")
                }
                append("</Types>")
            })

            put("_rels/.rels", XML_HEAD +
                "<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">" +
                "<Relationship Id=\"rId1\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument\" Target=\"xl/workbook.xml\"/>" +
                "</Relationships>")

            put("xl/workbook.xml", buildString {
                append(XML_HEAD)
                append("<workbook xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\" ")
                append("xmlns:r=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships\"><sheets>")
                sheets.forEachIndexed { i, (name, _) ->
                    append("<sheet name=\"${esc(name)}\" sheetId=\"${i + 1}\" r:id=\"rId${i + 1}\"/>")
                }
                append("</sheets></workbook>")
            })

            put("xl/_rels/workbook.xml.rels", buildString {
                append(XML_HEAD)
                append("<Relationships xmlns=\"http://schemas.openxmlformats.org/package/2006/relationships\">")
                for (i in sheets.indices) {
                    append("<Relationship Id=\"rId${i + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet\" Target=\"worksheets/sheet${i + 1}.xml\"/>")
                }
                append("<Relationship Id=\"rId${sheets.size + 1}\" Type=\"http://schemas.openxmlformats.org/officeDocument/2006/relationships/styles\" Target=\"styles.xml\"/>")
                append("</Relationships>")
            })

            put("xl/styles.xml", STYLES)

            sheets.forEachIndexed { i, (_, rows) ->
                put("xl/worksheets/sheet${i + 1}.xml", sheetXml(header, rows))
            }
        }
    }

    private const val XML_HEAD = "<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?>"

    // 0 = عادي، 1 = عنوان (عريض أبيض على أخضر)، 2 = نص ملفوف
    private const val STYLES = XML_HEAD +
        "<styleSheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">" +
        "<fonts count=\"2\"><font><sz val=\"11\"/><name val=\"Calibri\"/></font>" +
        "<font><b/><sz val=\"11\"/><color rgb=\"FFFFFFFF\"/><name val=\"Calibri\"/></font></fonts>" +
        "<fills count=\"3\"><fill><patternFill patternType=\"none\"/></fill><fill><patternFill patternType=\"gray125\"/></fill>" +
        "<fill><patternFill patternType=\"solid\"><fgColor rgb=\"FF15803D\"/><bgColor indexed=\"64\"/></patternFill></fill></fills>" +
        "<borders count=\"1\"><border><left/><right/><top/><bottom/><diagonal/></border></borders>" +
        "<cellStyleXfs count=\"1\"><xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\"/></cellStyleXfs>" +
        "<cellXfs count=\"3\">" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\"/>" +
        "<xf numFmtId=\"0\" fontId=\"1\" fillId=\"2\" borderId=\"0\" xfId=\"0\" applyFont=\"1\" applyFill=\"1\"/>" +
        "<xf numFmtId=\"0\" fontId=\"0\" fillId=\"0\" borderId=\"0\" xfId=\"0\" applyAlignment=\"1\"><alignment wrapText=\"1\" vertical=\"top\"/></xf>" +
        "</cellXfs>" +
        "<cellStyles count=\"1\"><cellStyle name=\"Normal\" xfId=\"0\" builtinId=\"0\"/></cellStyles>" +
        "</styleSheet>"

    private fun sheetXml(header: List<String>, rows: List<List<String>>): String = buildString {
        append(XML_HEAD)
        append("<worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\">")
        append("<sheetViews><sheetView rightToLeft=\"1\" workbookViewId=\"0\">")
        append("<pane ySplit=\"1\" topLeftCell=\"A2\" activePane=\"bottomLeft\" state=\"frozen\"/>")
        append("</sheetView></sheetViews>")
        append("<cols>")
        append("<col min=\"1\" max=\"1\" width=\"18\" customWidth=\"1\"/>")
        append("<col min=\"2\" max=\"2\" width=\"60\" customWidth=\"1\"/>")
        append("<col min=\"3\" max=\"3\" width=\"10\" customWidth=\"1\"/>")
        append("<col min=\"4\" max=\"5\" width=\"18\" customWidth=\"1\"/>")
        append("</cols><sheetData>")
        (listOf(header) + rows).forEachIndexed { r, cells ->
            append("<row r=\"${r + 1}\">")
            cells.forEachIndexed { c, value ->
                val style = if (r == 0) 1 else if (c == 1) 2 else 0
                append("<c r=\"${'A' + c}${r + 1}\" t=\"inlineStr\" s=\"$style\">")
                append("<is><t xml:space=\"preserve\">${esc(value)}</t></is></c>")
            }
            append("</row>")
        }
        append("</sheetData></worksheet>")
    }

    private fun uniqueSheetName(raw: String, used: MutableSet<String>): String {
        var base = raw.filterNot { it in "[]:*?/\\'" }.trim().take(28)
        if (base.isEmpty()) base = "قسم"
        var name = base
        var i = 2
        while (!used.add(name.lowercase())) {
            name = "$base $i"
            i++
        }
        return name
    }

    private fun esc(s: String): String = buildString {
        for (ch in s) {
            when {
                ch == '&' -> append("&amp;")
                ch == '<' -> append("&lt;")
                ch == '>' -> append("&gt;")
                ch == '"' -> append("&quot;")
                ch == '\t' || ch == '\n' || ch == '\r' || ch >= ' ' -> append(ch)
                // باقي حروف التحكم مش مسموحة في XML — نتجاهلها
            }
        }
    }
}
