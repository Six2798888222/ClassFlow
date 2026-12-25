package com.course.timetable

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import android.widget.Toast
import com.course.timetable.widget.ClassReminderScheduler
import com.course.timetable.widget.WidgetStore
import java.io.ByteArrayInputStream

/**
 * 首页：承载 Vue 3 + Vite 构建的课程表页面（app/src/main/assets/www）。
 * 通过 JS 桥为页面提供「打开内置浏览器导入课表」能力。
 *
 * 说明：Vite 产物使用 ES Module，file:// 源下会被 WebView 拦截，因此这里通过
 * shouldInterceptRequest 把 https://appassets.androidplatform.net/assets/... 映射到 assets 目录。
 */
class MainActivity : Activity() {

    private lateinit var webView: WebView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Android 15+ 强制全面屏（edge-to-edge），内容会延伸到状态栏/导航栏下方，
        // 这里手动消费系统栏 inset，避免顶部「课程表」标题与通知栏重叠。
        val root = FrameLayout(this).apply { setBackgroundColor(Color.parseColor("#F4F6FB")) }
        val statusScrim = View(this).apply { setBackgroundColor(Color.parseColor("#EDF1FF")) }
        root.addView(
            statusScrim,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                0
            ).apply { gravity = Gravity.TOP }
        )
        webView = WebView(this)
        root.addView(
            webView,
            FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT,
                FrameLayout.LayoutParams.MATCH_PARENT
            )
        )
        setContentView(root)
        // 需在 setContentView 之后调用：window.insetsController 依赖已创建的 DecorView
        enableEdgeToEdge()

        // API 30 以下由系统自动避让系统栏，无需额外处理
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            root.setOnApplyWindowInsetsListener { _, insets ->
                val bars = insets.getInsets(
                    WindowInsets.Type.systemBars() or
                        WindowInsets.Type.displayCutout() or
                        WindowInsets.Type.ime()
                )
                statusScrim.layoutParams = statusScrim.layoutParams.apply { height = bars.top }
                val lp = webView.layoutParams as FrameLayout.LayoutParams
                if (lp.topMargin != bars.top || lp.bottomMargin != bars.bottom) {
                    lp.topMargin = bars.top
                    lp.bottomMargin = bars.bottom
                    webView.layoutParams = lp
                }
                insets
            }
            root.requestApplyInsets()
        }

        webView.settings.apply {
            javaScriptEnabled = true
            domStorageEnabled = true
            textZoom = 100
        }
        webView.webViewClient = object : WebViewClient() {
            override fun shouldInterceptRequest(view: WebView?, request: WebResourceRequest?): WebResourceResponse? {
                val url = request?.url ?: return super.shouldInterceptRequest(view, request)
                if (url.host == ASSET_HOST) {
                    return serveAsset(url)
                }
                return super.shouldInterceptRequest(view, request)
            }
        }
        webView.webChromeClient = WebChromeClient()
        webView.addJavascriptInterface(AndroidBridge(), "AndroidBridge")

        if (savedInstanceState == null) {
            webView.loadUrl("https://$ASSET_HOST/assets/www/index.html")
        } else {
            webView.restoreState(savedInstanceState)
        }

        setupClassReminders()
    }

    /** 创建通知渠道、申请通知权限并安排下一次上课前 15 分钟提醒 */
    private fun setupClassReminders() {
        ClassReminderScheduler.ensureChannel(this)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            try {
                requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), REQUEST_NOTIFICATION)
            } catch (e: Exception) {
                // 忽略权限申请异常
            }
        }
        ClassReminderScheduler.scheduleNext(this)
    }

    private fun serveAsset(url: Uri): WebResourceResponse {
        var path = url.path ?: "/"
        if (path.startsWith("/assets/")) path = path.removePrefix("/assets/")
        path = path.trimStart('/')
        if (path.isEmpty()) path = "index.html"
        return try {
            val mime = when {
                path.endsWith(".html") -> "text/html"
                path.endsWith(".js") || path.endsWith(".mjs") -> "application/javascript"
                path.endsWith(".css") -> "text/css"
                path.endsWith(".svg") -> "image/svg+xml"
                path.endsWith(".png") -> "image/png"
                path.endsWith(".jpg") || path.endsWith(".jpeg") -> "image/jpeg"
                path.endsWith(".json") -> "application/json"
                path.endsWith(".woff2") -> "font/woff2"
                else -> "application/octet-stream"
            }
            val stream = assets.open(path)
            WebResourceResponse(mime, "utf-8", 200, "OK", mapOf("Cache-Control" to "no-cache"), stream)
        } catch (e: Exception) {
            WebResourceResponse(
                "text/plain",
                "utf-8",
                404,
                "Not Found",
                emptyMap(),
                ByteArrayInputStream(ByteArray(0))
            )
        }
    }

    /**
     * 统一开启 edge-to-edge（API 30+），并设置浅色背景下的深色状态栏/导航栏图标。
     * API 30 以下保持系统默认布局（内容自动避让系统栏）。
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
            window.statusBarColor = Color.parseColor("#EDF1FF")
            window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
        }
    }

    inner class AndroidBridge {
        @JavascriptInterface
        fun openBrowser() {
            runOnUiThread {
                startActivityForResult(
                    Intent(this@MainActivity, BrowserActivity::class.java),
                    REQUEST_IMPORT
                )
            }
        }

        /**
         * 前端把当前课程表快照同步过来，写入本地供桌面小组件读取并立即刷新。
         */
        @JavascriptInterface
        fun updateWidgetState(json: String?) {
            if (json.isNullOrBlank()) return
            try {
                WidgetStore.save(applicationContext, json)
            } catch (e: Exception) {
                // 小组件同步失败不影响主流程
            }
        }
    }

    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == REQUEST_IMPORT && resultCode == RESULT_OK) {
            val json = data?.getStringExtra(BrowserActivity.EXTRA_RESULT_JSON) ?: return
            // 防止 JSON 中的行分隔符破坏 JS 解析
            val safeJson = json.replace("\u2028", "\\u2028").replace("\u2029", "\\u2029")
            // 把内置浏览器解析出的课表交给 Vue 首页保存到 localStorage 并渲染
            webView.post {
                webView.evaluateJavascript(
                    "window.__receiveImportedCourses && window.__receiveImportedCourses($safeJson)",
                    null
                )
                Toast.makeText(this, "课表已导入", Toast.LENGTH_SHORT).show()
            }
        }
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        webView.saveState(outState)
    }

    override fun onDestroy() {
        webView.destroy()
        super.onDestroy()
    }

    companion object {
        private const val REQUEST_IMPORT = 1001
        private const val REQUEST_NOTIFICATION = 1002
        private const val ASSET_HOST = "appassets.androidplatform.net"
    }
}