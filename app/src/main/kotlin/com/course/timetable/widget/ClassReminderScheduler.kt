package com.course.timetable.widget

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import com.course.timetable.MainActivity
import com.course.timetable.R
import java.util.Calendar

/**
 * 课程开始前 15 分钟的上课提醒：
 * 使用 AlarmManager 在下一节课提醒时间点触发广播，广播中发送通知并继续安排下一节。
 */
object ClassReminderScheduler {
    private const val ACTION_CLASS_REMINDER = "com.course.timetable.action.CLASS_REMINDER"
    private const val REQ_ALARM = 9301
    private const val CHANNEL_ID = "class_reminder"
    private const val NOTIFICATION_BASE_ID = 8800
    private const val REMIND_BEFORE_MINUTES = 15
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val TIME_REGEX = Regex("^(\\d{1,2}):(\\d{2})$")

    private class Reminder(
        val name: String,
        val range: String,
        val room: String,
        val triggerAt: Long
    )

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return
        if (manager.getNotificationChannel(CHANNEL_ID) != null) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            "上课提醒",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "课程开始前 15 分钟提醒，避免迟到"
            enableVibration(true)
        }
        manager.createNotificationChannel(channel)
    }

    /** 计算并安排下一次上课提醒（课程开始前 15 分钟） */
    fun scheduleNext(context: Context) {
        val app = context.applicationContext
        ensureChannel(app)
        val alarmManager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return

        val snapshot = WidgetStore.load(app)
        val group = snapshot?.let { findNextGroup(app, it) }
        val intent = Intent(app, ClassReminderReceiver::class.java).setAction(ACTION_CLASS_REMINDER)
        val pending = PendingIntent.getBroadcast(
            app,
            REQ_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        if (group.isNullOrEmpty()) {
            alarmManager.cancel(pending)
            return
        }

        intent.putExtra("names", group.map { it.name }.toTypedArray())
        intent.putExtra("ranges", group.map { it.range }.toTypedArray())
        intent.putExtra("rooms", group.map { it.room }.toTypedArray())
        val updated = PendingIntent.getBroadcast(
            app,
            REQ_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = group.minOf { it.triggerAt }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S && alarmManager.canScheduleExactAlarms()) {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, updated)
            } else {
                alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, updated)
            }
        } catch (e: SecurityException) {
            alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, updated)
        }
    }

    fun notifyAll(context: Context, names: Array<String>, ranges: Array<String>, rooms: Array<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager ?: return

        val openApp = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                    Intent.FLAG_ACTIVITY_CLEAR_TOP or
                    Intent.FLAG_ACTIVITY_SINGLE_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        for (i in names.indices) {
            val name = names.getOrNull(i)?.takeIf { it.isNotBlank() } ?: continue
            val range = ranges.getOrNull(i)?.takeIf { it.isNotBlank() } ?: continue
            val room = rooms.getOrNull(i)?.takeIf { it.isNotBlank() } ?: "待定"
            val message = "请留意你的“$name”将于“$range”在“$room”上课，避免迟到"

            @Suppress("DEPRECATION")
            val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                Notification.Builder(context, CHANNEL_ID)
            } else {
                Notification.Builder(context).setPriority(Notification.PRIORITY_HIGH)
                    .setDefaults(Notification.DEFAULT_ALL)
            }
            builder.setSmallIcon(R.drawable.ic_notify_course)
                .setContentTitle("上课提醒")
                .setContentText(message)
                .setStyle(Notification.BigTextStyle().bigText(message))
                .setAutoCancel(true)
                .setContentIntent(openApp)
                .setCategory(Notification.CATEGORY_REMINDER)

            try {
                manager.notify(NOTIFICATION_BASE_ID + i, builder.build())
            } catch (e: SecurityException) {
                // 未授予通知权限时忽略
            }
        }
    }

    /**
     * 找到最近一次未来的上课提醒；同一天同一提醒时刻的多门课合并为一组。
     */
    private fun findNextGroup(context: Context, snapshot: WidgetSnapshot): List<Reminder>? {
        val cal = Calendar.getInstance()
        val now = cal.timeInMillis
        val today = startOfDay(cal)
        val termStart = parseDate(snapshot.termStart)
        val termMonday = termStart?.let { mondayOf(it) }
        val defaultTimes = WidgetStore.defaultSectionTimes()
        val found = ArrayList<Reminder>()

        // 向后覆盖到学期结束（含尚未开学 / 寒暑假），找到最近一节有提醒的课
        val searchDays = (snapshot.totalWeeks.coerceIn(1, 30) * 7 + 7).coerceAtMost(220)
        for (offset in 0..searchDays) {
            val dayCal = (today.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, offset) }
            val dayIndex = mondayIndex(dayCal)

            val week: Int
            if (termMonday != null) {
                val diffDays = Math.floorDiv(dayCal.timeInMillis - termMonday.timeInMillis, DAY_MS)
                if (diffDays < 0) continue
                val rawWeek = (diffDays / 7).toInt() + 1
                if (rawWeek > snapshot.totalWeeks.coerceAtLeast(1)) continue
                week = rawWeek
            } else {
                week = 1
            }

            for (course in snapshot.courses) {
                if (course.day != dayIndex) continue
                if (!isActive(course, week)) continue
                if (course.name.isBlank()) continue

                val startTime = sectionStart(snapshot, defaultTimes, course.start) ?: continue
                val startMinutes = parseMinutes(startTime) ?: continue
                val triggerMinutes = startMinutes - REMIND_BEFORE_MINUTES
                if (triggerMinutes < 0) continue

                val endTime = sectionEnd(snapshot, defaultTimes, course.end)
                    ?: formatMinutes(startMinutes + 45)
                val range = "$startTime-$endTime"
                val room = course.room.ifBlank { "待定" }

                val triggerCal = (dayCal.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, triggerMinutes / 60)
                    set(Calendar.MINUTE, triggerMinutes % 60)
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }
                val triggerAt = triggerCal.timeInMillis
                if (triggerAt <= now + 1000L) continue
                found.add(Reminder(course.name, range, room, triggerAt))
            }
            if (found.isNotEmpty()) break
        }

        if (found.isEmpty()) return null
        val earliest = found.minOf { it.triggerAt }
        return found.filter { it.triggerAt - earliest <= 60_000L }
    }

    private fun sectionStart(
        snapshot: WidgetSnapshot,
        defaults: List<WidgetSectionTime>,
        section: Int
    ): String? {
        val t = snapshot.sectionTimes.getOrNull(section - 1) ?: defaults.getOrNull(section - 1)
        return t?.start?.takeIf { parseMinutes(it) != null }
    }

    private fun sectionEnd(
        snapshot: WidgetSnapshot,
        defaults: List<WidgetSectionTime>,
        section: Int
    ): String? {
        val t = snapshot.sectionTimes.getOrNull(section - 1) ?: defaults.getOrNull(section - 1)
        return t?.end?.takeIf { parseMinutes(it) != null }
    }

    private fun parseMinutes(text: String?): Int? {
        val match = TIME_REGEX.find((text ?: "").trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    private fun formatMinutes(minutes: Int): String {
        val clamped = minutes.coerceIn(0, 23 * 60 + 59)
        return String.format("%02d:%02d", clamped / 60, clamped % 60)
    }

    private fun isActive(course: WidgetCourse, week: Int): Boolean {
        val weeks = course.weeks
        return weeks == null || weeks.isEmpty() || weeks.contains(week)
    }

    private fun mondayIndex(cal: Calendar): Int = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1

    private fun parseDate(text: String): Calendar? {
        val parts = text.split("-").mapNotNull { it.toIntOrNull() }
        if (parts.size < 3) return null
        return Calendar.getInstance().apply {
            clear()
            set(parts[0], parts[1] - 1, parts[2])
        }
    }

    private fun startOfDay(cal: Calendar): Calendar = (cal.clone() as Calendar).apply {
        set(Calendar.HOUR_OF_DAY, 0)
        set(Calendar.MINUTE, 0)
        set(Calendar.SECOND, 0)
        set(Calendar.MILLISECOND, 0)
    }

    private fun mondayOf(cal: Calendar): Calendar {
        val d = startOfDay(cal)
        d.add(Calendar.DAY_OF_MONTH, -(mondayIndex(d) - 1))
        return d
    }
}

class ClassReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val names = intent?.getStringArrayExtra("names") ?: emptyArray()
        val ranges = intent?.getStringArrayExtra("ranges") ?: emptyArray()
        val rooms = intent?.getStringArrayExtra("rooms") ?: emptyArray()
        if (names.isNotEmpty()) {
            ClassReminderScheduler.notifyAll(context, names, ranges, rooms)
        }
        // 发送后继续安排下一节课的提醒
        ClassReminderScheduler.scheduleNext(context)
    }
}