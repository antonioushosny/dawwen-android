package com.tony.dawwen

import android.Manifest
import android.app.Activity
import android.app.AlertDialog
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.graphics.Paint
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import kotlin.math.abs

/** شاشة الملاحظات مقسّمة على الأقسام + تصدير ومشاركة. */
class NotesActivity : BaseActivity() {

    companion object {
        private const val REQ_SAVE_XLSX = 21
        private const val REQ_NOTIF_PERM = 22
    }

    private lateinit var list: LinearLayout

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = FrameLayout(this).apply { setBackgroundColor(C.BG) }
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        val top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(14), dp(16), dp(4))
        }
        top.addView(label("الملاحظات", 28f, C.TEXT, true), lp(0, WRAP, 1f))
        top.addView(smallButton("+ قسم") { addZone() }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        top.addView(smallButton("تصدير") { exportMenu() }, lp(WRAP, WRAP).apply { marginEnd = dp(6) })
        top.addView(smallButton("⚙") { startActivity(Intent(this, SettingsActivity::class.java)) })
        column.addView(top, lp(MATCH, WRAP))

        column.addView(
            label("دوس على الدايرة لما تخلص · دوس على ⋮ للنقل أو التعديل أو التنبيه · اسحب الملاحظة يمين أو شمال للمسح", 13f, C.SUB).apply {
                setPadding(dp(18), dp(2), dp(18), dp(8))
            },
            lp(MATCH, WRAP)
        )

        list = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(0, 0, 0, dp(120))
        }
        val scroll = ScrollView(this).apply { addView(list) }
        column.addView(scroll, lp(MATCH, 0, 1f))
        root.addView(column, FrameLayout.LayoutParams(MATCH, MATCH))

        val fab = FrameLayout(this).apply {
            background = oval(C.RED)
            elevation = dp(8).toFloat()
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener {
                startActivity(
                    Intent(this@NotesActivity, MainActivity::class.java)
                        .putExtra(MainActivity.EXTRA_LISTEN, true)
                )
            }
        }
        fab.addView(ImageView(this).apply { setImageResource(R.drawable.ic_mic) },
            FrameLayout.LayoutParams(dp(32), dp(32), Gravity.CENTER))
        root.addView(fab, FrameLayout.LayoutParams(dp(68), dp(68), Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
            bottomMargin = dp(24)
        })

        setContentView(root)
    }

    override fun onResume() {
        super.onResume()
        render()
    }

    private fun smallButton(text: String, onClick: () -> Unit): TextView =
        button(text, C.CARD, C.TEXT, 12, onClick).apply {
            textSize = 15f
            setPadding(dp(12), dp(9), dp(12), dp(9))
        }

    // ---------------- العرض ----------------

    private fun render() {
        list.removeAllViews()
        val zones = db.zones()
        val notes = db.notes()
        val zoneById = zones.associateBy { it.id }

        for (z in zones) {
            val items = notes.filter { it.zoneId == z.id && !it.done }.sortedBy { it.position }
            list.addView(zoneSection(z, items))
        }

        val done = notes.filter { it.done }.sortedByDescending { it.doneAt }
        if (done.isNotEmpty()) {
            list.addView(label("اتعملت (${done.size})", 17f, C.SUB, true).apply {
                setPadding(dp(20), dp(20), dp(20), dp(8))
            })
            for (n in done) list.addView(swipeToDelete(noteRow(n, zoneById[n.zoneId], true)) { deleteNote(n) })
        }
    }

    private fun deleteNote(n: Note) {
        db.deleteNote(n.id)
        Reminders.cancel(this, n.id)
        render()
    }

    private fun zoneSection(z: Zone, items: List<Note>): View {
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundRect(withAlpha(z.color, 0x1C), dp(18).toFloat())
            setPadding(0, dp(2), 0, if (items.isEmpty()) dp(2) else dp(10))
            layoutParams = lp(MATCH, WRAP).apply { setMargins(dp(10), dp(5), dp(10), dp(5)) }
        }
        val head = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(12), dp(16), dp(10))
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { zoneMenu(z, items) }
        }
        head.addView(View(this).apply { background = oval(z.color) },
            lp(dp(10), dp(10)).apply { marginEnd = dp(10) })
        head.addView(label(z.name, 18f, z.color, true))
        if (items.isNotEmpty()) head.addView(label("   ${items.size}", 16f, C.SUB, true))
        box.addView(head, lp(MATCH, WRAP))
        items.forEach { box.addView(swipeToDelete(noteRow(it, z, false)) { deleteNote(it) }) }
        return box
    }

    private fun noteRow(n: Note, z: Zone?, done: Boolean): View {
        val color = z?.color ?: C.SUB
        val row = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            background = roundRect(C.CARD, dp(14).toFloat())
            setPadding(dp(10), dp(12), dp(14), dp(12))
            // لازم تفضل clickable حتى من غير زرار: عشان تاخد اللمسة العادية لوحدها
            // ومتسيبهاش توصل للمسح المخبّي تحتها في طبقة السحب.
            isClickable = true
            isSoundEffectsEnabled = false
            if (done) alpha = 0.65f
            layoutParams = lp(MATCH, WRAP).apply { setMargins(dp(10), dp(4), dp(10), dp(4)) }
        }

        row.addView(View(this).apply { background = roundRect(if (done) C.SUB else color, dp(2).toFloat()) },
            lp(dp(4), dp(36)).apply { marginEnd = dp(12) })

        val check = TextView(this).apply {
            gravity = Gravity.CENTER
            setTextColor(C.WHITE)
            textSize = 15f
            text = if (done) "✓" else ""
            background = if (done) oval(C.SUB) else oval(Color.TRANSPARENT, dp(2), color)
            isSoundEffectsEnabled = false
            setOnClickListener {
                db.setDone(n.id, !done)
                render()
            }
        }
        row.addView(check, lp(dp(28), dp(28)).apply { marginEnd = dp(12) })

        val texts = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        texts.addView(label(n.text, 16f, if (done) C.SUB else C.TEXT).apply {
            textAlignment = View.TEXT_ALIGNMENT_TEXT_START
            if (done) paintFlags = paintFlags or Paint.STRIKE_THRU_TEXT_FLAG
        }, lp(MATCH, WRAP))
        var meta = if (done) "من: ${z?.name ?: "-"} · ${ago(n.doneAt)}" else ago(n.createdAt)
        if (n.reminderAt > 0) meta += "  ⏰ ${formatReminder(n.reminderAt)}"
        texts.addView(label(meta, 12f, C.SUB).apply { textAlignment = View.TEXT_ALIGNMENT_VIEW_START }, lp(MATCH, WRAP))
        row.addView(texts, lp(0, WRAP, 1f))

        row.addView(label("⋮", 22f, C.SUB, true).apply {
            gravity = Gravity.CENTER
            setPadding(dp(10), dp(4), dp(4), dp(4))
            isClickable = true
            isSoundEffectsEnabled = false
            setOnClickListener { noteMenu(n) }
        }, lp(WRAP, WRAP))
        return row
    }

    /**
     * تلف الصف في إطار: تسحبه يمين أو شمال فبيبان زرار «مسح» أحمر تحته ويقف عنده —
     * دوس على الزرار فتتمسح، أو اسحب تاني/دوس في أي حتة تانية فيرجع مكانه (زي سامسونج بالظبط).
     */
    private fun swipeToDelete(row: View, onDelete: () -> Unit): View {
        val rowParams = row.layoutParams as LinearLayout.LayoutParams
        row.layoutParams = FrameLayout.LayoutParams(MATCH, WRAP)

        val revealPx = dp(84)
        fun deleteLabel() = label("مسح", 15f, C.WHITE, true).apply { gravity = Gravity.CENTER }
        val backing = FrameLayout(this).apply {
            background = roundRect(C.DARK_RED, dp(14).toFloat())
            isClickable = true
            isSoundEffectsEnabled = false
            addView(deleteLabel(), FrameLayout.LayoutParams(revealPx, MATCH, Gravity.START))
            addView(deleteLabel(), FrameLayout.LayoutParams(revealPx, MATCH, Gravity.END))
            setOnClickListener { onDelete() }
        }
        val wrapper = FrameLayout(this).apply {
            layoutParams = rowParams
            addView(backing, FrameLayout.LayoutParams(MATCH, MATCH))
            addView(row)
        }

        val touchSlop = ViewConfiguration.get(this).scaledTouchSlop
        val revealPxF = revealPx.toFloat()
        var downX = 0f
        var dragging = false
        var openOffset = 0f
        row.setOnTouchListener { v, event ->
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    dragging = false
                    false
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = event.rawX - downX
                    if (!dragging && abs(dx) > touchSlop) dragging = true
                    if (dragging) v.translationX = (openOffset + dx).coerceIn(-revealPxF, revealPxF)
                    dragging
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    if (dragging) {
                        val current = v.translationX
                        val snapTo = when {
                            current > revealPxF * 0.4f -> revealPxF
                            current < -revealPxF * 0.4f -> -revealPxF
                            else -> 0f
                        }
                        v.animate().translationX(snapTo).setDuration(150).start()
                        openOffset = snapTo
                        true
                    } else if (openOffset != 0f) {
                        v.animate().translationX(0f).setDuration(150).start()
                        openOffset = 0f
                        true
                    } else false
                }
                else -> false
            }
        }
        return wrapper
    }

    // ---------------- القوائم ----------------

    private fun noteMenu(n: Note) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions += "نقل لقسم تاني" to { moveNote(n) }
        actions += "تعديل" to { promptText("تعديل الملاحظة", n.text) { db.updateText(n.id, it); render() } }
        actions += "مشاركة" to { Exporter.shareText(this, n.text, "ملاحظة") }
        if (n.reminderAt > 0) {
            actions += "تغيير التنبيه (${formatReminder(n.reminderAt)})" to { pickReminder(n) }
            actions += "إلغاء التنبيه" to {
                db.setReminder(n.id, null)
                Reminders.cancel(this, n.id)
                render()
            }
        } else {
            actions += "ضبط تنبيه" to { pickReminder(n) }
        }
        actions += "مسح" to { confirm("تمسح الملاحظة دي؟", n.text, "مسح") { deleteNote(n) } }

        AlertDialog.Builder(this)
            .setTitle(n.text.take(60))
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun formatReminder(atMillis: Long): String =
        SimpleDateFormat("d/M - HH:mm", Locale.getDefault()).format(Date(atMillis))

    private fun pickReminder(n: Note) {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQ_NOTIF_PERM)
            toast("وافق على الإشعارات وبعدين دوس «ضبط تنبيه» تاني")
            return
        }
        val cal = Calendar.getInstance()
        if (n.reminderAt > 0) cal.timeInMillis = n.reminderAt else cal.add(Calendar.HOUR_OF_DAY, 1)
        DatePickerDialog(this, { _, y, m, d ->
            cal.set(y, m, d)
            TimePickerDialog(this, { _, h, min ->
                cal.set(Calendar.HOUR_OF_DAY, h)
                cal.set(Calendar.MINUTE, min)
                cal.set(Calendar.SECOND, 0)
                db.setReminder(n.id, cal.timeInMillis)
                Reminders.schedule(this, n.id, n.text, cal.timeInMillis)
                toast("اتضبط التنبيه ✓ ${formatReminder(cal.timeInMillis)}")
                render()
            }, cal.get(Calendar.HOUR_OF_DAY), cal.get(Calendar.MINUTE), true).show()
        }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show()
    }

    private fun moveNote(n: Note) {
        val targets = db.zones().filter { it.id != n.zoneId || n.done }
        AlertDialog.Builder(this)
            .setTitle("انقلها لـ")
            .setItems(targets.map { it.name }.toTypedArray()) { _, which ->
                db.moveNote(n.id, targets[which].id)
                render()
            }
            .show()
    }

    private fun zoneMenu(z: Zone, items: List<Note>) {
        val actions = mutableListOf<Pair<String, () -> Unit>>()
        actions += "مشاركة القسم ده" to { Exporter.shareText(this, Exporter.zoneText(z, items), z.name) }
        if (!z.isInbox) {
            actions += "تغيير الاسم" to {
                promptText("اسم القسم", z.name) { db.renameZone(z.id, it); render() }
            }
            actions += "مسح القسم" to {
                confirm("تمسح قسم «${z.name}»؟", "الملاحظات اللي فيه هترجع لـ «للفرز».", "مسح") {
                    db.deleteZone(z.id)
                    render()
                }
            }
        }
        AlertDialog.Builder(this)
            .setTitle(z.name)
            .setItems(actions.map { it.first }.toTypedArray()) { _, which -> actions[which].second() }
            .show()
    }

    private fun addZone() {
        promptText("قسم جديد", "", "إضافة") { name ->
            db.addZone(name)
            render()
        }
    }

    // ---------------- التصدير ----------------

    private fun exportMenu() {
        val items = arrayOf(
            "مشاركة كنص (Keep · OneNote · إيميل · واتساب)",
            "مشاركة ملف Excel",
            "حفظ ملف Excel على الموبايل",
        )
        AlertDialog.Builder(this)
            .setTitle("تصدير كل الملاحظات بأقسامها")
            .setItems(items) { _, which ->
                when (which) {
                    0 -> Exporter.shareText(this, Exporter.allText(db.zones(), db.notes()), "ملاحظاتي")
                    1 -> runCatching { Exporter.shareXlsx(this, db.zones(), db.notes()) }
                        .onFailure { toast("معرفتش أعمل الملف: ${it.message}") }
                    2 -> startActivityForResult(
                        Intent(Intent.ACTION_CREATE_DOCUMENT)
                            .addCategory(Intent.CATEGORY_OPENABLE)
                            .setType(Exporter.XLSX_MIME)
                            .putExtra(Intent.EXTRA_TITLE, Exporter.fileName()),
                        REQ_SAVE_XLSX
                    )
                }
            }
            .show()
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQ_SAVE_XLSX || resultCode != Activity.RESULT_OK) return
        val uri = data?.data ?: return
        runCatching {
            contentResolver.openOutputStream(uri)?.use { Exporter.writeXlsx(it, db.zones(), db.notes()) }
        }.onSuccess { toast("اتحفظ ✓") }
            .onFailure { toast("معرفتش أحفظ الملف: ${it.message}") }
    }
}
