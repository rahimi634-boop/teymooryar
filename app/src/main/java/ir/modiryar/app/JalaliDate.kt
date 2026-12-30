package ir.modiryar.app

import android.icu.util.Calendar
import android.icu.util.TimeZone
import java.util.GregorianCalendar
import java.util.Locale

object JalaliDate {

    data class Parts(
        val year: Int,
        val month: Int,
        val day: Int
    )

    private const val TEHRAN_ZONE = "Asia/Tehran"

    private val tehran: java.util.TimeZone =
        java.util.TimeZone.getTimeZone(TEHRAN_ZONE)

    private fun newPersianCalendar(): Calendar {
        return Calendar.getInstance(
            TimeZone.getTimeZone(TEHRAN_ZONE),
            Locale.forLanguageTag("fa-IR-u-ca-persian")
        ).apply {
            isLenient = false
        }
    }

    private fun parseParts(value: String, calendarName: String): Parts {
        val normalized = value.trim()
            .map { c ->
                when (c) {
                    in '\u06F0'..'\u06F9' ->
                        ('0'.code + c.code - '\u06F0'.code).toChar()
                    in '\u0660'..'\u0669' ->
                        ('0'.code + c.code - '\u0660'.code).toChar()
                    else -> c
                }
            }
            .joinToString("")

        val match = Regex(
            """^(\d{1,4})[/.-](\d{1,2})[/.-](\d{1,2})$"""
        ).matchEntire(normalized)
            ?: throw IllegalArgumentException(
                "فرمت تاریخ $calendarName صحیح نیست"
            )

        return Parts(
            match.groupValues[1].toInt(),
            match.groupValues[2].toInt(),
            match.groupValues[3].toInt()
        )
    }

    /** Parse and validate Jalali date. */
    fun parse(value: String): Parts {
        val p = parseParts(value, "شمسی")

        require(
            p.year in 1..9999 &&
            p.month in 1..12 &&
            p.day in 1..31
        ) {
            "تاریخ شمسی خارج از محدوده معتبر است"
        }

        val cal = newPersianCalendar().apply {
            clear()
            set(Calendar.YEAR, p.year)
            set(Calendar.MONTH, p.month - 1)
            set(Calendar.DAY_OF_MONTH, p.day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        try {
            cal.timeInMillis
        } catch (_: Exception) {
            throw IllegalArgumentException("تاریخ شمسی وجود ندارد")
        }

        val checked = Parts(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )

        require(checked == p) {
            "تاریخ شمسی نامعتبر است"
        }

        return checked
    }

    /** Convert Jalali date to Gregorian. */
    fun toGregorian(value: String): Parts {
        val p = parse(value)

        val persian = newPersianCalendar().apply {
            clear()
            set(Calendar.YEAR, p.year)
            set(Calendar.MONTH, p.month - 1)
            set(Calendar.DAY_OF_MONTH, p.day)
            set(Calendar.HOUR_OF_DAY, 12)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val gregorian = GregorianCalendar(tehran).apply {
            isLenient = false
            timeInMillis = persian.timeInMillis
        }

        return Parts(
            gregorian.get(GregorianCalendar.YEAR),
            gregorian.get(GregorianCalendar.MONTH) + 1,
            gregorian.get(GregorianCalendar.DAY_OF_MONTH)
        )
    }

    /** Convert Gregorian date to Jalali. */
    fun toJalali(value: String): Parts {
        val p = parseParts(value, "میلادی")

        require(
            p.year in 1..9999 &&
            p.month in 1..12 &&
            p.day in 1..31
        ) {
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
            throw IllegalArgumentException(
                "تاریخ میلادی واردشده وجود ندارد"
            )
        }

        val checked = Parts(
            gregorian.get(GregorianCalendar.YEAR),
            gregorian.get(GregorianCalendar.MONTH) + 1,
            gregorian.get(GregorianCalendar.DAY_OF_MONTH)
        )

        require(checked == p) {
            "تاریخ میلادی نامعتبر است"
        }

        val persian = newPersianCalendar().apply {
            timeInMillis = gregorian.timeInMillis
        }

        val result = Parts(
            persian.get(Calendar.YEAR),
            persian.get(Calendar.MONTH) + 1,
            persian.get(Calendar.DAY_OF_MONTH)
        )

        val roundTrip = GregorianCalendar(tehran).apply {
            isLenient = false
            timeInMillis = persian.timeInMillis
        }

        require(
            roundTrip.get(GregorianCalendar.YEAR) == p.year &&
            roundTrip.get(GregorianCalendar.MONTH) + 1 == p.month &&
            roundTrip.get(GregorianCalendar.DAY_OF_MONTH) == p.day
        ) {
            "تبدیل تاریخ میلادی با بازگشت دقیق مطابقت ندارد"
        }

        return result
    }

    /** Storage format: yyyy/MM/dd */
    fun format(parts: Parts): String =
        "%04d/%02d/%02d".format(
            Locale.ROOT,
            parts.year,
            parts.month,
            parts.day
        )

    /** Persian digit display format. */
    fun formatPersian(parts: Parts): String =
        format(parts).map { c ->
            if (c in '0'..'9') {
                ('\u06F0'.code + c.code - '0'.code).toChar()
            } else {
                c
            }
        }.joinToString("")

    /** Today's Jalali date in Tehran. */
    fun today(): Parts {
        val cal = newPersianCalendar()

        return Parts(
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
    }
}
