package com.course.timetable

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.net.http.SslError
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.webkit.JavascriptInterface
import android.webkit.SslErrorHandler
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import org.json.JSONObject

/**
 * 内置浏览器：让用户在应用内输入教务系统网址、完成登录并进入课表页面，
 * 点击「解析课表」后在页面上下文注入 app/src/main/assets/zf-parser.js 提取课程，
 * 经用户确认后通过 setResult 把 JSON 结果回传给首页。
 */
class BrowserActivity : Activity() {

    private lateinit var webView: WebView
    private lateinit var urlInput: EditText
    private lateinit var progressBar: ProgressBar
    private lateinit var statusText: TextView
    private lateinit var parseButton: TextView
    private lateinit var backButton: TextView
    private lateinit var forwardButton: TextView

    private val mainHandler = Handler(Looper.getMainLooper())
    private var parserCode: String? = null
    private var pendingResultJson: String? = null
    private var parseTimeout: Runnable? = null
    private var parsing = false

    private val colorPrimary: Int = Color.parseColor("#4F6EF7")
    private val colorBarBg: Int = Color.parseColor("#F5F6FA")
    private val colorInputBg: Int = Color.parseColor("#FFFFFF")
    private val colorInputStroke: Int = Color.parseColor("#E3E8F3")
    private val colorText: Int = Color.parseColor("#1F2430")
    private val colorTextSecondary: Int = Color.parseColor("#6B7488")
    private val colorHint: Int = Color.parseColor("#9AA3B5")
    private val colorIcon: Int = Color.parseColor("#3B4459")

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val root = buildRootView()
        setContentView(root)
        // 需在 setContentView 之后调用：window.insetsController 依赖已创建的 DecorView
        enableEdgeToEdge()
        applyWindowInsets(root)
        setupWebView()

        val prefs = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        val initialUrl = intent.getStringExtra(EXTRA_URL)?.takeIf { it.isNotBlank() }
            ?: prefs.getString(KEY_LAST_URL, null)?.takeIf { it.isNotBlank() }

        if (savedInstanceState != null) {
            webView.restoreState(savedInstanceState)
        } else if (initialUrl != null) {
            urlInput.setText(initialUrl)
            webView.loadUrl(initialUrl)
        }
        updateNavButtons()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        parseTimeout?.let { mainHandler.removeCallbacks(it) }
        parseTimeout = null
        if (::webView.isInitialized) {
            webView.destroy()
        }
        super.onDestroy()
    }

    @Deprecated("Deprecated in Java")
    override fun onBackPressed() {
        if (::webView.isInitialized && webView.canGoBack()) {
            webView.goBack()
        } else {
            super.onBackPressed()
        }
    }

    // ------------------------------ 系统栏适配 ------------------------------

    /**
     * 开启 edge-to-edge（API 30+）并设置深色系统栏图标。
     * Android 15+ 会强制全面屏，顶部工具栏必须自己避让状态栏，否则会与通知栏重叠。
     */
    @Suppress("DEPRECATION")
    private fun enableEdgeToEdge() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            window.setDecorFitsSystemWindows(false)
            window.statusBarColor = Color.TRANSPARENT
            window.navigationBarColor = Color.TRANSPARENT
            window.insetsController?.setSystemBarsAppearance(
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
                WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                    WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
            )
        } else {
            window.statusBarColor = colorBarBg
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }

    /**
     * 给根布局加上系统栏（状态栏 / 导航栏 / 输入法）内边距，内容不再被系统栏遮挡。
     */
    private fun applyWindowInsets(root: View) {
        // API 30 以下由系统自动避让系统栏；API 30+ 手动消费状态栏/导航栏/输入法 inset
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        root.setOnApplyWindowInsetsListener { v, insets ->
            val bars = insets.getInsets(
                WindowInsets.Type.systemBars() or
                    WindowInsets.Type.displayCutout() or
                    WindowInsets.Type.ime()
            )
            if (v.paddingTop != bars.top || v.paddingBottom != bars.bottom) {
                v.setPadding(v.paddingLeft, bars.top, v.paddingRight, bars.bottom)
            }
            insets
        }
        root.requestApplyInsets()
    }

    // ------------------------------ 界面构建 ------------------------------

    private fun dp(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    private fun rounded(color: Int, radiusDp: Float, strokeWidthDp: Float = 0f, strokeColor: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = dp(radiusDp).toFloat()
            setColor(color)
            if (strokeWidthDp > 0f) setStroke(dp(strokeWidthDp), strokeColor)
        }

    private fun buildRootView(): View {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            // 顶部/底部系统栏区域由根布局背景色填充，与工具栏、底栏颜色保持一致
            setBackgroundColor(colorBarBg)
        }

        // 顶栏：后退 / 前进 / 刷新 / 地址栏 / 前往
        val topBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colorBarBg)
            setPadding(dp(6f), dp(6f), dp(8f), dp(6f))
        }

        backButton = makeIconButton("‹") { if (webView.canGoBack()) webView.goBack() }
        forwardButton = makeIconButton("›") { if (webView.canGoForward()) webView.goForward() }
        val refreshButton = makeIconButton("⟳") { webView.reload() }
        topBar.addView(backButton)
        topBar.addView(forwardButton)
        topBar.addView(refreshButton)

        urlInput = EditText(this).apply {
            setSingleLine(true)
            inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_URI
            imeOptions = EditorInfo.IME_ACTION_GO
            hint = "输入教务系统网址，如 jwxt.xxx.edu.cn"
            setHintTextColor(colorHint)
            setTextColor(colorText)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            background = rounded(colorInputBg, 18f, 1f, colorInputStroke)
            setPadding(dp(12f), dp(8f), dp(12f), dp(8f))
            minHeight = dp(36f)
            setOnEditorActionListener { _, actionId, event ->
                val isEnter = event != null && event.keyCode == KeyEvent.KEYCODE_ENTER &&
                    event.action == KeyEvent.ACTION_DOWN
                if (actionId == EditorInfo.IME_ACTION_GO || isEnter) {
                    navigateToInput()
                    true
                } else {
                    false
                }
            }
        }
        topBar.addView(
            urlInput,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginStart = dp(4f)
                marginEnd = dp(6f)
            }
        )

        val goButton = TextView(this).apply {
            text = "前往"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(colorPrimary, 18f)
            setPadding(dp(14f), dp(8f), dp(14f), dp(8f))
            setOnClickListener { navigateToInput() }
        }
        topBar.addView(goButton)
        root.addView(topBar)

        // 加载进度条
        progressBar = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = 100
            visibility = View.GONE
        }
        root.addView(progressBar, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(3f)))

        // 网页容器
        val webContainer = FrameLayout(this)
        webView = WebView(this)
        webContainer.addView(
            webView,
            FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        )
        root.addView(
            webContainer,
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
        )

        // 底部：状态提示 + 解析课表按钮
        val bottomBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setBackgroundColor(colorBarBg)
            setPadding(dp(12f), dp(8f), dp(10f), dp(8f))
        }
        statusText = TextView(this).apply {
            text = "登录教务系统并进入「我的课表」"
            setTextColor(colorTextSecondary)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
        }
        bottomBar.addView(
            statusText,
            LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = dp(8f)
            }
        )
        parseButton = TextView(this).apply {
            text = "解析课表"
            setTextColor(Color.WHITE)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.DEFAULT_BOLD
            gravity = Gravity.CENTER
            background = rounded(colorPrimary, 22f)
            setPadding(dp(18f), dp(10f), dp(18f), dp(10f))
            setOnClickListener { startParse() }
        }
        bottomBar.addView(parseButton)
        root.addView(bottomBar)

        return root
    }

    private fun makeIconButton(symbol: String, onClick: () -> Unit): TextView =
        TextView(this).apply {
            text = symbol
            setTextColor(colorIcon)
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 22f)
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(dp(34f), dp(36f))
            setOnClickListener { onClick() }
        }

    // ------------------------------ WebView 配置 ------------------------------

    private fun setupWebView() {
        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            useWideViewPort = true
            loadWithOverviewMode = true
            mixedContentMode = WebSettings.MIXED_CONTENT_ALWAYS_ALLOW
            setSupportMultipleWindows(false)
            builtInZoomControls = false
            displayZoomControls = false
            textZoom = 100
        }
        webView.addJavascriptInterface(ParseBridge(), "ZfBridge")

        webView.webViewClient = object : WebViewClient() {
            override fun shouldOverrideUrlLoading(view: WebView?, request: WebResourceRequest?): Boolean {
                val url = request?.url?.toString() ?: return false
                if (url.startsWith("http://") || url.startsWith("https://")) return false
                // 非 http(s) 链接（如唤醒 App）交给系统处理
                try {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                } catch (e: Exception) {
                    // 忽略无法处理的 scheme
                }
                return true
            }

            override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                super.onPageStarted(view, url, favicon)
                if (!url.isNullOrBlank()) urlInput.setText(url)
                updateNavButtons()
            }

            override fun onPageFinished(view: WebView?, url: String?) {
                super.onPageFinished(view, url)
                if (!url.isNullOrBlank()) {
                    urlInput.setText(url)
                    getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                        .edit()
                        .putString(KEY_LAST_URL, url)
                        .apply()
                }
                updateNavButtons()
            }

            override fun onReceivedSslError(view: WebView?, handler: SslErrorHandler?, error: SslError?) {
                // 校内教务系统常见自签名 / 过期证书，直接继续加载
                handler?.proceed()
            }

            override fun onReceivedError(view: WebView?, request: WebResourceRequest?, error: WebResourceError?) {
                super.onReceivedError(view, request, error)
                if (request?.isForMainFrame == true) {
                    statusText.text = "页面加载失败，请检查网址或网络"
                }
            }
        }

        webView.webChromeClient = object : WebChromeClient() {
            override fun onProgressChanged(view: WebView?, newProgress: Int) {
                if (newProgress >= 100) {
                    progressBar.visibility = View.GONE
                } else {
                    progressBar.visibility = View.VISIBLE
                    progressBar.progress = newProgress
                }
            }

            override fun onReceivedTitle(view: WebView?, title: String?) {
                if (!title.isNullOrBlank() && title != "about:blank") {
                    statusText.text = title
                }
            }
        }
    }

    private fun updateNavButtons() {
        if (!::webView.isInitialized || !::backButton.isInitialized) return
        backButton.alpha = if (webView.canGoBack()) 1f else 0.3f
        forwardButton.alpha = if (webView.canGoForward()) 1f else 0.3f
    }

    private fun navigateToInput() {
        val url = normalizeUrl(urlInput.text.toString())
        if (url.isBlank()) {
            Toast.makeText(this, "请先输入教务系统网址", Toast.LENGTH_SHORT).show()
            return
        }
        hideKeyboard()
        urlInput.clearFocus()
        webView.loadUrl(url)
    }

    /**
     * 补全协议：未写协议时默认走 http，正方教务站点多为 http 或会自动跳转 https。
     */
    private fun normalizeUrl(input: String): String {
        val s = input.trim()
        if (s.isEmpty()) return ""
        if (s.startsWith("http://", true) || s.startsWith("https://", true)) return s
        if (s.startsWith("//")) return "https:$s"
        return "http://$s"
    }

    private fun hideKeyboard() {
        val imm = getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager
        imm.hideSoftInputFromWindow(urlInput.windowToken, 0)
    }

    // ------------------------------ 解析课表 ------------------------------

    inner class ParseBridge {
        @JavascriptInterface
        fun onParseResult(json: String?) {
            mainHandler.post { handleParseResult(json ?: "") }
        }
    }

    private fun loadParserCode(): String {
        parserCode?.let { return it }
        val code = assets.open("zf-parser.js").bufferedReader(Charsets.UTF_8).use { it.readText() }
        parserCode = code
        return code
    }

    private fun startParse() {
        if (parsing) return
        if (webView.url.isNullOrBlank()) {
            Toast.makeText(this, "请先在浏览器中打开教务系统课表页面", Toast.LENGTH_SHORT).show()
            return
        }
        val code = try {
            loadParserCode()
        } catch (e: Exception) {
            Toast.makeText(this, "解析脚本读取失败", Toast.LENGTH_SHORT).show()
            return
        }

        parsing = true
        pendingResultJson = null
        parseButton.isEnabled = false
        parseButton.alpha = 0.6f
        parseButton.text = "解析中…"
        statusText.text = "正在解析当前页面课程表…"
        hideKeyboard()

        parseTimeout?.let { mainHandler.removeCallbacks(it) }
        val timeout = Runnable {
            if (parsing) {
                completeParsing()
                statusText.text = "解析超时"
                showMessage(
                    "解析超时",
                    "未能在规定时间内完成解析。请确认已打开正方教务的「我的课表」页面，等待课表加载完成后再试。"
                )
            }
        }
        parseTimeout = timeout
        mainHandler.postDelayed(timeout, PARSE_TIMEOUT_MS)

        val invoke = """
            (function () {
              function report(result) {
                try { window.ZfBridge.onParseResult(JSON.stringify(result)); } catch (e) {}
              }
              try {
                if (typeof window.__parseZfSchedule !== 'function') {
                  report({ ok: false, message: '解析脚本未正确注入，请刷新页面后重试。' });
                  return;
                }
                window.__parseZfSchedule().then(report, function (err) {
                  report({ ok: false, message: '解析出错：' + (err && err.message ? err.message : String(err)) });
                });
              } catch (err) {
                report({ ok: false, message: '解析出错：' + (err && err.message ? err.message : String(err)) });
              }
            })();
        """.trimIndent()

        // 注意用分号分隔，避免脚本末尾的 IIFE 调用与后续代码粘连
        webView.evaluateJavascript(code + ";\n" + invoke, null)
    }

    private fun handleParseResult(json: String) {
        if (!parsing) return
        completeParsing()

        val result = try {
            JSONObject(json)
        } catch (e: Exception) {
            null
        }
        if (result == null) {
            statusText.text = "解析失败"
            showMessage("解析失败", "解析结果格式异常，请重试。")
            return
        }
        if (!result.optBoolean("ok", false)) {
            val message = result.optString("message").ifBlank { "未找到课程数据，请确认已进入课表页面。" }
            statusText.text = "未解析到课程"
            showMessage("解析失败", message)
            return
        }
        val courses = result.optJSONArray("courses")
        val count = courses?.length() ?: 0
        if (count == 0) {
            statusText.text = "未解析到课程"
            showMessage("解析失败", "没有识别到任何课程，请确认课表已显示在页面上。")
            return
        }

        pendingResultJson = json
        statusText.text = "已识别 $count 门课程，等待确认"

        val dayNames = arrayOf("", "周一", "周二", "周三", "周四", "周五", "周六", "周日")
        val sourceText = if (result.optString("source") == "api") "已读取教务课表数据" else "已识别页面课表"
        val preview = StringBuilder()
        preview.append("共识别到 ").append(count).append(" 门课程（").append(sourceText).append("）\n\n")
        val limit = minOf(count, 6)
        for (i in 0 until limit) {
            val c = courses?.optJSONObject(i) ?: continue
            val day = c.optInt("day", 0)
            val start = c.optInt("start", 0)
            val end = c.optInt("end", start)
            val room = c.optString("room")
            preview.append("· ").append(c.optString("name")).append("  ")
                .append(if (day in 1..7) dayNames[day] else "")
                .append(" 第").append(start).append("-").append(end).append("节")
            if (room.isNotBlank()) preview.append("  ").append(room)
            preview.append("\n")
        }
        if (count > limit) {
            preview.append("… 以及另外 ").append(count - limit).append(" 门课程\n")
        }
        preview.append("\n导入后将替换首页现有的课程表。")

        AlertDialog.Builder(this)
            .setTitle("确认导入课表")
            .setMessage(preview.toString().trim())
            .setCancelable(false)
            .setNegativeButton("取消") { dialog, _ ->
                pendingResultJson = null
                statusText.text = "已取消导入"
                dialog.dismiss()
            }
            .setPositiveButton("导入到首页") { dialog, _ ->
                val data = Intent().putExtra(EXTRA_RESULT_JSON, pendingResultJson)
                setResult(RESULT_OK, data)
                dialog.dismiss()
                finish()
            }
            .show()
    }

    private fun completeParsing() {
        parsing = false
        parseTimeout?.let { mainHandler.removeCallbacks(it) }
        parseTimeout = null
        parseButton.isEnabled = true
        parseButton.alpha = 1f
        parseButton.text = "解析课表"
    }

    private fun showMessage(title: String, message: String) {
        AlertDialog.Builder(this)
            .setTitle(title)
            .setMessage(message)
            .setPositiveButton("知道了", null)
            .show()
    }

    companion object {
        const val EXTRA_RESULT_JSON = "extra_result_json"
        const val EXTRA_URL = "extra_url"
        private const val PREFS_NAME = "course_timetable_prefs"
        private const val KEY_LAST_URL = "last_url"
        private const val PARSE_TIMEOUT_MS = 25000L
    }
}