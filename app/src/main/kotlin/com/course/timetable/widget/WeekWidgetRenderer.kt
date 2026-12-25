package com.course.timetable.widget

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Typeface
import java.util.Calendar

/**
 * 用 Canvas 把「本周课程」画成一张迷你周课表卡片（半透明浅色底 + 左侧时间轴 + 7 天课程块），
 * 输出 Bitmap 交给桌面小组件的 ImageView 展示，可随组件尺寸自适应。
 */
object WeekWidgetRenderer {
    private const val DAY_MS = 24 * 60 * 60 * 1000L
    private val WEEKDAY_CHARS = arrayOf("一", "二", "三", "四", "五", "六", "日")

    private val COLOR_TITLE = Color.parseColor("#1B1B1F")
    private val COLOR_SUB = Color.parseColor("#767680")
    private val COLOR_AXIS = Color.parseColor("#1F1F24")
    private val COLOR_AXIS_SUB = Color.parseColor("#7A7A82")
    private val COLOR_DAY = Color.parseColor("#63636B")
    private val COLOR_DAY_SUB = Color.parseColor("#8A8A92")
    private val COLOR_LINE = Color.parseColor("#18000000")
    private val COLOR_ICON = Color.parseColor("#3A3A42")

    fun render(context: Context, snapshot: WidgetSnapshot?, widthDp: Int, heightDp: Int): Bitmap {
        val density = context.resources.displayMetrics.density
        val wDp = widthDp.coerceIn(200, 420).toFloat()
        val hDp = heightDp.coerceIn(240, 560).toFloat()
        val width = (wDp * density).toInt().coerceAtLeast(1)
        val height = (hDp * density).toInt().coerceAtLeast(1)
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        val ctx = DrawCtx(canvas, density)

        drawCardBackground(ctx)

        if (snapshot == null) {
            drawEmpty(ctx, "未导入课表", "在 ClassFlow 中导入课表查看本周课程")
            return bitmap
        }
        if (snapshot.courses.isEmpty()) {
            drawEmpty(ctx, "还没有课程", "在 ClassFlow 中导入课表查看本周课程")
            return bitmap
        }
        drawWeek(ctx, snapshot)
        return bitmap
    }

    // ---------------------------------- 背景与空状态 ----------------------------------

    private fun drawCardBackground(ctx: DrawCtx) {
        val w = ctx.canvas.width.toFloat()
        val h = ctx.canvas.height.toFloat()
        val paint = ctx.fill(Color.argb(230, 247, 248, 251))
        ctx.canvas.drawRoundRect(RectF(0f, 0f, w, h), ctx.dp(22f), ctx.dp(22f), paint)
    }

    private fun drawEmpty(ctx: DrawCtx, title: String, sub: String) {
        val canvas = ctx.canvas
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        val titlePaint = ctx.text(COLOR_TITLE, 19f, true).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(title, w / 2f, h * 0.42f, titlePaint)
        val subPaint = ctx.text(COLOR_SUB, 13f, false).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(sub, w / 2f, h * 0.42f + ctx.dp(30f), subPaint)

        // 与今日课程空状态呼应的三个小圆装饰
        val r = ctx.dp(19f)
        val cy = h * 0.64f
        val gap = ctx.dp(52f)
        drawIconCircle(ctx, w / 2f - gap, cy, r, "#33456F", "文", "#82A9FF", 13f)
        drawIconCircle(ctx, w / 2f, cy, r, "#3D3566", "</>", "#A392FF", 9f)
        drawIconCircle(ctx, w / 2f + gap, cy, r, "#2F5040", "En", "#59D98A", 10f)
    }

    private fun drawIconCircle(
        ctx: DrawCtx,
        cx: Float,
        cy: Float,
        radius: Float,
        bgHex: String,
        text: String,
        textHex: String,
        textSp: Float
    ) {
        val canvas = ctx.canvas
        canvas.drawCircle(cx, cy, radius, ctx.fill(Color.parseColor(bgHex)))
        val paint = ctx.text(Color.parseColor(textHex), textSp, true).apply {
            textAlign = Paint.Align.CENTER
        }
        canvas.drawText(text, cx, cy + paint.textSize * 0.36f, paint)
    }

    // ---------------------------------- 周课表主体 ----------------------------------

    private fun drawWeek(ctx: DrawCtx, snapshot: WidgetSnapshot) {
        val canvas = ctx.canvas
        val w = canvas.width.toFloat()
        val h = canvas.height.toFloat()
        val padL = ctx.dp(11f)
        val padR = ctx.dp(11f)
        val padT = ctx.dp(11f)
        val padB = ctx.dp(9f)

        val cal = Calendar.getInstance()
        val today = startOfDay(cal)
        val todayIndex = mondayIndex(cal)
        val termStart = parseDate(snapshot.termStart)
        val termMonday = termStart?.let { mondayOf(it) }

        var weekNumber = 1
        var statusText = "本周"
        var showToday = false
        if (termStart != null && termMonday != null) {
            val daysToStart = Math.floorDiv(startOfDay(termStart).timeInMillis - today.timeInMillis, DAY_MS)
            if (daysToStart > 0) {
                weekNumber = 1
                statusText = "${daysToStart}天后开学"
            } else {
                val rawWeek = (Math.floorDiv(today.timeInMillis - termMonday.timeInMillis, DAY_MS) / 7).toInt() + 1
                weekNumber = rawWeek.coerceIn(1, snapshot.totalWeeks.coerceAtLeast(1))
                statusText = if (rawWeek > snapshot.totalWeeks) "学期已结束" else "第${weekNumber}周"
                showToday = rawWeek in 1..snapshot.totalWeeks
            }
        }

        val monday = if (termMonday != null) {
            (termMonday.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, (weekNumber - 1) * 7) }
        } else {
            mondayOf(cal)
        }
        val dates = Array(7) { i ->
            (monday.clone() as Calendar).apply { add(Calendar.DAY_OF_MONTH, i) }
        }

        // 顶部：日期与课表信息
        val datePaint = ctx.text(COLOR_TITLE, 16.5f, true)
        val todayText = String.format(
            "%04d/%02d/%02d",
            cal.get(Calendar.YEAR),
            cal.get(Calendar.MONTH) + 1,
            cal.get(Calendar.DAY_OF_MONTH)
        )
        canvas.drawText(todayText, padL, padT + datePaint.textSize, datePaint)

        val name = snapshot.name.ifBlank { "未命名" }
        val subPaint = ctx.text(COLOR_SUB, 12.5f, false)
        canvas.drawText("$name | $statusText", padL, padT + datePaint.textSize + ctx.dp(18f), subPaint)

        // 右上角小图标（滑杆 + 箭头）
        val iconPaint = ctx.stroke(COLOR_ICON, 1.6f)
        drawSlidersIcon(ctx, w - padR - ctx.dp(36f), padT + ctx.dp(2f), ctx.dp(14f), iconPaint)
        drawArrowIcon(ctx, w - padR - ctx.dp(14f), padT + ctx.dp(2f), ctx.dp(14f), iconPaint)

        // 布局区域
        val gridTop = padT + ctx.dp(56f)
        val axisW = ctx.dp(35f)
        val gridLeft = padL + axisW
        val gridRight = w - padR
        val dayW = (gridRight - gridLeft) / 7f
        val headerH = ctx.dp(37f)
        val rowsTop = gridTop + headerH
        val rowsBottom = h - padB
        val rowsHeight = (rowsBottom - rowsTop).coerceAtLeast(ctx.dp(24f))

        // 显示到第几节：默认 1~8 节；若本周有更晚的课则自动扩展到对应节次（最多 12 节）
        var displayEnd = 8
        for (course in snapshot.courses) {
            val active = isActive(course, weekNumber)
            if (active && course.end > displayEnd && course.end <= 12) {
                displayEnd = course.end
            }
        }
        val rowH = rowsHeight / displayEnd

        // 月份标签
        val monthStr = (monday.get(Calendar.MONTH) + 1).toString()
        val axisCenterX = padL + axisW / 2f
        val monthPaint = ctx.text(COLOR_TITLE, 14.5f, true).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText(monthStr, axisCenterX, gridTop + monthPaint.textSize, monthPaint)
        val monthUnit = ctx.text(COLOR_SUB, 10.5f, false).apply { textAlign = Paint.Align.CENTER }
        canvas.drawText("月", axisCenterX, gridTop + monthPaint.textSize + ctx.dp(12f), monthUnit)

        // 星期与日期表头
        for (i in 0 until 7) {
            val cx = gridLeft + dayW * (i + 0.5f)
            val isToday = showToday && i + 1 == todayIndex
            val wdPaint = ctx.text(if (isToday) COLOR_TITLE else COLOR_DAY, 13f, isToday).apply {
                textAlign = Paint.Align.CENTER
            }
            canvas.drawText(WEEKDAY_CHARS[i], cx, gridTop + wdPaint.textSize + ctx.dp(1f), wdPaint)

            val dp = dates[i]
            val dateText = "${dp.get(Calendar.MONTH) + 1}/${dp.get(Calendar.DAY_OF_MONTH)}"
            val dateHeadPaint = ctx.text(
                if (isToday) Color.parseColor("#4A4A52") else COLOR_DAY_SUB,
                10.5f,
                isToday
            ).apply { textAlign = Paint.Align.CENTER }
            canvas.drawText(
                dateText,
                cx,
                gridTop + wdPaint.textSize + ctx.dp(16f),
                dateHeadPaint
            )
        }

        // 网格线
        val linePaint = ctx.stroke(COLOR_LINE, 0.7f)
        for (col in 0..7) {
            val x = gridLeft + dayW * col
            canvas.drawLine(x, rowsTop, x, rowsBottom, linePaint)
        }
        for (row in 0..displayEnd) {
            val y = rowsTop + rowH * row
            canvas.drawLine(gridLeft, y, gridRight, y, linePaint)
        }

        // 左侧时间轴
        val defaultTimes = WidgetStore.defaultSectionTimes()
        val numPaint = ctx.text(COLOR_AXIS, 13.5f, true)
        val timePaint = ctx.text(COLOR_AXIS_SUB, 8.6f, false)
        for (p in 1..displayEnd) {
            val rowTop = rowsTop + rowH * (p - 1)
            canvas.drawText(p.toString(), padL + ctx.dp(1.5f), rowTop + numPaint.textSize + ctx.dp(1f), numPaint)
            if (rowH >= ctx.dp(30f)) {
                val st = snapshot.sectionTimes.getOrNull(p - 1) ?: defaultTimes.getOrNull(p - 1)
                if (st != null) {
                    val timeBaseline = rowTop + numPaint.textSize + ctx.dp(11f)
                    canvas.drawText(st.start, padL + ctx.dp(1.5f), timeBaseline, timePaint)
                    if (rowH >= ctx.dp(35f)) {
                        canvas.drawText(
                            st.end,
                            padL + ctx.dp(1.5f),
                            timeBaseline + timePaint.textSize + ctx.dp(1f),
                            timePaint
                        )
                    }
                }
            }
        }

        // 每天课程卡片
        for (day in 1..7) {
            val items = snapshot.courses
                .filter { it.day == day && it.start <= displayEnd }
                .map { TrackItem(it, isActive(it, weekNumber)) }
            val placed = layoutTracks(items)
            for (p in placed) {
                val course = p.course
                val startSec = course.start.coerceIn(1, displayEnd)
                val endSec = course.end.coerceAtMost(displayEnd).coerceAtLeast(startSec)
                val fullLeft = gridLeft + dayW * (day - 1) + ctx.dp(1.4f)
                val fullWidth = dayW - ctx.dp(2.8f)
                val trackGap = if (p.tracks > 1) ctx.dp(1f) else 0f
                val trackWidth = (fullWidth - trackGap * (p.tracks - 1)) / p.tracks
                val left = fullLeft + p.track * (trackWidth + trackGap)
                val top = rowsTop + rowH * (startSec - 1) + ctx.dp(1.4f)
                val cardHeight = rowH * (endSec - startSec + 1) - ctx.dp(2.8f)
                drawCourseCard(ctx, course, p.active, left, top, trackWidth, cardHeight)
            }
        }
    }

    // ---------------------------------- 课程卡片 ----------------------------------

    private fun drawCourseCard(
        ctx: DrawCtx,
        course: WidgetCourse,
        active: Boolean,
        left: Float,
        top: Float,
        width: Float,
        height: Float
    ) {
        if (width < ctx.dp(6f) || height < ctx.dp(6f)) return
        val canvas = ctx.canvas
        val radius = ctx.dp(5.5f)
        val rect = RectF(left, top, left + width, top + height)

        val baseColor = WidgetUpdater.courseColor(course)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = withAlpha(baseColor, if (active) 238 else 60)
        }
        canvas.drawRoundRect(rect, radius, radius, bgPaint)

        val clipPath = Path().apply {
            addRoundRect(rect, radius, radius, Path.Direction.CW)
        }
        canvas.save()
        canvas.clipPath(clipPath)

        val padX = ctx.dp(1.8f)
        val padTop = ctx.dp(1.8f)
        val padBottom = ctx.dp(1.2f)
        val textWidth = width - padX * 2
        if (textWidth <= ctx.dp(4f)) {
            canvas.restore()
            return
        }

        val namePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (active) 255 else 165, 255, 255, 255)
            textSize = 9.8f * ctx.density
            typeface = Typeface.DEFAULT_BOLD
        }
        val roomPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(if (active) 235 else 140, 255, 255, 255)
            textSize = 7.8f * ctx.density
            typeface = Typeface.DEFAULT
        }
        val nameLineH = namePaint.textSize * 1.1f
        val roomLineH = roomPaint.textSize * 1.16f

        val showBadge = !active && height >= ctx.dp(28f)
        val badgeReserve = if (showBadge) ctx.dp(12.5f) else 0f
        val maxBaseline = top + height - padBottom - badgeReserve

        var baseline = top + padTop + namePaint.textSize
        var drewName = false
        for (line in wrapText(course.name, namePaint, textWidth)) {
            if (baseline > maxBaseline) break
            canvas.drawText(line, left + padX, baseline, namePaint)
            baseline += nameLineH
            drewName = true
        }

        val roomText = if (course.room.isBlank()) "" else "@${course.room}"
        if (roomText.isNotEmpty()) {
            var roomBaseline = if (drewName) {
                (baseline - nameLineH) + roomPaint.textSize + ctx.dp(1.5f)
            } else {
                top + padTop + roomPaint.textSize
            }
            for (segment in roomText.split(" ")) {
                if (segment.isBlank()) continue
                for (line in wrapText(segment, roomPaint, textWidth)) {
                    if (roomBaseline > maxBaseline) break
                    canvas.drawText(line, left + padX, roomBaseline, roomPaint)
                    roomBaseline += roomLineH
                }
            }
        }

        if (showBadge) {
            val badgeText = "非本周"
            val badgePaint = ctx.text(Color.argb(215, 255, 255, 255), 7.2f, false).apply {
                textAlign = Paint.Align.CENTER
            }
            val textW = badgePaint.measureText(badgeText)
            val pillW = textW + ctx.dp(6f)
            val pillH = ctx.dp(11.5f)
            val cx = left + width / 2f
            val pillTop = top + height - pillH - ctx.dp(1.6f)
            val pillRect = RectF(cx - pillW / 2f, pillTop, cx + pillW / 2f, pillTop + pillH)
            canvas.drawRoundRect(
                pillRect,
                ctx.dp(3f),
                ctx.dp(3f),
                Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.argb(68, 255, 255, 255) }
            )
            canvas.drawText(badgeText, cx, pillTop + pillH / 2f + badgePaint.textSize * 0.36f, badgePaint)
        }

        canvas.restore()
    }

    private data class TrackItem(val course: WidgetCourse, val active: Boolean)

    private data class PlacedCourse(
        val course: WidgetCourse,
        val active: Boolean,
        val track: Int,
        val tracks: Int
    )

    /** 同一天内时间重叠的课程并排分栏显示 */
    private fun layoutTracks(items: List<TrackItem>): List<PlacedCourse> {
        if (items.isEmpty()) return emptyList()
        val sorted = items.sortedWith(compareBy({ it.course.start }, { -it.course.end }))
        val result = ArrayList<PlacedCourse>()
        var cluster = ArrayList<TrackItem>()
        var clusterEnd = 0

        fun flushCluster() {
            if (cluster.isEmpty()) return
            val trackEnds = ArrayList<Int>()
            val assignment = ArrayList<Int>()
            for (item in cluster) {
                var track = -1
                for (i in trackEnds.indices) {
                    if (trackEnds[i] < item.course.start) {
                        track = i
                        break
                    }
                }
                if (track == -1) {
                    track = trackEnds.size
                    trackEnds.add(item.course.end)
                } else {
                    trackEnds[track] = item.course.end
                }
                assignment.add(track)
            }
            val total = trackEnds.size.coerceAtLeast(1)
            for (i in cluster.indices) {
                val item = cluster[i]
                result.add(PlacedCourse(item.course, item.active, assignment[i], total))
            }
            cluster = ArrayList()
        }

        for (item in sorted) {
            if (cluster.isEmpty()) {
                cluster.add(item)
                clusterEnd = item.course.end
            } else if (item.course.start > clusterEnd) {
                flushCluster()
                cluster.add(item)
                clusterEnd = item.course.end
            } else {
                cluster.add(item)
                clusterEnd = maxOf(clusterEnd, item.course.end)
            }
        }
        flushCluster()
        return result
    }

    /** 按绘制宽度逐字换行；换行符也会断行 */
    private fun wrapText(text: String, paint: Paint, maxWidth: Float): List<String> {
        val lines = ArrayList<String>()
        var current = StringBuilder()
        for (ch in text) {
            if (ch == '\n') {
                if (current.isNotEmpty()) {
                    lines.add(current.toString())
                    current = StringBuilder()
                }
                continue
            }
            val candidate = current.toString() + ch
            if (current.isNotEmpty() && paint.measureText(candidate) > maxWidth) {
                lines.add(current.toString())
                current = StringBuilder().append(ch)
            } else {
                current.append(ch)
            }
        }
        if (current.isNotEmpty()) lines.add(current.toString())
        return lines
    }

    // ---------------------------------- 顶部小图标 ----------------------------------

    private fun drawSlidersIcon(ctx: DrawCtx, x: Float, top: Float, size: Float, paint: Paint) {
        val canvas = ctx.canvas
        val y1 = top + size * 0.3f
        val y2 = top + size * 0.72f
        canvas.drawLine(x, y1, x + size, y1, paint)
        canvas.drawLine(x, y2, x + size, y2, paint)
        val knob = ctx.fill(Color.parseColor("#F7F8FB"))
        val knobStroke = Paint(paint)
        canvas.drawCircle(x + size * 0.36f, y1, ctx.dp(1.6f), knob)
        canvas.drawCircle(x + size * 0.36f, y1, ctx.dp(1.6f), knobStroke)
        canvas.drawCircle(x + size * 0.68f, y2, ctx.dp(1.6f), knob)
        canvas.drawCircle(x + size * 0.68f, y2, ctx.dp(1.6f), knobStroke)
    }

    private fun drawArrowIcon(ctx: DrawCtx, x: Float, top: Float, size: Float, paint: Paint) {
        val canvas = ctx.canvas
        val cy = top + size * 0.5f
        val startX = x
        val endX = x + size
        canvas.drawLine(startX, cy, endX, cy, paint)
        canvas.drawLine(endX, cy, endX - size * 0.38f, cy - size * 0.32f, paint)
        canvas.drawLine(endX, cy, endX - size * 0.38f, cy + size * 0.32f, paint)
    }

    // ---------------------------------- 工具方法 ----------------------------------

    private class DrawCtx(val canvas: Canvas, val density: Float) {
        fun dp(v: Float): Float = v * density

        fun fill(color: Int): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { this.color = color }

        fun stroke(color: Int, widthDp: Float): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = dp(widthDp)
        }

        fun text(color: Int, sizeSp: Float, bold: Boolean): Paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            textSize = sizeSp * density
            typeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT
        }
    }

    private fun withAlpha(color: Int, alpha: Int): Int =
        Color.argb(alpha, Color.red(color), Color.green(color), Color.blue(color))

    private fun mondayIndex(cal: Calendar): Int = ((cal.get(Calendar.DAY_OF_WEEK) + 5) % 7) + 1

    private fun isActive(course: WidgetCourse, week: Int): Boolean {
        val weeks = course.weeks
        return weeks == null || weeks.isEmpty() || weeks.contains(week)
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
}