package ir.modiryar.app

import android.app.Activity
import android.app.AlertDialog
import android.app.AlarmManager
import android.app.PendingIntent
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.ContentValues
import android.content.Intent
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.content.pm.PackageManager
import android.provider.ContactsContract
import android.provider.Settings
import android.provider.OpenableColumns
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import android.graphics.Bitmap
import android.os.CountDownTimer
import android.os.SystemClock
import android.content.Context
import java.util.Calendar
import android.view.Gravity
import android.view.View
import android.widget.*
import org.xmlpull.v1.XmlPullParser
import org.xmlpull.v1.XmlPullParserFactory
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

private data class Tx(val id: Long, val day: String, val date: String, val kind: String,
                      val person: String, val amount: Long, val reason: String, val balance: Long)

class FinanceDb(context: android.content.Context) : SQLiteOpenHelper(context, "teymoor.db", null, 4) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE transactions (
            id INTEGER PRIMARY KEY AUTOINCREMENT, day TEXT NOT NULL, date TEXT NOT NULL,
            kind TEXT NOT NULL, person TEXT NOT NULL, amount INTEGER NOT NULL,
            reason TEXT NOT NULL, balance INTEGER NOT NULL)""")
        createExtraTables(db)
    }
    override fun onUpgrade(db: SQLiteDatabase, oldVersion: Int, newVersion: Int) { createExtraTables(db) }
    private fun createExtraTables(db: SQLiteDatabase) {
        db.execSQL("""CREATE TABLE IF NOT EXISTS employees(id INTEGER PRIMARY KEY AUTOINCREMENT, code TEXT, national TEXT, first TEXT, last TEXT, schoolCode TEXT, school TEXT, job TEXT, degree TEXT, field TEXT, gender TEXT, birth TEXT, phone TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS reminders(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT NOT NULL, description TEXT, repeatType TEXT, date TEXT, time TEXT, enabled INTEGER DEFAULT 1)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS events(id INTEGER PRIMARY KEY AUTOINCREMENT, category TEXT, title TEXT, date TEXT, time TEXT, place TEXT, people TEXT, details TEXT, status TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS notes(id INTEGER PRIMARY KEY AUTOINCREMENT, title TEXT, body TEXT, created TEXT)""")
        db.execSQL("""CREATE TABLE IF NOT EXISTS documents(id INTEGER PRIMARY KEY AUTOINCREMENT, name TEXT, uri TEXT, added TEXT)""")
        if (db.rawQuery("PRAGMA table_info(reminders)", null).use { c -> var found=false; while(c.moveToNext()) if(c.getString(1)=="weekdays") found=true; found }.not()) db.execSQL("ALTER TABLE reminders ADD COLUMN weekdays TEXT DEFAULT ''")
    }
    fun saveEmployee(values: List<String>, id: Long = 0): Long {
        val v = ContentValues().apply { listOf("code","national","first","last","schoolCode","school","job","degree","field","gender","birth","phone").forEachIndexed { i,k -> put(k, values.getOrElse(i){""}) } }
        return if (id == 0L) writableDatabase.insert("employees", null, v) else { writableDatabase.update("employees", v, "id=?", arrayOf(id.toString())).toLong() }
    }
    fun employees(): List<Pair<Long,List<String>>> { val out= mutableListOf<Pair<Long,List<String>>>(); readableDatabase.rawQuery("SELECT id,code,national,first,last,schoolCode,school,job,degree,field,gender,birth,phone FROM employees ORDER BY last,first",null).use { c -> while(c.moveToNext()) out += c.getLong(0) to (1..12).map { c.getString(it) ?: "" } }; return out }
    fun deleteEmployee(id:Long) { writableDatabase.delete("employees","id=?",arrayOf(id.toString())) }
    fun employeeExists(code:String,national:String):Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM employees WHERE (?<>'' AND code=?) OR (?<>'' AND national=?) LIMIT 1",
        arrayOf(code,code,national,national)
    ).use { it.moveToFirst() }
    fun saveReminder(title:String,desc:String,repeat:String,date:String,time:String,weekdays:String="",id:Long=0):Long { val v=ContentValues().apply { put("title",title);put("description",desc);put("repeatType",repeat);put("date",date);put("time",time);put("weekdays",weekdays);put("enabled",1) }; return if(id==0L) writableDatabase.insert("reminders",null,v) else { writableDatabase.update("reminders",v,"id=?",arrayOf(id.toString())).toLong() } }
    fun reminders():List<Array<String>> { val out= mutableListOf<Array<String>>(); readableDatabase.rawQuery("SELECT id,title,description,repeatType,date,time,enabled,weekdays FROM reminders ORDER BY id DESC",null).use { c -> while(c.moveToNext()) out += Array(8){i->c.getString(i) ?: ""} }; return out }
    fun toggleReminder(id:String,enabled:Boolean) { writableDatabase.execSQL("UPDATE reminders SET enabled=? WHERE id=?", arrayOf(if(enabled)1 else 0,id)) }
    fun deleteReminder(id:String) { writableDatabase.delete("reminders","id=?",arrayOf(id)) }
    fun addDocument(name:String,uri:String) { writableDatabase.execSQL("INSERT INTO documents(name,uri,added) VALUES(?,?,?)", arrayOf(name,uri,JalaliDate.format(JalaliDate.today()))) }
    fun documents():List<Array<String>> { val out= mutableListOf<Array<String>>(); readableDatabase.rawQuery("SELECT id,name,uri,added FROM documents ORDER BY id DESC",null).use{c->while(c.moveToNext())out+=Array(4){i->c.getString(i)?:""}};return out }
    fun renameDocument(id:String,name:String) { writableDatabase.execSQL("UPDATE documents SET name=? WHERE id=?", arrayOf(name,id)) }
    fun deleteDocument(id:String) { writableDatabase.delete("documents","id=?",arrayOf(id)) }
    fun documentUri(id:String):String? = readableDatabase.rawQuery("SELECT uri FROM documents WHERE id=?",arrayOf(id)).use { if(it.moveToFirst()) it.getString(0) else null }
    fun addEvent(category:String,title:String,date:String,time:String,place:String,people:String,details:String) { writableDatabase.execSQL("INSERT INTO events(category,title,date,time,place,people,details,status) VALUES(?,?,?,?,?,?,?,?)", arrayOf(category,title,date,time,place,people,details,"برنامه‌ریزی‌شده")) }
    fun events(category:String?=null):List<Array<String>> { val out= mutableListOf<Array<String>>(); val sql="SELECT id,category,title,date,time,place,people,details,status FROM events"+(if(category==null) "" else " WHERE category=?")+" ORDER BY date,time"; readableDatabase.rawQuery(sql,if(category==null)null else arrayOf(category)).use { c -> while(c.moveToNext()) out += Array(9){i->c.getString(i) ?: ""} }; return out }
    fun deleteEvent(id:String) { writableDatabase.delete("events","id=?",arrayOf(id)) }
    fun addNote(title:String,body:String) { val v=ContentValues().apply { put("title",title);put("body",body);put("created",java.text.SimpleDateFormat("yyyy/MM/dd",java.util.Locale.US).format(java.util.Date())) }; writableDatabase.insert("notes",null,v) }
    fun notes():List<Pair<String,String>> { val out= mutableListOf<Pair<String,String>>(); readableDatabase.rawQuery("SELECT title,body FROM notes ORDER BY id DESC",null).use { c -> while(c.moveToNext()) out += c.getString(0) to c.getString(1) }; return out }
    fun all(): List<Tx> {
        val result = mutableListOf<Tx>()
        readableDatabase.rawQuery("SELECT id,day,date,kind,person,amount,reason,balance FROM transactions ORDER BY id DESC", null).use { c ->
            while (c.moveToNext()) result += Tx(c.getLong(0), c.getString(1), c.getString(2), c.getString(3), c.getString(4), c.getLong(5), c.getString(6), c.getLong(7))
        }
        return result
    }
    fun insert(t: Tx): Long {
        val v = ContentValues().apply {
            put("day", t.day); put("date", t.date); put("kind", t.kind); put("person", t.person)
            put("amount", t.amount); put("reason", t.reason); put("balance", t.balance)
        }
        return writableDatabase.insert("transactions", null, v)
    }
    fun exists(t: Tx): Boolean = readableDatabase.rawQuery(
        "SELECT 1 FROM transactions WHERE day=? AND date=? AND kind=? AND person=? AND amount=? AND reason=? AND balance=? LIMIT 1",
        arrayOf(t.day, t.date, t.kind, t.person, t.amount.toString(), t.reason, t.balance.toString())
    ).use { it.moveToFirst() }
}

class MainActivity : androidx.fragment.app.FragmentActivity() {
    private lateinit var db: FinanceDb
    private lateinit var list: LinearLayout
    private lateinit var summary: TextView
    private val teal = Color.rgb(22, 124, 128)
    private val ink = Color.rgb(25, 45, 62)
    private val muted = Color.rgb(104, 120, 132)
    private var timer: CountDownTimer? = null
    private var timerEndAt = 0L
    private var stopwatchBase = 0L
    private var stopwatchRunning = false
    private val headers = listOf("روز", "تاریخ", "دریافت/پرداخت", "نام و نام خانوادگی", "مبلغ", "بابت", "مانده موجودی")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        db = FinanceDb(this)
        createNotificationChannel()
        requestNotificationPermissionIfNeeded()
        requestExactAlarmAccessIfNeeded()
        ReminderReceiver.rescheduleAll(this)
        showHome()
        maybeLockApp()
    }

    override fun onResume() {
        super.onResume()
        if (::db.isInitialized) ReminderReceiver.rescheduleAll(this)
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()
    private fun rounded(fill: Int, radiusDp: Int = 14, stroke: Int = Color.TRANSPARENT): GradientDrawable =
        GradientDrawable().apply { setColor(fill); cornerRadius = dp(radiusDp).toFloat(); if (stroke != Color.TRANSPARENT) setStroke(dp(1), stroke) }
    private fun text(value: String, size: Float = 14f, color: Int = ink): TextView = TextView(this).apply {
        text = value; textSize = size; setTextColor(color)
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        textDirection = View.TEXT_DIRECTION_RTL
        setLineSpacing(dp(2).toFloat(), 1.04f)
    }
    private fun field(hintText: String): EditText = EditText(this).apply {
        hint = hintText; textSize = 14f; singleLine = true
        gravity = Gravity.RIGHT or Gravity.CENTER_VERTICAL
        textDirection = View.TEXT_DIRECTION_RTL
        typeface = android.graphics.Typeface.create("sans-serif", android.graphics.Typeface.NORMAL)
        setPadding(dp(14), dp(3), dp(14), dp(3))
        background = rounded(Color.WHITE, 12, Color.rgb(224, 232, 236))
    }
    private fun button(label: String, action: () -> Unit): Button = Button(this).apply {
        text = label; isAllCaps = false; setTextColor(Color.WHITE)
        textSize = 14f; typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        background = rounded(teal, 13)
        elevation = dp(2).toFloat()
        minHeight = dp(46); minimumHeight = dp(46)
        setPadding(dp(12), dp(4), dp(12), dp(4))
        setOnClickListener { action() }
    }
    private fun showFinance() {
        val root = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setBackgroundColor(Color.rgb(243,247,249)); setPadding(dp(16), dp(18), dp(16), dp(8)) }
        val title = text("تیموریار  |  امور مالی", 22f).apply { setTextColor(ink); gravity = Gravity.RIGHT; typeface = android.graphics.Typeface.DEFAULT_BOLD }
        root.addView(title)
        root.addView(text("ثبت، ورود و خروجی تراکنش‌های بانکی", 13f, muted).apply { gravity = Gravity.RIGHT })
        val actions = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER; setPadding(0, dp(12), 0, dp(8)) }
        actions.addView(button("ورود فایل Excel", ::pickExcel), LinearLayout.LayoutParams(0, dp(48), 1f))
        val spacer = View(this); actions.addView(spacer, LinearLayout.LayoutParams(dp(8), 1))
        actions.addView(button("خروجی Excel", ::exportExcel), LinearLayout.LayoutParams(0, dp(48), 1f))
        root.addView(actions)
        root.addView(text("ثبت تراکنش جدید", 16f).apply { gravity = Gravity.RIGHT; setPadding(0,dp(8),0,dp(4)); typeface = android.graphics.Typeface.DEFAULT_BOLD })
        val day = field("روز")
        val date = field("تاریخ شمسی (مثلاً ۱۴۰۵/۰۱/۱۵)")
        val kind = Spinner(this).apply { adapter = ArrayAdapter(this@MainActivity, android.R.layout.simple_spinner_dropdown_item, listOf("دریافت", "پرداخت")) }
        val person = field("نام و نام خانوادگی")
        val amount = field("مبلغ")
        amount.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        val reason = field("بابت")
        val balance = field("مانده موجودی")
        balance.inputType = android.text.InputType.TYPE_CLASS_NUMBER
        listOf(day, date, kind, person, amount, reason, balance).forEach { root.addView(it, LinearLayout.LayoutParams(-1, dp(48)).apply { bottomMargin = dp(5) }) }
        root.addView(button("ثبت تراکنش", {
            val a = amount.text.toString().trim().toLongOrNull()
            val b = balance.text.toString().trim().toLongOrNull()
            if (day.text.isBlank() || date.text.isBlank() || a == null || b == null) {
                Toast.makeText(this, "روز، تاریخ، مبلغ و مانده را درست وارد کنید.", Toast.LENGTH_LONG).show()
            } else {
                db.insert(Tx(0, day.text.toString().trim(), date.text.toString().trim(), kind.selectedItem.toString(), person.text.toString().trim(), a, reason.text.toString().trim(), b))
                Toast.makeText(this, "تراکنش ثبت شد", Toast.LENGTH_SHORT).show(); showFinance()
            }
        }), LinearLayout.LayoutParams(-1, dp(48)))
        summary = text("", 13f, muted).apply { gravity = Gravity.RIGHT; setPadding(0, dp(12), 0, dp(6)) }
        root.addView(summary)
        val scroll = ScrollView(this)
        list = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        scroll.addView(list)
        root.addView(scroll, LinearLayout.LayoutParams(-1, 0, 1f))
        setContentView(root)
        refreshRows()
    }

    private fun refreshRows() {
        val rows = db.all()
        val received = rows.filter { it.kind == "دریافت" }.sumOf { it.amount }
        val paid = rows.filter { it.kind == "پرداخت" }.sumOf { it.amount }
        val currentBalance = rows.firstOrNull()?.balance ?: 0L
        summary.text = "تعداد: ${rows.size}   |   دریافت: ${received}   |   پرداخت: ${paid}   |   آخرین مانده: ${currentBalance}"
        list.removeAllViews()
        if (rows.isEmpty()) list.addView(text("هنوز تراکنشی ثبت نشده است.", 14f, muted).apply { gravity = Gravity.CENTER; setPadding(0, dp(24), 0, dp(24)) })
        rows.forEach { t ->
            val card = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(dp(12),dp(10),dp(12),dp(10)); background=rounded(Color.WHITE,14,Color.rgb(232,238,241)); elevation=dp(1).toFloat() }
            card.addView(text("${t.kind}  •  ${t.amount}", 15f).apply { gravity = Gravity.RIGHT; typeface = android.graphics.Typeface.DEFAULT_BOLD })
            card.addView(text("${t.person}   |   ${t.date}   |   ${t.day}", 13f, muted).apply { gravity = Gravity.RIGHT })
            card.addView(text("بابت: ${t.reason}   |   مانده: ${t.balance}", 13f, muted).apply { gravity = Gravity.RIGHT })
            val lp = LinearLayout.LayoutParams(-1, -2); lp.bottomMargin = dp(7); list.addView(card, lp)
        }
    }

    private fun pickExcel() {
        val i = Intent(Intent.ACTION_OPEN_DOCUMENT).apply { addCategory(Intent.CATEGORY_OPENABLE); type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet" }
        startActivityForResult(i, 41)
    }
    private fun exportExcel() {
        val i = Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
            addCategory(Intent.CATEGORY_OPENABLE); type = "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"; putExtra(Intent.EXTRA_TITLE, "Teymooryar_Finance.xlsx")
        }
        startActivityForResult(i, 42)
    }
    @Deprecated("Legacy activity result API for broad Android compatibility")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (resultCode != RESULT_OK) return
        val uri = data?.data ?: return
        try {
            if (requestCode == 41) {
                val imported = readXlsx(uri)
                var added = 0; var skipped = 0
                imported.forEach { if (db.exists(it)) skipped++ else { db.insert(it); added++ } }
                showFinance()
                Toast.makeText(this, "$added ردیف وارد شد؛ $skipped ردیف تکراری رد شد.", Toast.LENGTH_LONG).show()
            } else if (requestCode == 42) {
                contentResolver.openOutputStream(uri)?.use { it.write(makeXlsx(db.all())) }
                Toast.makeText(this, "فایل Excel ذخیره شد.", Toast.LENGTH_LONG).show()
            } else if (requestCode == 44) {
                val rows=readEmployeeXlsx(uri); var added=0; var skipped=0
                rows.forEach { row ->
                    val normalized=row.toMutableList().apply { this[10]=normalizeDigits(this[10]).replace('-', '/') }
                    val valid=normalized[2].isNotBlank() && normalized[3].isNotBlank() &&
                        (normalized[10].isBlank() || runCatching { JalaliDate.parse(normalized[10]) }.isSuccess)
                    if(valid && !db.employeeExists(normalized[0],normalized[1])) {
                        db.saveEmployee(normalized); added++
                    } else skipped++
                }
                showEmployees();Toast.makeText(this,"$added پرونده وارد شد؛ $skipped ردیف نامعتبر یا تکراری رد شد.",Toast.LENGTH_LONG).show()
            } else if (requestCode == 46) {
                contentResolver.openOutputStream(uri)?.use { it.write(makeEmployeeTemplateXlsx()) }
                Toast.makeText(this,"قالب Excel پرسنل ذخیره شد؛ اطلاعات را از ردیف دوم وارد کنید.",Toast.LENGTH_LONG).show()
            } else if (requestCode == 45) {
                archivePickedDocument(uri)
            } else if (requestCode == 43) {
                contentResolver.openOutputStream(uri)?.bufferedWriter(Charsets.UTF_8)?.use { it.write(pendingVcf.orEmpty()) }
                Toast.makeText(this, "فایل مخاطبین ذخیره شد.", Toast.LENGTH_LONG).show()
            }
        } catch (e: Exception) {
            Toast.makeText(this, "خطا در پردازش فایل: ${e.message ?: "ساختار فایل نامعتبر است"}", Toast.LENGTH_LONG).show()
        }
    }

    private fun pickEmployeeExcel(){
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"}
        startActivityForResult(i,44)
    }
    private fun saveEmployeeExcelTemplate(){
        val i=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE)
            type="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"
            putExtra(Intent.EXTRA_TITLE,"Teymooryar_Employees_Template.xlsx")
        }
        startActivityForResult(i,46)
    }
    private fun makeEmployeeTemplateXlsx():ByteArray {
        val columns=listOf("کد پرسنلی","کد ملی","نام","نام خانوادگی","کد مدرسه","نام مدرسه","سمت","مدرک تحصیلی","رشته تحصیلی","جنسیت","تاریخ تولد شمسی","شماره تماس")
        fun esc(s:String)=s.replace("&","&amp;").replace("<","&lt;").replace(">","&gt;").replace("\"","&quot;").replace("'","&apos;")
        fun colName(n0:Int):String{var n=n0+1;var out="";while(n>0){val r=(n-1)%26;out=('A'.code+r).toChar()+out;n=(n-1)/26};return out}
        val sheet=buildString{
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            append("<row r=\"1\">")
            columns.forEachIndexed{index,value->append("<c r=\"${colName(index)}1\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value)}</t></is></c>")}
            append("</row></sheetData></worksheet>")
        }
        val files=linkedMapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="پرسنل" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to sheet
        )
        val output=ByteArrayOutputStream()
        ZipOutputStream(output).use{zip->files.forEach{(name,content)->zip.putNextEntry(ZipEntry(name));zip.write(content.toByteArray(Charsets.UTF_8));zip.closeEntry()}}
        return output.toByteArray()
    }
    private fun readEmployeeXlsx(uri:Uri):List<List<String>> {
        val entries=HashMap<String,ByteArray>()
        contentResolver.openInputStream(uri)?.use { input -> ZipInputStream(input).use { z ->
            while(true) { val e=z.nextEntry?:break; if(!e.isDirectory) entries[e.name]=z.readBytes(); z.closeEntry() }
        } } ?: throw IllegalArgumentException("فایل قابل خواندن نیست")
        val shared=entries["xl/sharedStrings.xml"]?.let{parseSharedStrings(it)}?: emptyList()
        val sheet=entries["xl/worksheets/sheet1.xml"]?:throw IllegalArgumentException("برگه اول پیدا نشد")
        val rows=parseGenericSheet(sheet,shared,64).filter { row -> row.any { it.isNotBlank() } }
        if(rows.isEmpty()) return emptyList()

        // Supports both the documented 12-column order and workbooks whose headers are named.
        val aliases=listOf(
            setOf("کدپرسنلی","کدکارمندی","personnelcode","employeecode","code"),
            setOf("کدملی","شمارهملی","nationalcode","nationalid"),
            setOf("نام","firstname","first"),
            setOf("نامخانوادگی","نامفامیل","lastname","surname"),
            setOf("کدمدرسه","schoolcode"),
            setOf("ناممدرسه","مدرسه","schoolname","school"),
            setOf("سمت","عنوانشغلی","job","position"),
            setOf("مدرکتحصیلی","مدرک","degree"),
            setOf("رشتهتحصیلی","رشته","field","major"),
            setOf("جنسیت","gender"),
            setOf("تاریختولد","تولد","birthdate","birthday"),
            setOf("شمارهتماس","تلفن","موبایل","شمارههمراه","phone","mobile")
        )
        fun normalizeHeader(value:String)=normalizeDigits(value).lowercase(java.util.Locale.ROOT)
            .replace(Regex("[\\s_\\-\\u200c\\u200f]+"),"")
            .replace("ي","ی").replace("ك","ک").replace(":","")
        val header=rows.first().map(::normalizeHeader)
        val mapping=IntArray(12){-1}
        aliases.forEachIndexed { target,names ->
            val idx=header.indexOfFirst { h -> names.any { normalizeHeader(it)==h } }
            if(idx>=0) mapping[target]=idx
        }
        val hasRecognizedHeader=mapping.count { it>=0 }>=3
        val dataRows=if(hasRecognizedHeader) rows.drop(1) else rows
        return dataRows.map { source ->
            val result=MutableList(12){i ->
                val sourceIndex=if(hasRecognizedHeader) mapping[i] else i
                if(sourceIndex>=0) source.getOrNull(sourceIndex).orEmpty().trim() else ""
            }
            val raw=normalizeDigits(result[10]).trim()
            if(raw.matches(Regex("\\d+(\\.0+)?"))) {
                val serial=raw.substringBefore('.').toLongOrNull()
                if(serial!=null && serial in 1..100000) {
                    val g=java.time.LocalDate.of(1899,12,30).plusDays(serial)
                    result[10]=JalaliDate.format(JalaliDate.toJalali(java.lang.String.format(java.util.Locale.US,"%04d/%02d/%02d",g.year,g.monthValue,g.dayOfMonth)))
                }
            }
            result
        }.filter { it.any(String::isNotBlank) }
    }
    private fun parseGenericSheet(bytes:ByteArray,shared:List<String>,columns:Int):List<List<String>> { val out= mutableListOf<List<String>>();val p=parser(bytes);var row:MutableList<String>?=null;var ref="";var type="";var value="";var inline=StringBuilder();var inCell=false;var event=p.eventType;while(event!=XmlPullParser.END_DOCUMENT){when(event){XmlPullParser.START_TAG->when(p.name){"row"->row=MutableList(columns){""};"c"->{ref=p.getAttributeValue(null,"r")?:"";type=p.getAttributeValue(null,"t")?:"";value="";inline=StringBuilder();inCell=true};"v"->if(inCell)value=p.nextText();"t"->if(inCell&&type=="inlineStr")inline.append(p.nextText())};XmlPullParser.END_TAG->when(p.name){"c"->{val col=ref.takeWhile{it.isLetter()}.fold(0){n,ch->n*26+(ch.uppercaseChar().code-64)}-1;if(col in 0 until columns&&row!=null)row!![col]=when(type){"s"->shared.getOrNull(value.toIntOrNull()?:-1).orEmpty();"inlineStr"->inline.toString();else->value};inCell=false};"row"->{row?.let{out+=it};row=null}}};event=p.next()};return out }
    private fun queryDisplayName(uri:Uri):String { var name="سند";contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())name=it.getString(0)?:name};return name }
    private fun pickDocument(){
        val i=Intent(Intent.ACTION_OPEN_DOCUMENT).apply{
            addCategory(Intent.CATEGORY_OPENABLE)
            type="*/*"
            putExtra(Intent.EXTRA_MIME_TYPES,arrayOf("application/pdf","image/*","application/msword","application/vnd.openxmlformats-officedocument.wordprocessingml.document","application/vnd.ms-excel","application/vnd.openxmlformats-officedocument.spreadsheetml.sheet","text/plain"))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_PERSISTABLE_URI_PERMISSION)
        }
        startActivityForResult(i,45)
    }
    private fun archivePickedDocument(uri:Uri){
        val persisted=runCatching {
            contentResolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
            true
        }.getOrDefault(false)
        if(!persisted){
            Toast.makeText(this,"گوشی اجازه نگهداری دسترسی این فایل را نداد؛ فایل دیگری انتخاب کنید.",Toast.LENGTH_LONG).show()
            return
        }
        val nameInput=EditText(this).apply{setText(queryDisplayName(uri));hint="نام سند در بایگانی";gravity=Gravity.RIGHT}
        AlertDialog.Builder(this).setTitle("ثبت سند در بایگانی").setMessage("برای سند یک نام قابل جست‌وجو وارد کنید.")
            .setView(nameInput)
            .setPositiveButton("ذخیره"){_,_->
                val name=nameInput.text.toString().trim().ifBlank{queryDisplayName(uri)}
                db.addDocument(name,uri.toString());showDocuments()
                Toast.makeText(this,"سند در بایگانی ثبت شد.",Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("انصراف"){_,_->runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
            .setOnCancelListener{runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
            .show()
    }
    private fun showDocuments(){
        val root=page("بایگانی اسناد")
        root.addView(text("فایل‌های انتخاب‌شده از گوشی اینجا ثبت می‌شوند؛ حذف از فهرست، فایل اصلی گوشی را پاک نمی‌کند.",12f,muted).apply{gravity=Gravity.RIGHT})
        addAction(root,"＋ افزودن سند از گوشی",::pickDocument)
        val docs=db.documents()
        if(docs.isEmpty()) root.addView(text("هنوز سندی در بایگانی ثبت نشده است.",14f,muted).apply{gravity=Gravity.CENTER;setPadding(0,dp(24),0,dp(24))})
        docs.forEach{d->
            val uri=Uri.parse(d[2])
            val mime=contentResolver.getType(uri)?:"نوع فایل نامشخص"
            val card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL;setPadding(dp(12),dp(10),dp(12),dp(10));background=rounded(Color.WHITE,12,Color.rgb(225,233,237))}
            card.addView(text("📄  ${d[1]}",15f,ink).apply{gravity=Gravity.RIGHT})
            card.addView(text("تاریخ ثبت: ${d[3]}  •  $mime",11f,muted).apply{gravity=Gravity.RIGHT})
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
            row.addView(button("بازکردن"){try{
                val open=Intent(Intent.ACTION_VIEW).setDataAndType(uri,mime).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                startActivity(open)
            }catch(_:Exception){Toast.makeText(this@MainActivity,"برنامه‌ای برای بازکردن این نوع فایل پیدا نشد.",Toast.LENGTH_LONG).show()}},LinearLayout.LayoutParams(0,dp(44),1f))
            row.addView(button("تغییر نام"){val edit=EditText(this).apply{setText(d[1]);gravity=Gravity.RIGHT};AlertDialog.Builder(this).setTitle("تغییر نام سند").setView(edit).setPositiveButton("ذخیره"){_,_->val n=edit.text.toString().trim();if(n.isNotEmpty()){db.renameDocument(d[0],n);showDocuments()}}.setNegativeButton("انصراف",null).show()},LinearLayout.LayoutParams(0,dp(44),1f))
            row.addView(button("حذف از فهرست"){AlertDialog.Builder(this).setTitle("حذف سند").setMessage("فقط رکورد بایگانی حذف می‌شود و فایل اصلی گوشی باقی می‌ماند.").setPositiveButton("حذف"){_,_->runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)};db.deleteDocument(d[0]);showDocuments()}.setNegativeButton("انصراف",null).show()},LinearLayout.LayoutParams(0,dp(44),1f))
            card.addView(row);root.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})
        }
        addAction(root,"بازگشت",::showTools);setContentView(root)
    }
    private fun biometricAvailable(): Boolean =
        BiometricManager.from(this).canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

    private fun showBiometricPrompt(onSuccess: () -> Unit, onCancel: (() -> Unit)? = null) {
        val prompt=BiometricPrompt(this,ContextCompat.getMainExecutor(this),object:BiometricPrompt.AuthenticationCallback(){
            override fun onAuthenticationSucceeded(result:BiometricPrompt.AuthenticationResult){super.onAuthenticationSucceeded(result);onSuccess()}
            override fun onAuthenticationError(errorCode:Int,errString:CharSequence){super.onAuthenticationError(errorCode,errString);onCancel?.invoke()}
            override fun onAuthenticationFailed(){super.onAuthenticationFailed();Toast.makeText(this@MainActivity,"اثر انگشت شناسایی نشد؛ دوباره تلاش کنید.",Toast.LENGTH_SHORT).show()}
        })
        val info=BiometricPrompt.PromptInfo.Builder()
            .setTitle("قفل تیموریار")
            .setSubtitle("برای ادامه، اثر انگشت خود را تأیید کنید")
            .setNegativeButtonText("انصراف")
            .setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_WEAK)
            .build()
        prompt.authenticate(info)
    }

    private fun maybeLockApp(){
        if(!getSharedPreferences("security",MODE_PRIVATE).getBoolean("biometric",false)) return
        if(!biometricAvailable()) {
            getSharedPreferences("security",MODE_PRIVATE).edit().putBoolean("biometric",false).apply()
            Toast.makeText(this,"قفل اثر انگشت در دسترس نیست؛ تنظیم قفل غیرفعال شد.",Toast.LENGTH_LONG).show()
            return
        }
        showBiometricPrompt(onSuccess={},onCancel={finish()})
    }

    private fun securitySettings(){
        val prefs=getSharedPreferences("security",MODE_PRIVATE)
        val enabled=prefs.getBoolean("biometric",false)
        if(!enabled && !biometricAvailable()) {
            Toast.makeText(this,"ابتدا اثر انگشت را در تنظیمات گوشی ثبت کنید.",Toast.LENGTH_LONG).show()
            return
        }
        android.app.AlertDialog.Builder(this)
            .setTitle("قفل اثر انگشت")
            .setMessage(if(enabled) "برای غیرفعال‌کردن قفل، اثر انگشت را تأیید کنید." else "برای فعال‌کردن قفل، اثر انگشت خود را تأیید کنید. پس از آن، ورودهای بعدی به تیموریار با اثر انگشت محافظت می‌شود.")
            .setPositiveButton(if(enabled) "تأیید و غیرفعال‌سازی" else "تأیید و فعال‌سازی") { _, _ ->
                if(!biometricAvailable()) {
                    Toast.makeText(this,"اثر انگشت در دسترس نیست.",Toast.LENGTH_LONG).show()
                } else {
                    showBiometricPrompt(onSuccess={
                        prefs.edit().putBoolean("biometric",!enabled).apply()
                        Toast.makeText(this,if(enabled) "قفل اثر انگشت غیرفعال شد." else "قفل اثر انگشت فعال شد.",Toast.LENGTH_LONG).show()
                    })
                }
            }
            .setNegativeButton("انصراف",null)
            .show()
    }

    private fun readXlsx(uri: Uri): List<Tx> {
        val entries = HashMap<String, ByteArray>()
        contentResolver.openInputStream(uri)!!.use { input -> ZipInputStream(input).use { zip ->
            while (true) { val e = zip.nextEntry ?: break; if (!e.isDirectory) entries[e.name] = zip.readBytes(); zip.closeEntry() }
        } }
        val shared = entries["xl/sharedStrings.xml"]?.let { parseSharedStrings(it) } ?: emptyList()
        val sheet = entries["xl/worksheets/sheet1.xml"] ?: throw IllegalArgumentException("برگه اول فایل پیدا نشد")
        val rows = parseSheet(sheet, shared)
        if (rows.isEmpty()) return emptyList()
        val result = mutableListOf<Tx>()
        rows.drop(1).forEachIndexed { index, cells ->
            if (cells.all { it.isBlank() }) return@forEachIndexed
            fun cell(i: Int) = cells.getOrNull(i)?.trim().orEmpty()
            val kindRaw = cell(2)
            val kind = when {
                kindRaw.contains("دریافت") || kindRaw.equals("واریز", true) || kindRaw.equals("deposit", true) -> "دریافت"
                kindRaw.contains("پرداخت") || kindRaw.contains("برداشت") || kindRaw.equals("withdrawal", true) -> "پرداخت"
                else -> throw IllegalArgumentException("نوع تراکنش در ردیف ${index + 2} مشخص نیست")
            }
            val amount = parseAmount(cell(4)) ?: throw IllegalArgumentException("مبلغ ردیف ${index + 2} معتبر نیست")
            val balance = parseAmount(cell(6)) ?: 0L
            result += Tx(0, cell(0), normalizeDigits(cell(1)), kind, cell(3), amount, cell(5), balance)
        }
        return result
    }
    private fun parseAmount(s: String): Long? = normalizeDigits(s).replace(",", "").replace("٬", "").replace(" ", "").toLongOrNull()
    private fun normalizeDigits(s: String): String = s.map { c -> when (c) {
        in '۰'..'۹' -> ('0'.code + c.code - '۰'.code).toChar()
        in '٠'..'٩' -> ('0'.code + c.code - '٠'.code).toChar()
        else -> c
    } }.joinToString("")

    private fun parser(bytes: ByteArray): XmlPullParser = XmlPullParserFactory.newInstance().newPullParser().apply { setInput(ByteArrayInputStream(bytes), "UTF-8") }
    private fun parseSharedStrings(bytes: ByteArray): List<String> {
        val out = mutableListOf<String>(); val p = parser(bytes); var inSi = false; val b = StringBuilder()
        var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            if (event == XmlPullParser.START_TAG && p.name == "si") { inSi = true; b.setLength(0) }
            else if (inSi && event == XmlPullParser.START_TAG && p.name == "t") b.append(p.nextText())
            else if (event == XmlPullParser.END_TAG && p.name == "si") { out += b.toString(); inSi = false }
            event = p.next()
        }
        return out
    }
    private fun parseSheet(bytes: ByteArray, shared: List<String>): List<List<String>> {
        val out = mutableListOf<List<String>>(); val p = parser(bytes); var row: MutableList<String>? = null
        var ref = ""; var type = ""; var value = ""; var inCell = false; var inline = StringBuilder(); var event = p.eventType
        while (event != XmlPullParser.END_DOCUMENT) {
            when (event) {
                XmlPullParser.START_TAG -> when (p.name) {
                    "row" -> row = MutableList(7) { "" }
                    "c" -> { ref = p.getAttributeValue(null, "r") ?: ""; type = p.getAttributeValue(null, "t") ?: ""; value = ""; inline = StringBuilder(); inCell = true }
                    "v" -> if (inCell) value = p.nextText()
                    "t" -> if (inCell && type == "inlineStr") inline.append(p.nextText())
                }
                XmlPullParser.END_TAG -> when (p.name) {
                    "c" -> {
                        val col = ref.takeWhile { it.isLetter() }.fold(0) { n, ch -> n * 26 + (ch.uppercaseChar().code - 64) } - 1
                        if (col in 0..6 && row != null) row!![col] = when (type) { "s" -> shared.getOrNull(value.toIntOrNull() ?: -1).orEmpty(); "inlineStr" -> inline.toString(); else -> value }
                        inCell = false
                    }
                    "row" -> { row?.let { out += it }; row = null }
                }
            }
            event = p.next()
        }
        return out
    }

    private fun makeXlsx(rows: List<Tx>): ByteArray {
        val all = mutableListOf(headers) + rows.map { listOf(it.day, it.date, it.kind, it.person, it.amount.toString(), it.reason, it.balance.toString()) }
        fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;").replace("'", "&apos;")
        fun colName(n0: Int): String { var n = n0 + 1; var s = ""; while (n > 0) { val r = (n - 1) % 26; s = ('A'.code + r).toChar() + s; n = (n - 1) / 26 }; return s }
        val sheet = buildString {
            append("<?xml version=\"1.0\" encoding=\"UTF-8\" standalone=\"yes\"?><worksheet xmlns=\"http://schemas.openxmlformats.org/spreadsheetml/2006/main\"><sheetData>")
            all.forEachIndexed { ri, cells ->
                append("<row r=\"${ri + 1}\">")
                cells.forEachIndexed { ci, value ->
                    val ref = "${colName(ci)}${ri + 1}"
                    append("<c r=\"$ref\" t=\"inlineStr\"><is><t xml:space=\"preserve\">${esc(value)}</t></is></c>")
                }
                append("</row>")
            }
            append("</sheetData></worksheet>")
        }
        val files = linkedMapOf(
            "[Content_Types].xml" to """<?xml version="1.0" encoding="UTF-8"?><Types xmlns="http://schemas.openxmlformats.org/package/2006/content-types"><Default Extension="rels" ContentType="application/vnd.openxmlformats-package.relationships+xml"/><Default Extension="xml" ContentType="application/xml"/><Override PartName="/xl/workbook.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.sheet.main+xml"/><Override PartName="/xl/worksheets/sheet1.xml" ContentType="application/vnd.openxmlformats-officedocument.spreadsheetml.worksheet+xml"/></Types>""",
            "_rels/.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/officeDocument" Target="xl/workbook.xml"/></Relationships>""",
            "xl/workbook.xml" to """<?xml version="1.0" encoding="UTF-8"?><workbook xmlns="http://schemas.openxmlformats.org/spreadsheetml/2006/main" xmlns:r="http://schemas.openxmlformats.org/officeDocument/2006/relationships"><sheets><sheet name="تراکنش‌ها" sheetId="1" r:id="rId1"/></sheets></workbook>""",
            "xl/_rels/workbook.xml.rels" to """<?xml version="1.0" encoding="UTF-8"?><Relationships xmlns="http://schemas.openxmlformats.org/package/2006/relationships"><Relationship Id="rId1" Type="http://schemas.openxmlformats.org/officeDocument/2006/relationships/worksheet" Target="worksheets/sheet1.xml"/></Relationships>""",
            "xl/worksheets/sheet1.xml" to sheet
        )
        val output = ByteArrayOutputStream()
        ZipOutputStream(output).use { zip -> files.forEach { (name, content) -> zip.putNextEntry(ZipEntry(name)); zip.write(content.toByteArray(Charsets.UTF_8)); zip.closeEntry() } }
        return output.toByteArray()
    }
    private fun requestExactAlarmAccessIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            val alarmManager = getSystemService(AlarmManager::class.java)
            if (!alarmManager.canScheduleExactAlarms()) {
                android.app.AlertDialog.Builder(this)
                    .setTitle("اجازه زمان‌بندی دقیق هشدارها")
                    .setMessage("برای نمایش یادآورها و تولدها در ساعت انتخاب‌شده، اجازه هشدار دقیق را فعال کنید. در صورت رد کردن، هشدارها ممکن است با کمی تأخیر نمایش داده شوند.")
                    .setPositiveButton("تنظیم اجازه") { _, _ ->
                        runCatching {
                            startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:$packageName")))
                        }
                    }
                    .setNegativeButton("بعداً", null)
                    .show()
            }
        }
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33 &&
            checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 903)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= 26) getSystemService(NotificationManager::class.java).createNotificationChannel(
            NotificationChannel("modiryar_alerts", "هشدارهای تیموریار", NotificationManager.IMPORTANCE_HIGH).apply { description = "یادآور جلسات، کلاس‌ها و کارهای تیموریار" })
    }
    private fun page(titleText:String):LinearLayout = LinearLayout(this).apply {
        orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL
        setPadding(dp(16),dp(18),dp(16),dp(12)); setBackgroundColor(Color.rgb(243,247,249))
        addView(text(titleText,23f).apply { gravity=Gravity.RIGHT; typeface=android.graphics.Typeface.create("sans-serif",android.graphics.Typeface.BOLD); setPadding(0,0,0,dp(12)) })
    }
    private fun addAction(parent:LinearLayout,label:String,action:()->Unit) { val b=button(label,action); parent.addView(b,LinearLayout.LayoutParams(-1,dp(48)).apply { bottomMargin=dp(8) }) }
    private fun showHome() {
        val root=page("تیموریار");
        val hero=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(dp(16),dp(16),dp(16),dp(16)); background=rounded(Color.rgb(16,42,67),18) }
        hero.addView(text("سامانه مدیریت، برنامه‌ریزی و ابزارهای کاربردی",16f,Color.WHITE).apply { gravity=Gravity.RIGHT; typeface=android.graphics.Typeface.create("sans-serif-medium",android.graphics.Typeface.NORMAL) })
        hero.addView(text("امور پرسنلی • مالی • جلسات • یادآورها",12f,Color.rgb(190,220,224)).apply { gravity=Gravity.RIGHT; setPadding(0,dp(5),0,0) })
        root.addView(hero)
        val sc=ScrollView(this); val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL; setPadding(0,dp(12),0,0) }
        addAction(body,"👥  مشخصات کارمندان و تولدها",::showEmployees)
        addAction(body,"💰  امور مالی و Excel بانک",::showFinance)
        addAction(body,"🔔  یادآورها و هشدارها",::showReminders)
        addAction(body,"📅  جلسات",{showEvents("جلسه")})
        addAction(body,"🏫  کلاس‌ها",{showEvents("کلاس")})
        addAction(body,"🧰  ابزارهای کاربردی",::showTools)
        addAction(body,"📝  دفتر یادداشت",::showNotes)
        addAction(body,"📊  گزارش مدیریتی",::showReport)
        addAction(body,"🔐  قفل اثر انگشت",::securitySettings)
        sc.addView(body); root.addView(sc,LinearLayout.LayoutParams(-1,0,1f)); setContentView(root)
    }
    private fun showEmployees() {
        val root=page("مشخصات کارمندان")
        addAction(root,"➕ ثبت کارمند جدید",{ employeeForm() })
        addAction(root,"🎂 تولد کارکنان",::showBirthdays)
        addAction(root,"📥 ورود گروهی کارکنان از Excel",::pickEmployeeExcel)
        addAction(root,"📄 دریافت قالب Excel پرسنل",::saveEmployeeExcelTemplate)
        addAction(root,"📤 خروجی مخاطبین (VCF)",::exportContacts)
        val sc=ScrollView(this); val box=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; layoutDirection=View.LAYOUT_DIRECTION_RTL }
        db.employees().forEach { (id,v) ->
            val card=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL; setPadding(dp(12),dp(10),dp(12),dp(10)); setBackgroundColor(Color.WHITE) }
            card.addView(text("${v[2]} ${v[3]}",16f).apply { gravity=Gravity.RIGHT; typeface=android.graphics.Typeface.DEFAULT_BOLD })
            card.addView(text("کد: ${v[0]}  |  سمت: ${v[6]}  |  تولد: ${v[10]}",13f,muted).apply { gravity=Gravity.RIGHT })
            card.addView(text("تماس: ${v[11]}  |  مدرسه: ${v[5]}",13f,muted).apply { gravity=Gravity.RIGHT })
            val row=LinearLayout(this).apply { orientation=LinearLayout.HORIZONTAL }
            row.addView(button("ویرایش"){employeeForm(id,v)},LinearLayout.LayoutParams(0,dp(44),1f)); row.addView(button("حذف"){db.deleteEmployee(id);showEmployees()},LinearLayout.LayoutParams(0,dp(44),1f))
            card.addView(row); box.addView(card,LinearLayout.LayoutParams(-1,-2).apply { bottomMargin=dp(8) })
        }
        sc.addView(box); root.addView(sc,LinearLayout.LayoutParams(-1,0,1f)); addAction(root,"بازگشت",::showHome); setContentView(root)
    }

    private fun showBirthdays() {
        val root=page("تولد کارکنان")
        val now=JalaliDate.today()
        val month=now.month
        val day=now.day
        val year=now.year
        val people=db.employees().mapNotNull { (_,v) ->
            val parts=v[10].replace('۰','0').replace('۱','1').replace('۲','2').replace('۳','3').replace('۴','4').replace('۵','5').replace('۶','6').replace('۷','7').replace('۸','8').replace('۹','9').split('/')
            if(parts.size!=3) null else try { val by=parts[0].toInt(); val bm=parts[1].toInt(); val bd=parts[2].toInt(); Triple(v,by,bm*100+bd) } catch(_:Exception){null}
        }.sortedBy{it.third}
        val today=people.filter{it.third==month*100+day}
        root.addView(text("امروز: ${day.toString().padStart(2,'0')}/${month.toString().padStart(2,'0')}  |  تولدهای امروز: ${today.size}",15f).apply{gravity=Gravity.RIGHT})
        val upcoming=people.filter{it.third>=month*100+day}.take(20)+people.filter{it.third<month*100+day}.take(20)
        if(upcoming.isEmpty())root.addView(text("هنوز تاریخ تولدی ثبت نشده است.",14f,muted))
        upcoming.forEach{item->val v=item.first;val isToday=item.third==month*100+day;val age=year-item.second-(if(item.third>month*100+day)1 else 0);root.addView(text("${if(isToday)"🎉 امروز: " else "🎂 "}${v[2]} ${v[3]}  |  ${v[10]}  |  سن: $age",14f).apply{gravity=Gravity.RIGHT;setPadding(dp(8),dp(9),dp(8),dp(9));setBackgroundColor(Color.WHITE)})}
        addAction(root,"بازگشت",::showEmployees);setContentView(root)
    }
    private fun employeeForm(id:Long=0,old:List<String> = emptyList()) {
        val labels=listOf("کد پرسنلی","کد ملی","نام","نام خانوادگی","کد مدرسه","نام مدرسه","سمت","مدرک تحصیلی","رشته تحصیلی","جنسیت","تاریخ تولد شمسی (۱۴۰۵/۰۱/۱۵)","شماره تماس")
        val root=page(if(id==0L)"ثبت کارمند" else "ویرایش کارمند"); val sc=ScrollView(this); val body=LinearLayout(this).apply { orientation=LinearLayout.VERTICAL }
        val inputs=labels.mapIndexed { i,l -> field(l).apply { setText(old.getOrNull(i).orEmpty()); if(i==11) inputType=android.text.InputType.TYPE_CLASS_PHONE; if(i==1||i==0||i==4) inputType=android.text.InputType.TYPE_CLASS_NUMBER; body.addView(this,LinearLayout.LayoutParams(-1,dp(48)).apply { bottomMargin=dp(5) }) } }
        addAction(body,"ذخیره اطلاعات",{ val values=inputs.map{it.text.toString().trim()}; val birthOk=values[10].isBlank()||runCatching{JalaliDate.parse(values[10])}.isSuccess; if(values[2].isBlank()||values[3].isBlank()) Toast.makeText(this,"نام و نام خانوادگی الزامی است",Toast.LENGTH_LONG).show() else if(!birthOk)Toast.makeText(this,"تاریخ تولد شمسی معتبر نیست",Toast.LENGTH_LONG).show() else {db.saveEmployee(values,id);showEmployees()} })
        sc.addView(body); root.addView(sc,LinearLayout.LayoutParams(-1,0,1f)); addAction(root,"بازگشت",::showEmployees); setContentView(root)
    }
    private fun exportContacts() {
        val people=db.employees().filter{it.second[11].isNotBlank()}; if(people.isEmpty()){Toast.makeText(this,"شماره تماسی ثبت نشده است",Toast.LENGTH_LONG).show();return}
        val content=buildString { people.forEach { (_,v)-> append("BEGIN:VCARD\nVERSION:3.0\nFN:${v[2]} ${v[3]}\nTEL;TYPE=CELL:${v[11]}\nNOTE:کد پرسنلی ${v[0]} - ${v[5]}\nEND:VCARD\n") } }
        val i=Intent(Intent.ACTION_CREATE_DOCUMENT).apply{addCategory(Intent.CATEGORY_OPENABLE);type="text/vcard";putExtra(Intent.EXTRA_TITLE,"Teymooryar_Contacts.vcf")}; startActivityForResult(i,43)
        pendingVcf=content
    }
    private var pendingVcf:String?=null
    private fun showReminders() {
        val root=page("یادآورها و هشدارها"); addAction(root,"➕ افزودن یادآور",::reminderForm)
        val sc=ScrollView(this); val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;layoutDirection=View.LAYOUT_DIRECTION_RTL}
        db.reminders().forEach { r -> val id=r[0]; val enabled=r[6]=="1"; val card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(10));setBackgroundColor(Color.WHITE)}
            card.addView(text(r[1],16f).apply{gravity=Gravity.RIGHT}); card.addView(text("${r[3]}  |  ${r[4]}  ${r[5]}\n${r[2]}",13f,muted).apply{gravity=Gravity.RIGHT})
            val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL}; row.addView(button(if(enabled)"توقف" else "فعال‌سازی"){
                db.toggleReminder(id,!enabled)
                if(enabled) cancelReminder(id) else scheduleReminder(id,r[1],r[2],r[3],r[4],r[5],r.getOrNull(7).orEmpty())
                showReminders()
            },LinearLayout.LayoutParams(0,dp(44),1f));row.addView(button("حذف"){db.deleteReminder(id);cancelReminder(id);showReminders()},LinearLayout.LayoutParams(0,dp(44),1f));card.addView(row);box.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)}) }
        sc.addView(box);root.addView(sc,LinearLayout.LayoutParams(-1,0,1f));addAction(root,"بازگشت",::showHome);setContentView(root)
    }
    private fun reminderForm() {
        val root=page("یادآور جدید"); val titleF=field("عنوان یادآور");val desc=field("توضیحات");val date=field("تاریخ شمسی (برای ماهانه/سالیانه/یک‌باره)");val time=field("ساعت (مثلاً 09:30)");val repeat=Spinner(this).apply{adapter=ArrayAdapter(this@MainActivity,android.R.layout.simple_spinner_dropdown_item,listOf("روزانه","هفتگی","ماهانه","سالیانه","یک‌بار"))};val weekdayChecks=listOf("یکشنبه","دوشنبه","سه‌شنبه","چهارشنبه","پنجشنبه","جمعه","شنبه").mapIndexed{i,label->CheckBox(this).apply{text=label;tag=when(i){0->Calendar.SUNDAY;1->Calendar.MONDAY;2->Calendar.TUESDAY;3->Calendar.WEDNESDAY;4->Calendar.THURSDAY;5->Calendar.FRIDAY;else->Calendar.SATURDAY};isChecked=false}}
        listOf(titleF,desc,repeat,date,time).forEach{root.addView(it,LinearLayout.LayoutParams(-1,dp(50)).apply{bottomMargin=dp(6)})};root.addView(text("روزهای هفته (برای یادآور هفتگی)",14f));weekdayChecks.forEach{root.addView(it)}
        addAction(root,"ذخیره و فعال‌سازی",{val t=titleF.text.toString().trim();val tm=time.text.toString().trim();val selected=weekdayChecks.filter{it.isChecked}.joinToString(","){it.tag.toString()};val mode=repeat.selectedItem.toString();val timeParts=tm.split(":");val hour=timeParts.getOrNull(0)?.toIntOrNull();val minute=timeParts.getOrNull(1)?.toIntOrNull();val timeOk=timeParts.size==2&&hour!=null&&minute!=null&&hour in 0..23&&minute in 0..59;val dateOk=if(mode in listOf("ماهانه","سالیانه","یک‌بار"))runCatching{JalaliDate.parse(date.text.toString())}.isSuccess else true;if(t.isBlank()||!timeOk || mode=="هفتگی"&&selected.isBlank() || !dateOk)Toast.makeText(this,"عنوان، ساعت معتبر، تاریخ و روزهای لازم را وارد کنید",Toast.LENGTH_LONG).show() else {val id=db.saveReminder(t,desc.text.toString(),mode,date.text.toString(),tm,selected);scheduleReminder(id.toString(),t,desc.text.toString(),mode,date.text.toString(),tm,selected);showReminders()}})
        addAction(root,"بازگشت",::showReminders);setContentView(root)
    }
    private fun scheduleReminder(id:String,title:String,description:String,repeat:String,date:String,time:String,weekdays:String="") { val i=Intent(this,ReminderReceiver::class.java).putExtra("id",id.toInt()).putExtra("title",title).putExtra("description",description).putExtra("repeat",repeat).putExtra("date",date).putExtra("time",time).putExtra("weekdays",weekdays);ReminderReceiver.schedule(this,i,repeat,date,time,weekdays) }
    private fun timeHasPassed(c:Calendar)=c.timeInMillis<=System.currentTimeMillis()
    private fun cancelReminder(id:String){val pi=PendingIntent.getBroadcast(this,id.toInt(),Intent(this,ReminderReceiver::class.java),PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE);if(pi!=null)(getSystemService(ALARM_SERVICE) as AlarmManager).cancel(pi)}
    private fun showEvents(category:String) {
        val root=page(if(category=="جلسه")"جلسات" else "کلاس‌ها");addAction(root,"➕ ثبت ${category}",{eventForm(category)})
        val sc=ScrollView(this);val box=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL}
        db.events(category).forEach{e->val card=LinearLayout(this).apply{orientation=LinearLayout.VERTICAL;setPadding(dp(12),dp(10),dp(12),dp(10));setBackgroundColor(Color.WHITE)};card.addView(text(e[2],16f).apply{gravity=Gravity.RIGHT});card.addView(text("${e[3]} | ${e[4]} | ${e[5]}\nشرکت‌کنندگان: ${e[6]}\n${e[7]}",13f,muted).apply{gravity=Gravity.RIGHT});card.addView(button("حذف"){db.deleteEvent(e[0]);showEvents(category)});box.addView(card,LinearLayout.LayoutParams(-1,-2).apply{bottomMargin=dp(8)})}
        sc.addView(box);root.addView(sc,LinearLayout.LayoutParams(-1,0,1f));addAction(root,"بازگشت",::showHome);setContentView(root)
    }
    private fun eventForm(category:String) {
        val root=page("ثبت $category");val titleF=field("عنوان");val date=field("تاریخ شمسی (۱۴۰۵/۰۱/۱۵)");val time=field("ساعت");val place=field("محل برگزاری");val people=field("شرکت‌کنندگان / مدرس");val details=field("دستور جلسه یا توضیحات")
        listOf(titleF,date,time,place,people,details).forEach{root.addView(it,LinearLayout.LayoutParams(-1,dp(49)).apply{bottomMargin=dp(5)})}
        addAction(root,"ذخیره",{if(titleF.text.isBlank()||date.text.isBlank())Toast.makeText(this,"عنوان و تاریخ لازم است",Toast.LENGTH_LONG).show() else {db.addEvent(category,titleF.text.toString(),date.text.toString(),time.text.toString(),place.text.toString(),people.text.toString(),details.text.toString());showEvents(category)}});addAction(root,"بازگشت",{showEvents(category)});setContentView(root)
    }
    private fun showTools(){val root=page("ابزارهای کاربردی");addAction(root,"ماشین‌حساب",::calculator);addAction(root,"تبدیل تاریخ شمسی/میلادی",::dateTool);addAction(root,"محاسبه اختلاف دو تاریخ",::dateDifference);addAction(root,"تایمر و کرنومتر",::timerTool);addAction(root,"سازنده نامه اداری",::letterTool);addAction(root,"QR کدساز",::qrTool);addAction(root,"بایگانی اسناد و PDF",::showDocuments);addAction(root,"بازگشت",::showHome);setContentView(root)}
    private fun calculator(){val root=page("ماشین‌حساب");val a=field("عدد اول");val b=field("عدد دوم");a.inputType=8194;b.inputType=8194;val result=text("نتیجه: —",20f).apply{gravity=Gravity.CENTER};root.addView(a);root.addView(b);val row=LinearLayout(this).apply{orientation=LinearLayout.HORIZONTAL};listOf("+","−","×","÷").forEach{op->row.addView(button(op){val x=a.text.toString().toDoubleOrNull();val y=b.text.toString().toDoubleOrNull();result.text=if(x==null||y==null||op=="÷"&&y==0.0)"ورودی نامعتبر است" else "نتیجه: ${when(op){"+"->x+y;"−"->x-y;"×"->x*y;else->x/y}}"},LinearLayout.LayoutParams(0,dp(48),1f))};root.addView(row);root.addView(result);addAction(root,"بازگشت",::showTools);setContentView(root)}
    private fun dateTool(){
        val root=page("تبدیل دقیق تاریخ شمسی و میلادی")
        val jalali=field("تاریخ شمسی؛ نمونه ۱۴۰۵/۰۱/۱۵")
        val greg=field("تاریخ میلادی؛ نمونه ۲۰۲۶/۰۴/۰۴")
        val result=text("تاریخ را وارد کنید و جهت تبدیل را انتخاب کنید",16f).apply{gravity=Gravity.CENTER}
        root.addView(text("شمسی (هجری خورشیدی)",14f));root.addView(jalali)
        addAction(root,"تبدیل شمسی به میلادی"){try{
            val converted=JalaliDate.toGregorian(jalali.text.toString())
            greg.setText(JalaliDate.format(converted))
            result.text="میلادی: ${JalaliDate.format(converted)}\nشمسی تأییدشده: ${JalaliDate.formatPersian(JalaliDate.parse(jalali.text.toString()))}"
        }catch(e:Exception){result.text=e.message?:"تاریخ شمسی نامعتبر است"}}
        root.addView(text("میلادی (Gregorian)",14f));root.addView(greg)
        addAction(root,"تبدیل میلادی به شمسی"){try{
            val converted=JalaliDate.toJalali(greg.text.toString())
            jalali.setText(JalaliDate.format(converted))
            result.text="شمسی: ${JalaliDate.formatPersian(converted)}\nمیلادی تأییدشده: ${JalaliDate.format(greg.text.toString().let { JalaliDate.toJalali(it) }.let { JalaliDate.toGregorian(JalaliDate.format(it)) })}"
        }catch(e:Exception){result.text=e.message?:"تاریخ میلادی نامعتبر است"}}
        root.addView(result);addAction(root,"پاک کردن تاریخ‌ها"){jalali.setText("");greg.setText("");result.text="تاریخ را وارد کنید و جهت تبدیل را انتخاب کنید"}
        addAction(root,"بازگشت",::showTools);setContentView(root)
    }
    private fun dateDifference() {
        val root = page("اختلاف تاریخ‌ها")
        val a = field("تاریخ اول (YYYY/MM/DD)")
        val b = field("تاریخ دوم (YYYY/MM/DD)")
        root.addView(a); root.addView(b)
        val out = text("اختلاف: —", 18f).apply { gravity = Gravity.CENTER }
        addAction(root, "محاسبه") {
            try {
                val g1=JalaliDate.toGregorian(a.text.toString()); val g2=JalaliDate.toGregorian(b.text.toString())
                val d1=java.time.LocalDate.of(g1.year,g1.month,g1.day)
                val d2=java.time.LocalDate.of(g2.year,g2.month,g2.day)
                out.text = "اختلاف روزها: ${kotlin.math.abs(java.time.temporal.ChronoUnit.DAYS.between(d1,d2))}"
            } catch (_: Exception) { out.text = "تاریخ‌ها را به شکل سال/ماه/روز وارد کنید" }
        }
        root.addView(out); addAction(root,"بازگشت",::showTools); setContentView(root)
    }
    private fun timerTool(){val root=page("تایمر و کرنومتر");val minutes=field("دقیقه");val seconds=field("ثانیه");minutes.inputType=2;seconds.inputType=2;val display=text("00:00",30f).apply{gravity=Gravity.CENTER};root.addView(minutes);root.addView(seconds);root.addView(display);addAction(root,"شروع تایمر"){val total=(minutes.text.toString().toLongOrNull()?:0)*60000+(seconds.text.toString().toLongOrNull()?:0)*1000;if(total<=0){display.text="زمان معتبر وارد کنید"}else{timer?.cancel();timer=object:CountDownTimer(total,1000){override fun onTick(ms:Long){display.text="%02d:%02d".format(ms/60000,(ms/1000)%60)};override fun onFinish(){display.text="زمان تمام شد!";ReminderReceiver.notify(this@MainActivity,765432,"⏰ تایمر تیموریار","زمان تعیین‌شده به پایان رسید.")}}.start()}};addAction(root,"توقف تایمر"){timer?.cancel()};addAction(root,"کرنومتر شروع/توقف"){if(!stopwatchRunning){stopwatchBase=SystemClock.elapsedRealtime()-stopwatchBase;stopwatchRunning=true;display.text="کرنومتر فعال شد"}else{stopwatchBase=SystemClock.elapsedRealtime()-stopwatchBase;stopwatchRunning=false;display.text="%02d:%02d".format(stopwatchBase/60000,(stopwatchBase/1000)%60)}};addAction(root,"بازنشانی"){timer?.cancel();stopwatchBase=0;stopwatchRunning=false;display.text="00:00"};addAction(root,"بازگشت",::showTools);setContentView(root)}
    private fun qrTool(){val root=page("ساخت QR کد");val input=EditText(this).apply{hint="متن، شماره تماس یا آدرس";minLines=3;gravity=Gravity.TOP or Gravity.RIGHT};val preview=ImageView(this).apply{adjustViewBounds=true;scaleType=ImageView.ScaleType.FIT_CENTER};root.addView(input);addAction(root,"ساخت QR"){try{val matrix=MultiFormatWriter().encode(input.text.toString(),BarcodeFormat.QR_CODE,640,640);val bmp=Bitmap.createBitmap(640,640,Bitmap.Config.ARGB_8888);for(y in 0 until 640)for(x in 0 until 640)bmp.setPixel(x,y,if(matrix[x,y])Color.BLACK else Color.WHITE);preview.setImageBitmap(bmp)}catch(e:Exception){Toast.makeText(this,"متن را وارد کنید",Toast.LENGTH_LONG).show()}};root.addView(preview,LinearLayout.LayoutParams(-1,dp(320)));addAction(root,"بازگشت",::showTools);setContentView(root)}
    private fun letterTool(){val root=page("سازنده نامه اداری");val to=field("گیرنده");val subject=field("موضوع");val body=EditText(this).apply{hint="متن نامه";minLines=5;gravity=Gravity.TOP or Gravity.RIGHT};root.addView(to);root.addView(subject);root.addView(body);addAction(root,"ساخت و اشتراک نامه",{val content="گیرنده: ${to.text}\nموضوع: ${subject.text}\n\n${body.text}";startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT,content),"اشتراک نامه"))});addAction(root,"بازگشت",::showTools);setContentView(root)}
    private fun showNotes(){val root=page("دفتر یادداشت");val t=field("عنوان یادداشت");val b=EditText(this).apply{hint="متن یادداشت";minLines=3;gravity=Gravity.TOP or Gravity.RIGHT};root.addView(t);root.addView(b);addAction(root,"ذخیره یادداشت",{if(t.text.isNotBlank()){db.addNote(t.text.toString(),b.text.toString());showNotes()}});db.notes().forEach{(title,body)->root.addView(text("$title\n$body",14f).apply{setPadding(dp(8),dp(8),dp(8),dp(8));gravity=Gravity.RIGHT;setBackgroundColor(Color.WHITE)})};addAction(root,"بازگشت",::showHome);setContentView(root)}
    private fun todayBirthdayCount(): Int {
        val now = android.icu.util.PersianCalendar()
        val key = (now.get(android.icu.util.Calendar.MONTH)+1)*100 + now.get(android.icu.util.Calendar.DAY_OF_MONTH)
        return db.employees().count { (_,v) ->
            val p = v[10].map { c -> if (c in '۰'..'۹') ('0'.code+c.code-'۰'.code).toChar() else c }.joinToString("").split('/')
            p.size == 3 && p[1].toIntOrNull()?.let { m -> p[2].toIntOrNull()?.let { d -> m*100+d==key } } == true
        }
    }
    private fun showReport(){val root=page("گزارش مدیریتی");val tx=db.all();val employees=db.employees();val ev=db.events();val received=tx.filter{it.kind=="دریافت"}.sumOf{it.amount};val paid=tx.filter{it.kind=="پرداخت"}.sumOf{it.amount};root.addView(text("تعداد کارکنان: ${employees.size}\nتولدهای امروز: ${todayBirthdayCount()}\nتعداد تراکنش‌ها: ${tx.size}\nمجموع دریافت: $received\nمجموع پرداخت: $paid\nمانده آخرین تراکنش: ${tx.firstOrNull()?.balance?:0}\nتعداد جلسات و کلاس‌ها: ${ev.size}\nتعداد یادآورها: ${db.reminders().size}",16f).apply{gravity=Gravity.RIGHT;setPadding(dp(8),dp(12),dp(8),dp(12))});addAction(root,"بازگشت",::showHome);setContentView(root)}

}
