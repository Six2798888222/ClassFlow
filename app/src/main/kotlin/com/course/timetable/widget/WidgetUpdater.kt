package com.course.timetable.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.course.timetable.MainActivity
import com.course.timetable.R
import java.io.File
import java.io.FileOutputStream
import java.util.Calendar

/**
 * 渲染「今日课程」（小 / 中 / 大三种尺寸）与「本周课程」桌面小组件，
 * 并按上下课时间、零点安排下一次刷新。
 */
object WidgetUpdater {
    private const val ACTION_REFRESH = "com.course.timetable.action.REFRESH_WIDGETS"
    private const val REQ_REFRESH = 9101
    private const val DAY_MS = 24 * 60 * 60 * 1000L

    private const val VARIANT_SMALL = 1
    private const val VARIANT_MEDIUM = 2
    private const val VARIANT_LARGE = 3

    private const val MAX_MEDIUM_ITEMS = 4
    private const val MAX_SMALL_ITEMS = 2
    private const val MAX_LARGE_ITEMS = 4

    private val WEEKDAY_NAMES = arrayOf("周一", "周二", "周三", "周四", "周五", "周六", "周日")

    // 与前端 colors.js 保持一致的课程主色
    private val PALETTE = intArrayOf(
        Color.parseColor("#F07FA5"),
        Color.parseColor("#F58D63"),
        Color.parseColor("#5B8FEF"),
        Color.parseColor("#3CC9B5"),
        Color.parseColor("#8F80F5"),
        Color.parseColor("#E7A55F"),
        Color.parseColor("#5AA9E8"),
        Color.parseColor("#EE709C"),
        Color.parseColor("#6A8BF3"),
        Color.parseColor("#F2706D")
    )

    // 今日课程（深色卡片）配色
    private val COLOR_DARK_TEXT = Color.parseColor("#FFFFFF")
    private val COLOR_DARK_TEXT_2 = Color.parseColor("#A9A9AE")
    private val COLOR_DARK_TEXT_3 = Color.parseColor("#9E9EA3")
    private val COLOR_DARK_ACCENT = Color.parseColor("#82A9FF")

    // 本周课程（浅色卡片）配色
    private val COLOR_LIGHT_TEXT = Color.parseColor("#1F2430")
    private val COLOR_LIGHT_TEXT_2 = Color.parseColor("#6B7488")
    private val COLOR_LIGHT_MUTED = Color.parseColor("#B4BCCB")
    private val COLOR_PRIMARY = Color.parseColor("#4F6EF7")

    private val TIME_REGEX = Regex("^(\\d{1,2}):(\\d{2})$")

    fun colorFor(name: String): Int {
        var hash = 0L
        for (ch in name) {
            hash = (hash * 31L + ch.code) and 0xFFFFFFFFL
        }
        return PALETTE[(hash % PALETTE.size).toInt()]
    }

    /** 优先使用用户手动选择的颜色，否则按课程名生成稳定配色 */
    fun courseColor(course: WidgetCourse): Int {
        val raw = course.color
        if (!raw.isNullOrBlank()) {
            try {
                return Color.parseColor(raw)
            } catch (e: Exception) {
                // 颜色格式不合法时回退到按课程名取色
            }
        }
        return colorFor(course.name)
    }

    fun updateAll(context: Context) {
        val app = context.applicationContext
        val snapshot = WidgetStore.load(app)
        val manager = AppWidgetManager.getInstance(app)
        updateTodayProvider(app, manager, snapshot, TodayWidgetProvider::class.java, VARIANT_MEDIUM)
        updateTodayProvider(app, manager, snapshot, TodaySmallWidgetProvider::class.java, VARIANT_SMALL)
        updateTodayProvider(app, manager, snapshot, TodayLargeWidgetProvider::class.java, VARIANT_LARGE)
        updateWeek(app, manager, snapshot)
        scheduleNextRefresh(app)
    }

    fun onWidgetDisabled(context: Context) {
        val app = context.applicationContext
        val manager = AppWidgetManager.getInstance(app)
        val providers = listOf(
            TodayWidgetProvider::class.java,
            TodaySmallWidgetProvider::class.java,
            TodayLargeWidgetProvider::class.java,
            WeekWidgetProvider::class.java
        )
        val hasAny = providers.any { cls ->
            manager.getAppWidgetIds(ComponentName(app, cls)).isNotEmpty()
        }
        if (!hasAny) cancelRefresh(app)
    }

    // ------------------------------- 今日课程：分发三种尺寸 -------------------------------

    private fun updateTodayProvider(
        context: Context,
        manager: AppWidgetManager,
        snapshot: WidgetSnapshot?,
        provider: Class<*>,
        defaultVariant: Int
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, provider))
        if (ids.isEmpty()) return
        for (id in ids) {
            val variant = variantFor(manager, id, defaultVariant)
            val views = when (variant) {
                VARIANT_SMALL -> buildTodaySmall(context, snapshot)
                VARIANT_LARGE -> buildTodayLarge(context, snapshot)
                else -> buildTodayMedium(context, snapshot)
            }
            manager.updateAppWidget(id, views)
        }
    }

    /** 根据小组件实际尺寸自动切换布局：窄 → 小；较高 → 大；其余 → 中 */
    private fun variantFor(manager: AppWidgetManager, widgetId: Int, defaultVariant: Int): Int {
        val options = try {
            manager.getAppWidgetOptions(widgetId)
        } catch (e: Exception) {
            null
        } ?: return defaultVariant
        val minWidth = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
        val minHeight = options.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
        if (minWidth <= 0 || minHeight <= 0) return defaultVariant
        return when {
            minWidth < 180 -> VARIANT_SMALL
            minHeight >= 220 -> VARIANT_LARGE
            else -> VARIANT_MEDIUM
        }
    }

    private class TodayContext(
        val dateText: String,
        val nowMinutes: Int,
        val courses: List<WidgetCourse>,
        val ended: Boolean
    )

    private fun resolveToday(snapshot: WidgetSnapshot): TodayContext {
        val cal = Calendar.getInstance()
        val todayIndex = mondayIndex(cal)
        val dateText =
            "${cal.get(Calendar.MONTH) + 1}月${cal.get(Calendar.DAY_OF_MONTH)}日 ${WEEKDAY_NAMES[todayIndex - 1]}"
        val week = currentWeek(snapshot, cal)
        val courses = snapshot.courses
            .filter { it.day == todayIndex && isActive(it, week) }
            .sortedWith(compareBy<WidgetCourse> { startMinute(snapshot, it.start) }.thenBy { it.start })
        val now = cal.get(Calendar.HOUR_OF_DAY) * 60 + cal.get(Calendar.MINUTE)
        val ended = courses.isNotEmpty() && now >= courses.maxOf { endMinute(snapshot, it) }
        return TodayContext(dateText, now, courses, ended)
    }

    // ---------- 中（4×2） ----------

    private fun buildTodayMedium(context: Context, snapshot: WidgetSnapshot?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today)
        val openApp = openAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_today_root, openApp)
        views.setOnClickPendingIntent(R.id.today_medium_btn, openApp)
        views.removeAllViews(R.id.today_medium_rows)

        if (snapshot == null) {
            showMediumHero(views, "ClassFlow", "导入课表后在这里查看今日课程", 19.5f)
            return views
        }

        val today = resolveToday(snapshot)
        if (today.courses.isEmpty()) {
            showMediumHero(views, "今日无课程", "享受你的空闲时光", 24f)
            return views
        }
        if (today.ended) {
            showMediumHero(views, "今天的课程结束了", "请享受你的悠闲时光", 18.5f)
            return views
        }

        views.setViewVisibility(R.id.today_medium_hero, View.GONE)
        views.setViewVisibility(R.id.today_medium_list, View.VISIBLE)
        views.setTextViewText(R.id.today_medium_count, "共 ${today.courses.size} 门")

        val shown = today.courses.take(MAX_MEDIUM_ITEMS)
        val rowCount = (shown.size + 1) / 2
        for (i in 0 until rowCount) {
            val row = RemoteViews(context.packageName, R.layout.widget_today_medium_row)
            bindMediumCell(row, snapshot, shown[i * 2], 1, today.nowMinutes)
            val second = shown.getOrNull(i * 2 + 1)
            if (second != null) {
                bindMediumCell(row, snapshot, second, 2, today.nowMinutes)
            } else {
                row.setViewVisibility(R.id.cell2_box, View.GONE)
            }
            views.addView(R.id.today_medium_rows, row)
        }
        return views
    }

    private fun showMediumHero(views: RemoteViews, title: String, sub: String, titleSp: Float) {
        views.setViewVisibility(R.id.today_medium_list, View.GONE)
        views.setViewVisibility(R.id.today_medium_hero, View.VISIBLE)
        views.setTextViewText(R.id.today_medium_title, title)
        views.setTextViewText(R.id.today_medium_sub, sub)
        views.setTextViewTextSize(R.id.today_medium_title, TypedValue.COMPLEX_UNIT_SP, titleSp)
    }

    private fun bindMediumCell(
        row: RemoteViews,
        snapshot: WidgetSnapshot,
        course: WidgetCourse,
        index: Int,
        nowMinutes: Int
    ) {
        val boxId = if (index == 1) R.id.cell1_box else R.id.cell2_box
        val dotId = if (index == 1) R.id.cell1_dot else R.id.cell2_dot
        val nameId = if (index == 1) R.id.cell1_name else R.id.cell2_name
        val metaId = if (index == 1) R.id.cell1_meta else R.id.cell2_meta

        row.setViewVisibility(boxId, View.VISIBLE)
        row.setTextViewText(nameId, course.name)
        val range = rangeText(snapshot, course)
        val meta = if (course.room.isBlank()) range else "$range · ${course.room}"
        row.setTextViewText(metaId, meta)
        row.setTextColor(dotId, courseColor(course))

        val ongoing = isOngoing(snapshot, course, nowMinutes)
        row.setTextColor(nameId, if (ongoing) COLOR_DARK_ACCENT else COLOR_DARK_TEXT)
        row.setTextColor(metaId, if (ongoing) COLOR_DARK_ACCENT else COLOR_DARK_TEXT_2)
    }

    // ---------- 小（2×2） ----------

    private fun buildTodaySmall(context: Context, snapshot: WidgetSnapshot?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today_small)
        val openApp = openAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_today_small_root, openApp)
        views.setOnClickPendingIntent(R.id.today_small_btn, openApp)
        views.removeAllViews(R.id.today_small_rows)

        if (snapshot == null) {
            showSmallHero(views, "打开 ClassFlow", "导入后查看今日课程", 17.5f)
            return views
        }

        val today = resolveToday(snapshot)
        if (today.courses.isEmpty()) {
            showSmallHero(views, "今日无课程", "享受你的空闲时光", 19f)
            return views
        }
        if (today.ended) {
            showSmallHero(views, "今天的课程结束了", "请享受你的悠闲时光", 16.5f)
            return views
        }

        views.setViewVisibility(R.id.today_small_hero, View.GONE)
        views.setViewVisibility(R.id.today_small_list, View.VISIBLE)
        views.setTextViewText(R.id.today_small_count, "共 ${today.courses.size} 门")

        val shown = today.courses.take(MAX_SMALL_ITEMS)
        for (course in shown) {
            val item = RemoteViews(context.packageName, R.layout.widget_today_small_item)
            item.setTextViewText(R.id.small_item_name, course.name)
            item.setTextViewText(R.id.small_item_time, startTimeText(snapshot, course.start))
            item.setTextColor(R.id.small_item_dot, courseColor(course))
            val ongoing = isOngoing(snapshot, course, today.nowMinutes)
            item.setTextColor(R.id.small_item_name, if (ongoing) COLOR_DARK_ACCENT else COLOR_DARK_TEXT)
            views.addView(R.id.today_small_rows, item)
        }

        val remaining = today.courses.size - shown.size
        if (remaining > 0) {
            views.setViewVisibility(R.id.today_small_more, View.VISIBLE)
            views.setTextViewText(R.id.today_small_more, "还有 $remaining 门课程")
        } else {
            views.setViewVisibility(R.id.today_small_more, View.GONE)
        }
        return views
    }

    private fun showSmallHero(views: RemoteViews, title: String, sub: String, titleSp: Float) {
        views.setViewVisibility(R.id.today_small_list, View.GONE)
        views.setViewVisibility(R.id.today_small_hero, View.VISIBLE)
        views.setTextViewText(R.id.today_small_title, title)
        views.setTextViewText(R.id.today_small_sub, sub)
        views.setTextViewTextSize(R.id.today_small_title, TypedValue.COMPLEX_UNIT_SP, titleSp)
    }

    // ---------- 大（4×4） ----------

    private fun buildTodayLarge(context: Context, snapshot: WidgetSnapshot?): RemoteViews {
        val views = RemoteViews(context.packageName, R.layout.widget_today_large)
        val openApp = openAppPendingIntent(context)
        views.setOnClickPendingIntent(R.id.widget_today_large_root, openApp)
        views.setOnClickPendingIntent(R.id.today_large_btn, openApp)
        views.removeAllViews(R.id.today_large_rows)

        if (snapshot == null) {
            showLargeHero(views, "打开 ClassFlow", "导入课表后在这里查看今日课程", 24f)
            return views
        }

        val today = resolveToday(snapshot)
        if (today.courses.isEmpty()) {
            showLargeHero(views, "今日无课程", "享受你的空闲时光", 26f)
            return views
        }
        if (today.ended) {
            showLargeHero(views, "今天的课程结束了", "请享受你的悠闲时光", 22f)
            return views
        }

        views.setViewVisibility(R.id.today_large_hero, View.GONE)
        views.setViewVisibility(R.id.today_large_list, View.VISIBLE)
        views.setTextViewText(R.id.today_large_date, today.dateText)

        val shown = today.courses.take(MAX_LARGE_ITEMS)
        for (course in shown) {
            val item = RemoteViews(context.packageName, R.layout.widget_today_large_item)
            item.setTextViewText(R.id.large_item_name, course.name)
            item.setTextViewText(R.id.large_item_time, rangeText(snapshot, course))
            item.setTextColor(R.id.large_item_dot, courseColor(course))
            if (course.room.isBlank()) {
                item.setViewVisibility(R.id.large_item_room, View.GONE)
            } else {
                item.setViewVisibility(R.id.large_item_room, View.VISIBLE)
                item.setTextViewText(R.id.large_item_room, course.room)
            }
            val ongoing = isOngoing(snapshot, course, today.nowMinutes)
            item.setTextColor(R.id.large_item_name, if (ongoing) COLOR_DARK_ACCENT else COLOR_DARK_TEXT)
            item.setTextColor(R.id.large_item_time, if (ongoing) COLOR_DARK_ACCENT else COLOR_DARK_TEXT_2)
            views.addView(R.id.today_large_rows, item)
        }

        val remaining = today.courses.size - shown.size
        if (remaining > 0) {
            views.setViewVisibility(R.id.today_large_more, View.VISIBLE)
            views.setTextViewText(R.id.today_large_more, "还有 $remaining 门课程")
        } else {
            views.setViewVisibility(R.id.today_large_more, View.GONE)
        }
        return views
    }

    private fun showLargeHero(views: RemoteViews, title: String, sub: String, titleSp: Float) {
        views.setViewVisibility(R.id.today_large_list, View.GONE)
        views.setViewVisibility(R.id.today_large_hero, View.VISIBLE)
        views.setTextViewText(R.id.today_large_title, title)
        views.setTextViewText(R.id.today_large_sub, sub)
        views.setTextViewTextSize(R.id.today_large_title, TypedValue.COMPLEX_UNIT_SP, titleSp)
    }

    // ------------------------------- 本周课程 -------------------------------

    private fun updateWeek(
        context: Context,
        manager: AppWidgetManager,
        snapshot: WidgetSnapshot?
    ) {
        val ids = manager.getAppWidgetIds(ComponentName(context, WeekWidgetProvider::class.java))
        if (ids.isEmpty()) return
        val openApp = openAppPendingIntent(context)
        val keptFiles = HashSet<String>()
        for (id in ids) {
            val options = try {
                manager.getAppWidgetOptions(id)
            } catch (e: Exception) {
                null
            }
            val widthDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH, 0)
                ?.takeIf { it > 0 } ?: 280
            val heightDp = options?.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 0)
                ?.takeIf { it > 0 } ?: 380
            val bitmap = WeekWidgetRenderer.render(context, snapshot, widthDp, heightDp)
            val saved = saveWeekBitmap(context, bitmap, id)
            val views = RemoteViews(context.packageName, R.layout.widget_week)
            views.setOnClickPendingIntent(R.id.widget_week_root, openApp)
            if (saved != null) {
                keptFiles.add(saved.second)
                val uri = Uri.parse(
                    "content://${context.packageName}${WidgetImageProvider.AUTHORITY_SUFFIX}/${saved.second}"
                )
                grantWeekUri(context, uri)
                views.setImageViewUri(R.id.week_image, uri)
            } else {
                // 写入文件失败时退回直接传位图
                views.setImageViewBitmap(R.id.week_image, bitmap)
            }
            manager.updateAppWidget(id, views)
        }
        cleanupWeekFiles(context, keptFiles)
    }

    /** 把周课表截图写入 filesDir/widget/，返回 (bitmap, 文件名)；成功后 bitmap 已回收 */
    private fun saveWeekBitmap(context: Context, bitmap: Bitmap, widgetId: Int): Pair<Bitmap, String>? {
        return try {
            val dir = File(context.filesDir, WidgetImageProvider.DIR_NAME)
            if (!dir.exists()) dir.mkdirs()
            val name = "week_${widgetId}_${System.currentTimeMillis()}.png"
            val file = File(dir, name)
            val ok = FileOutputStream(file).use { out ->
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, out)
            }
            if (!ok) return null
            bitmap.recycle()
            Pair(bitmap, name)
        } catch (e: Exception) {
            null
        }
    }

    private fun cleanupWeekFiles(context: Context, keep: Set<String>) {
        try {
            val dir = File(context.filesDir, WidgetImageProvider.DIR_NAME)
            dir.listFiles()?.forEach { f ->
                if (f.name.startsWith("week_") && f.name !in keep) {
                    f.delete()
                }
            }
        } catch (e: Exception) {
            // 忽略清理失败
        }
    }

    /** 授权桌面宿主读取小组件图片 URI */
    private fun grantWeekUri(context: Context, uri: Uri) {
        try {
            val homeIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
            val homes = context.packageManager.queryIntentActivities(homeIntent, PackageManager.MATCH_ALL)
            val packages = LinkedHashSet<String>()
            for (info in homes) {
                info.activityInfo?.packageName?.let { packages.add(it) }
            }
            packages.add("com.android.launcher")
            for (pkg in packages) {
                try {
                    context.grantUriPermission(pkg, uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) {
                    // 忽略不存在的包
                }
            }
        } catch (e: Exception) {
            // 忽略授权失败
        }
    }

    // ------------------------------- 时间与周次计算 -------------------------------

    private fun openAppPendingIntent(context: Context): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or
                Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
        }
        return PendingIntent.getActivity(
            context,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** 周一 = 1 … 周日 = 7 */
    private fun mondayIndex(cal: Calendar): Int = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1

    private fun isActive(course: WidgetCourse, week: Int): Boolean {
        val weeks = course.weeks
        return weeks == null || weeks.isEmpty() || weeks.contains(week)
    }

    private fun currentWeek(snapshot: WidgetSnapshot, cal: Calendar): Int {
        val start = parseDate(snapshot.termStart) ?: return 1
        val today = startOfDay(cal).timeInMillis
        val monday = mondayOf(start).timeInMillis
        val diffDays = Math.floorDiv(today - monday, DAY_MS)
        val week = (diffDays / 7).toInt() + 1
        return week.coerceIn(1, snapshot.totalWeeks.coerceAtLeast(1))
    }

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

    private fun sectionTime(snapshot: WidgetSnapshot, section: Int): WidgetSectionTime? =
        snapshot.sectionTimes.getOrNull(section - 1)

    private fun startTimeText(snapshot: WidgetSnapshot, startSection: Int): String =
        sectionTime(snapshot, startSection)?.start ?: ""

    private fun endTimeText(snapshot: WidgetSnapshot, course: WidgetCourse): String =
        sectionTime(snapshot, course.end)?.end ?: ""

    private fun rangeText(snapshot: WidgetSnapshot, course: WidgetCourse): String {
        val start = startTimeText(snapshot, course.start)
        val end = endTimeText(snapshot, course)
        return when {
            start.isNotEmpty() && end.isNotEmpty() -> "$start-$end"
            start.isNotEmpty() -> start
            else -> end
        }
    }

    private fun parseMinutes(text: String?): Int? {
        val match = TIME_REGEX.find((text ?: "").trim()) ?: return null
        val hour = match.groupValues[1].toIntOrNull() ?: return null
        val minute = match.groupValues[2].toIntOrNull() ?: return null
        if (hour !in 0..23 || minute !in 0..59) return null
        return hour * 60 + minute
    }

    private fun startMinute(snapshot: WidgetSnapshot, startSection: Int): Int {
        parseMinutes(sectionTime(snapshot, startSection)?.start)?.let { return it }
        return (startSection - 1).coerceAtLeast(0) * 60
    }

    private fun endMinute(snapshot: WidgetSnapshot, course: WidgetCourse): Int {
        parseMinutes(sectionTime(snapshot, course.end)?.end)?.let { return it }
        val start = parseMinutes(sectionTime(snapshot, course.start)?.start) ?: 8 * 60
        return start + 45
    }

    private fun isOngoing(snapshot: WidgetSnapshot, course: WidgetCourse, nowMinutes: Int): Boolean =
        nowMinutes in startMinute(snapshot, course.start) until endMinute(snapshot, course)

    // ------------------------------- 定时刷新 -------------------------------

    fun scheduleNextRefresh(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(app, WidgetRefreshReceiver::class.java).setAction(ACTION_REFRESH)
        val pending = PendingIntent.getBroadcast(
            app,
            REQ_REFRESH,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val triggerAt = nextRefreshTime(app)
        try {
            manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        } catch (e: Exception) {
            manager.set(AlarmManager.RTC_WAKEUP, triggerAt, pending)
        }
    }

    private fun cancelRefresh(context: Context) {
        val app = context.applicationContext
        val manager = app.getSystemService(Context.ALARM_SERVICE) as? AlarmManager ?: return
        val intent = Intent(app, WidgetRefreshReceiver::class.java).setAction(ACTION_REFRESH)
        val pending = PendingIntent.getBroadcast(
            app,
            REQ_REFRESH,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        manager.cancel(pending)
    }

    /**
     * 下一次需要刷新小组件的时刻：今天剩余课程的上下课时间点，或次日零点。
     */
    private fun nextRefreshTime(context: Context): Long {
        val cal = Calendar.getInstance()
        val now = cal.timeInMillis
        val midnight = startOfDay(cal).apply { add(Calendar.DAY_OF_MONTH, 1) }.timeInMillis + 1200L
        var best = midnight

        val snapshot = WidgetStore.load(context) ?: return best
        val todayIndex = mondayIndex(cal)
        val week = currentWeek(snapshot, cal)
        val todayCourses = snapshot.courses.filter { it.day == todayIndex && isActive(it, week) }
        val base = startOfDay(cal)
        for (course in todayCourses) {
            val points = listOf(startMinute(snapshot, course.start), endMinute(snapshot, course))
            for (point in points) {
                val candidate = (base.clone() as Calendar).apply {
                    set(Calendar.HOUR_OF_DAY, (point / 60).coerceIn(0, 23))
                    set(Calendar.MINUTE, (point % 60).coerceIn(0, 59))
                    set(Calendar.SECOND, 0)
                    set(Calendar.MILLISECOND, 0)
                }.timeInMillis + 1200L
                if (candidate > now + 1000L && candidate < best) {
                    best = candidate
                }
            }
        }
        return best
    }
}