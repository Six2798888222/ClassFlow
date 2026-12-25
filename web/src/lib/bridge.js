/**
 * Android 原生桥接：由 MainActivity 通过 addJavascriptInterface 注入 window.AndroidBridge。
 * 浏览器 / 开发环境下桥不存在，页面会给出提示。
 */
export function hasAndroidBridge() {
  return (
    typeof window !== 'undefined' &&
    !!window.AndroidBridge &&
    typeof window.AndroidBridge.openBrowser === 'function'
  )
}

export function openAcademicBrowser() {
  if (!hasAndroidBridge()) return false
  try {
    window.AndroidBridge.openBrowser()
    return true
  } catch (e) {
    return false
  }
}

/**
 * 把当前课程表快照同步给 Android 原生侧，用于刷新桌面小组件。
 * 浏览器预览环境下忽略。
 */
export function syncWidgetState(payload) {
  if (
    typeof window === 'undefined' ||
    !window.AndroidBridge ||
    typeof window.AndroidBridge.updateWidgetState !== 'function'
  ) {
    return false
  }
  try {
    window.AndroidBridge.updateWidgetState(JSON.stringify(payload))
    return true
  } catch (e) {
    return false
  }
}