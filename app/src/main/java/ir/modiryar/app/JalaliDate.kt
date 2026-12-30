package ir.modiryar.app

import android.icu.util.GregorianCalendar
import android.icu.util.PersianCalendar
import android.icu.util.TimeZone

/**
 * Strict, bidirectional Solar Hijri (Persian/Jalali) <-> Gregorian date conversion.
 * Uses Android ICU's PersianCalendar, available on the project's minimum API (28).
 * All date-only calculations are anchored at noon in Tehran to avoid DST-midnight edges.
 */
object JalaliDate {
    data class Parts(val year: Int, val month: Int, val day: Int)

    private val tehran: TimeZone by lazy { TimeZone.getTimeZone("Asia/Tehran") }

    private fun asciiDigits(value: String): String = buildString(value.length) {
        value.forEach { c ->
            append(when (c) {
                in '\u06F0'..'\u06F9' -> ('0'.code + c.code - '\u06F0'.code).toChar()
                in '\u0660'..'\u0669' -> ('0'.code + c.code - '\u0660'.code).toChar()
                else -> c
            })
        }
    }

    private fun parseParts(value: String, calendarName: String): Parts {
        val normalized = asciiDigits(value.trim()).replace('-', '/').replace('.', '/')
        val match = Regex("^(\\d{1,4})/(\\d{1,2})/(\\d{1,2})$").matchEntire(normalized)
            ?: throw IllegalArgumentException("تاریخ را به شکل سال/ماه/روز وارد کنید")
        val y = match.groupValues[1].toIntOrNull()
            ?: throw IllegalArgumentException("سال $calendarName نامعتبر است")
        val m = match.groupValues[2].toIntOrNull()
            ?: throw IllegalArgumentException("ماه $calendarName نامعتبر است")
        val d = match.groupValues[3].toIntOrNull()
            ?: throw IllegalArgumentException("روز $calendarName نامعتبر است")
        return Parts(y, m, d)
    }

    /** Parse and strictly validate a Solar Hijri date. */
    fun parse(value: String): Parts {
        val p = parseParts(value, "شمسی")
        require(p.year in 1..9999 && p.month in 1..12 && p.day in 1..31) {
            "تاریخ شمسی خارج از محدوده معتبر است"
        }
        val cal = PersianCalendar(tehran).apply {
            isLenient = false
            clear()
            set(PersianCalendar.YEAR, p.year)
            set(PersianCalendar.MONTH, p.month - 1)
            set(PersianCalendar.DAY_OF_MONTH, p.day)
            set(PersianCalendar.HOUR_OF_DAY, 12)
            set(PersianCalendar.MINUTE, 0)
            set(PersianCalendar.SECOND, 0)
            set(PersianCalendar.MILLISECOND, 0)
        }
        // Force ICU to validate month length and leap-year day 30/31 without rollover.
        try {
            cal.timeInMillis
        } catch (_: Exception) {
            throw IllegalArgumentException("این روز در ماه شمسی واردشده وجود ندارد")
        }
        val checked = Parts(
            cal.get(PersianCalendar.YEAR),
            cal.get(PersianCalendar.MONTH) + 1,
            cal.get(PersianCalendar.DAY_OF_MONTH)
        )
        require(checked == p) { "تاریخ شمسی نامعتبر است" }
        return checked
    }

    /** Convert a strictly valid Solar Hijri date to Gregorian. */
    fun toGregorian(value: String): Parts {
        val p = parse(value)
        val persian = PersianCalendar(tehran).apply {
            isLenient = false
            clear()
            set(PersianCalendar.YEAR, p.year)
            set(PersianCalendar.MONTH, p.month - 1)
            set(PersianCalendar.DAY_OF_MONTH, p.day)
            set(PersianCalendar.HOUR_OF_DAY, 12)
        }
        val gregorian = GregorianCalendar(tehran).apply {
            isLenient = false
            timeInMillis = persian.timeInMillis
        }
        return Parts(
            gregorian.get(GregorianCalendar.YEAR),
            gregorian.get(Gregorian.MONTH) + 1,
            gregorian.get(Gregorian.DAY_OF_MONTH)
        )
    }

    /** Convert a strictly valid Gregorian date to Solar Hijri. */
    fun toJalali(value: String): Parts {
        val p = parseParts(value, "میلادی")
        require(p.year in 1..9999 && p.month in 1..12 && p.day in 1..31) {
            "تاریخ میلادی خارج از محدوده معتبر است"
        }
        val gregorian = GregorianCalendar(tehran).apply {
            isLenient = false
            clear()
            set(GregorianCalendar.YEAR, p.year)
            set(GregorianCalendar.MONTH, p.month - 1)
            set(GregorianCalendar.DAY_OF_MONTH, p.day)
            set(GregorianCalendar.HOUR_OF_DAY, 12)
            set(GregorianCalendar.MINUTE, 0)
            set(GregorianCalendar.SECOND, 0)
            set(GregorianCalendar.MILLISECOND, 0)
        }
        try {
            gregorian.timeInMillis
        } catch (_: Exception) {
            throw IllegalArgumentException("تاریخ میلادی واردشده وجود ندارد")
        }
        val checked = Parts(
            gregorian.get(GregorianCalendar.YEAR),
            gregorian.get(GregorianCalendar.MONTH) + 1,
            gregorian.get(GregorianCalendar.DAY_OF_MONTH)
        )
        require(checked == p) { "تاریخ میلادی نامعتبر است" }
        val persian = PersianCalendar(tehran).apply { timeInMillis = gregorian.timeInMillis }
        val result = Parts(
            persian.get(PersianCalendar.YEAR),
            persian.get(PersianCalendar.MONTH) + 1,
            persian.get(PersianCalendar.DAY_OF_MONTH)
        )
        val roundTrip = GregorianCalendar(tehran).apply {
            isLenient = false
            timeInMillis = persian.timeInMillis
        }
        require(
            roundTrip.get(GregorianCalendar.YEAR) == p.year &&
            roundTrip.get(GregorianCalendar.MONTH) + 1 == p.month &&
            roundTrip.get(GregorianCalendar.DAY_OF_MONTH) == p.day
        ) { "تبدیل تاریخ میلادی با بازگشت دقیق مطابقت ندارد" }
        return result
    }

    /** Stable machine/storage format using ASCII digits: yyyy/MM/dd. */
    fun format(parts: Parts): String = "%04d/%02d/%02d".format(parts.year, parts.month, parts.day)

    /** Persian-digit display format: ۱۴۰۵/۰۱/۱۵. */
    fun formatPersian(parts: Parts): String = format(parts).map { c ->
        if (c in '0'..'9') ('\u06F0'.code + c.code - '0'.code).toChar() else c
    }.joinToString("")

    fun today(): Parts {
        val cal = PersianCalendar(tehran)
        return Parts(
            cal.get(PersianCalendar.YEAR),
            cal.get(PersianCalendar.MONTH) + 1,
            cal.get(PersianCalendar.DAY_OF_MONTH)
        )
    }
}
