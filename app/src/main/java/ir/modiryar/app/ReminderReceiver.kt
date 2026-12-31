package ir.modiryar.app

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import java.util.Calendar
import java.util.Locale

private const val TEHRAN_ZONE = "Asia/Tehran"

/** Recreates all scheduled alerts after reboot, app replacement, or clock/time-zone changes. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_MY_PACKAGE_REPLACED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED -> ReminderReceiver.rescheduleAll(context)
        }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == ACTION_BIRTHDAY) {
            notifyBirthdays(context)
            scheduleBirthday(context)
            return
        }

        val id = intent.getIntExtra("id", -1)
        if (id < 0) return
        val db = FinanceDb(context)
        // Always use the current database record, not possibly stale PendingIntent extras.
        val saved = db.reminders().firstOrNull { it[0] == id.toString() } ?: return
        if (saved[6] != "1") return

        val title = saved[1].ifBlank { "یادآور تیموریار" }
        val description = saved[2].ifBlank { "زمان یادآور فرا رسیده است." }
        val repeat = saved[3]
        val date = saved[4]
        val time = saved[5]
        val weekdays = saved.getOrNull(7).orEmpty()

        notify(context, id, title, description)
        if (repeat == "یک‌بار") {
            db.toggleReminder(id.toString(), false)
        } else {
            val next = reminderIntent(context, id, title, description, repeat, date, time, weekdays)
            schedule(context, next, repeat, date, time, weekdays, advance = true)
        }
    }

    companion object {
        const val ACTION_BIRTHDAY = "ir.modiryar.BIRTHDAY_CHECK"

        fun notify(context: Context, id: Int, title: String, description: String) {
            val open = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = if (Build.VERSION.SDK_INT >= 26) {
                Notification.Builder(context, "modiryar_alerts")
            } else {
                @Suppress("DEPRECATION") Notification.Builder(context)
            }
            val notification = builder
                .setSmallIcon(android.R.drawable.ic_dialog_info)
                .setContentTitle(title)
                .setContentText(description)
                .setStyle(Notification.BigTextStyle().bigText(description))
                .setContentIntent(open)
                .setAutoCancel(true)
                .build()
            (context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager)
                .notify(id, notification)
        }

        private fun notifyBirthdays(context: Context) {
            val today = JalaliDate.today()
            FinanceDb(context).employees().forEach { (employeeId, values) ->
                val birth = runCatching { JalaliDate.parse(values[10]) }.getOrNull() ?: return@forEach
                if (birth.month != today.month || birth.day != today.day) return@forEach
                val age = today.year - birth.year - if (
                    today.month < birth.month || (today.month == birth.month && today.day < birth.day)
                ) 1 else 0
                val fullName = listOf(values[2], values[3]).filter { it.isNotBlank() }.joinToString(" ")
                val message = "🎂 تولد ${age.coerceAtLeast(0)} سالگی ${fullName} مبارک! برایتان سلامتی، شادی و موفقیت آرزو داریم."
                notify(
                    context,
                    BIRTHDAY_NOTIFICATION_BASE + (employeeId.toInt() and 0x7fff),
                    "🎂 تولد ${fullName} مبارک",
                    message
                )
            }
        }

        fun scheduleBirthday(context: Context) {
            val now = Calendar.getInstance(java.util.TimeZone.getTimeZone(TEHRAN_ZONE), Locale.ROOT)
            val next = (now.clone() as Calendar).apply {
                set(Calendar.HOUR_OF_DAY, 9)
                set(Calendar.MINUTE, 0)
                set(Calendar.SECOND, 0)
                set(Calendar.MILLISECOND, 0)
                if (timeInMillis <= now.timeInMillis) add(Calendar.DAY_OF_YEAR, 1)
            }
            val intent = Intent(context, ReminderReceiver::class.java).setAction(ACTION_BIRTHDAY)
            val pending = PendingIntent.getBroadcast(
                context, BIRTHDAY_ALARM_REQUEST, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(context, next.timeInMillis, pending)
        }

        fun rescheduleAll(context: Context) {
            val db = FinanceDb(context)
            db.reminders().filter { it[6] == "1" }.forEach { row ->
                val id = row[0].toIntOrNull() ?: return@forEach
                val intent = reminderIntent(
                    context, id, row[1], row[2], row[3], row[4], row[5],
                    row.getOrNull(7).orEmpty()
                )
                schedule(context, intent, row[3], row[4], row[5], row.getOrNull(7).orEmpty())
            }
            scheduleBirthday(context)
        }

        private fun reminderIntent(
            context: Context, id: Int, title: String, description: String,
            repeat: String, date: String, time: String, weekdays: String
        ) = Intent(context, ReminderReceiver::class.java)
            .putExtra("id", id)
            .putExtra("title", title)
            .putExtra("description", description)
            .putExtra("repeat", repeat)
            .putExtra("date", date)
            .putExtra("time", time)
            .putExtra("weekdays", weekdays)

        private fun setAlarm(context: Context, triggerAt: Long, pending: PendingIntent) {
            val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
            try {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                } else {
                    alarmManager.setExact(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                }
            } catch (_: SecurityException) {
                // Fallback keeps alerts functional if exact-alarm access is restricted by Android.
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                    alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                } else {
                    alarmManager.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
                }
            }
        }

        /** Schedules one next occurrence; the receiver schedules the following occurrence after firing. */
        fun schedule(
            context: Context,
            source: Intent,
            repeat: String,
            date: String,
            time: String,
            weekdays: String,
            advance: Boolean = false
        ) {
            val timeParts = time.trim().split(":")
            if (timeParts.size != 2) return
            val hour = timeParts[0].toIntOrNull()?.takeIf { it in 0..23 } ?: return
            val minute = timeParts[1].toIntOrNull()?.takeIf { it in 0..59 } ?: return

            val zone = java.util.TimeZone.getTimeZone(TEHRAN_ZONE)
            val now = System.currentTimeMillis()
            val nextMillis: Long = when (repeat) {
                "روزانه" -> {
                    val candidate = Calendar.getInstance(zone, Locale.ROOT).apply {
                        set(Calendar.HOUR_OF_DAY, hour)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                        if (advance || timeInMillis <= now) add(Calendar.DAY_OF_YEAR, 1)
                    }
                    candidate.timeInMillis
                }
                "هفتگی" -> {
                    val selectedDays = weekdays.split(",").mapNotNull { it.trim().toIntOrNull() }
                        .filter { it in Calendar.SUNDAY..Calendar.SATURDAY }.toSet()
                    if (selectedDays.isEmpty()) return
                    val base = Calendar.getInstance(zone, Locale.ROOT).apply {
                        set(Calendar.HOUR_OF_DAY, hour)
                        set(Calendar.MINUTE, minute)
                        set(Calendar.SECOND, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    var found: Long? = null
                    for (offset in 0..7) {
                        val candidate = (base.clone() as Calendar).apply {
                            add(Calendar.DAY_OF_YEAR, offset)
                        }
                        if (candidate.get(Calendar.DAY_OF_WEEK) in selectedDays &&
                            candidate.timeInMillis > now
                        ) {
                            found = candidate.timeInMillis
                            break
                        }
                    }
                    found ?: return
                }
                "ماهانه", "سالیانه" -> {
                    val anchor = runCatching { JalaliDate.parse(date) }.getOrNull() ?: return
                    // ICU selects the Persian calendar from the locale; Android has no
                    // android.icu.util.PersianCalendar class.
                    val persian = android.icu.util.Calendar.getInstance(
                        android.icu.util.TimeZone.getTimeZone(TEHRAN_ZONE),
                        Locale.forLanguageTag("fa-IR-u-ca-persian")
                    ).apply {
                        clear()
                        set(android.icu.util.Calendar.YEAR, anchor.year)
                        set(android.icu.util.Calendar.MONTH, anchor.month - 1)
                        set(android.icu.util.Calendar.DAY_OF_MONTH, 1)
                        set(android.icu.util.Calendar.HOUR_OF_DAY, hour)
                        set(android.icu.util.Calendar.MINUTE, minute)
                        set(android.icu.util.Calendar.SECOND, 0)
                        set(android.icu.util.Calendar.MILLISECOND, 0)
                    }

                    fun setClampedAnchorDay() {
                        val lastDay = persian.getActualMaximum(
                            android.icu.util.Calendar.DAY_OF_MONTH
                        )
                        persian.set(
                            android.icu.util.Calendar.DAY_OF_MONTH,
                            anchor.day.coerceAtMost(lastDay)
                        )
                    }

                    setClampedAnchorDay()
                    if (advance || persian.timeInMillis <= now) {
                        persian.set(android.icu.util.Calendar.DAY_OF_MONTH, 1)
                        if (repeat == "ماهانه") {
                            persian.add(android.icu.util.Calendar.MONTH, 1)
                        } else {
                            persian.add(android.icu.util.Calendar.YEAR, 1)
                        }
                        setClampedAnchorDay()
                    }

                    // Guard against malformed calendar data or unexpected ICU behavior.
                    val maxAdvances = if (repeat == "ماهانه") 2400 else 500
                    var advances = 0
                    while (persian.timeInMillis <= now && advances < maxAdvances) {
                        persian.set(android.icu.util.Calendar.DAY_OF_MONTH, 1)
                        if (repeat == "ماهانه") {
                            persian.add(android.icu.util.Calendar.MONTH, 1)
                        } else {
                            persian.add(android.icu.util.Calendar.YEAR, 1)
                        }
                        setClampedAnchorDay()
                        advances++
                    }
                    if (persian.timeInMillis <= now) return
                    persian.timeInMillis
                }
                "یک‌بار" -> {
                    val target = runCatching { JalaliDate.toGregorian(date) }.getOrNull() ?: return
                    val candidate = Calendar.getInstance(zone, Locale.ROOT).apply {
                        clear()
                        set(target.year, target.month - 1, target.day, hour, minute, 0)
                        set(Calendar.MILLISECOND, 0)
                    }
                    if (candidate.timeInMillis <= now) return
                    candidate.timeInMillis
                }
                else -> return
            }

            val id = source.getIntExtra("id", -1)
            if (id < 0) return
            val pending = PendingIntent.getBroadcast(
                context, id, source,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            setAlarm(context, nextMillis, pending)
        }

        private const val BIRTHDAY_ALARM_REQUEST = 799999
        private const val BIRTHDAY_NOTIFICATION_BASE = 800000
    }
}
