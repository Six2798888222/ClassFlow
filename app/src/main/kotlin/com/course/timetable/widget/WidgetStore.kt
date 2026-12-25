package com.course.timetable.widget

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

data class WidgetCourse(
    val name: String,
    val room: String,
    val day: Int,
    val start: Int,
    val end: Int,
    val weeks: Set<Int>?,
    val color: String?
)

data class WidgetSectionTime(
    val start: String,
    val end: String
)

data class WidgetSnapshot(
    val name: String,
    val courses: List<WidgetCourse>,
    val termStart: String,
    val totalWeeks: Int,
    val sectionTimes: List<WidgetSectionTime>
)

/**
 * 保存前端（WebView）同步过来的当前课程表快照，供桌面小组件读取渲染。
 */
object WidgetStore {
    private const val PREFS = "widget_state"
    private const val KEY_SNAPSHOT = "snapshot"
    private const val KEY_UPDATED_AT = "updated_at"

    private val TIME_REGEX = Regex("^(\\d{1,2}):(\\d{2})$")
    private val COLOR_REGEX = Regex("^#[0-9A-Fa-f]{6}$")

    fun prefs(context: Context): SharedPreferences =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun defaultSectionTimes(): List<WidgetSectionTime> = listOf(
        WidgetSectionTime("08:00", "08:45"),
        WidgetSectionTime("08:50", "09:35"),
        WidgetSectionTime("09:55", "10:40"),
        WidgetSectionTime("10:45", "11:30"),
        WidgetSectionTime("13:30", "14:15"),
        WidgetSectionTime("14:20", "15:05"),
        WidgetSectionTime("15:25", "16:10"),
        WidgetSectionTime("16:15", "17:00"),
        WidgetSectionTime("19:00", "19:45"),
        WidgetSectionTime("19:50", "20:35"),
        WidgetSectionTime("20:45", "21:30"),
        WidgetSectionTime("21:35", "22:20")
    )

    fun save(context: Context, json: String) {
        prefs(context).edit()
            .putString(KEY_SNAPSHOT, json)
            .putLong(KEY_UPDATED_AT, System.currentTimeMillis())
            .apply()
        WidgetUpdater.updateAll(context.applicationContext)
        ClassReminderScheduler.scheduleNext(context.applicationContext)
    }

    fun load(context: Context): WidgetSnapshot? {
        val raw = prefs(context).getString(KEY_SNAPSHOT, null) ?: return null
        return parse(raw)
    }

    fun parse(raw: String?): WidgetSnapshot? {
        if (raw.isNullOrBlank()) return null
        return try {
            val root = JSONObject(raw)
            val active = root.optJSONObject("active") ?: return null
            val settings = active.optJSONObject("settings") ?: JSONObject()
            val courses = ArrayList<WidgetCourse>()
            val array = active.optJSONArray("courses") ?: JSONArray()
            for (i in 0 until array.length()) {
                val o = array.optJSONObject(i) ?: continue
                val name = o.optString("name", "").trim()
                if (name.isEmpty()) continue
                val day = o.optInt("day", 0)
                val start = o.optInt("start", 0)
                val end = o.optInt("end", start)
                if (day !in 1..7 || start < 1) continue

                var weeks: Set<Int>? = null
                val weekArray = o.optJSONArray("weeks")
                if (weekArray != null && weekArray.length() > 0) {
                    val set = HashSet<Int>()
                    for (j in 0 until weekArray.length()) {
                        val w = weekArray.optInt(j, 0)
                        if (w in 1..60) set.add(w)
                    }
                    if (set.isNotEmpty()) weeks = set
                }

                val rawColor = o.optString("color", "").trim()
                val color = if (COLOR_REGEX.matches(rawColor)) rawColor else null

                courses.add(
                    WidgetCourse(
                        name = name,
                        room = o.optString("room", "").trim(),
                        day = day,
                        start = start,
                        end = maxOf(end, start),
                        weeks = weeks,
                        color = color
                    )
                )
            }

            WidgetSnapshot(
                name = active.optString("name", ""),
                courses = courses,
                termStart = settings.optString("termStart", ""),
                totalWeeks = settings.optInt("totalWeeks", 20).coerceIn(1, 30),
                sectionTimes = parseSectionTimes(settings.optJSONArray("sectionTimes"))
            )
        } catch (e: Exception) {
            null
        }
    }

    private fun parseSectionTimes(array: JSONArray?): List<WidgetSectionTime> {
        val fallback = defaultSectionTimes()
        if (array == null || array.length() == 0) return fallback
        val list = ArrayList<WidgetSectionTime>()
        val count = minOf(array.length(), 16)
        for (i in 0 until count) {
            val o = array.optJSONObject(i)
            val def = fallback.getOrElse(i) { fallback.last() }
            val start = normalizeTime(o?.optString("start", "") ?: "") ?: def.start
            val end = normalizeTime(o?.optString("end", "") ?: "") ?: def.end
            list.add(WidgetSectionTime(start, end))
        }
        while (list.size < 12) {
            list.add(fallback.getOrElse(list.size) { fallback.last() })
        }
        return list
    }

    private fun normalizeTime(value: String): String? {
        val match = TIME_REGEX.find(value.trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return String.format("%02d:%02d", hour, minute)
    }
}