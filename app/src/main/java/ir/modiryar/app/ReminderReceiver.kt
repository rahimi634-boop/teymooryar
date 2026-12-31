if (repeat == "ماهانه") {
                            persian.add(IcuCalendar.MONTH, 1)
                        } else {
                            persian.add(IcuCalendar.YEAR, 1)
                        }
                        setClampedAnchorDay()
                    }

                    persian.timeInMillis
                }

                "یک‌بار" -> {
                    val target = runCatching {
                        JalaliDate.toGregorian(date)
                    }.getOrNull() ?: return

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
