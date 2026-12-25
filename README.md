# ClassFlow

一个轻量的 Android 课程表应用：在应用内打开学校教务系统完成登录，一键解析课表，数据只保存在手机本地，并通过**桌面小组件**和**上课提醒**随时查看。

针对**正方新版教务系统（`jwglxt`）**做了专门适配，不依赖任何第三方后端服务。

> 本项目与正方软件、任何高校均无关联，仅供学习交流使用。请使用本人账号登录。

---

## 功能

- **一键导入课表**：内置浏览器输入教务系统网址 → 登录 → 点击「解析课表」，自动提取课程并回填。
- **双解析策略**：优先调用课表接口 `xskbcx_cxXsKb.html?gnmkdm=N2151`（返回 JSON，字段稳定）；接口不可用时回退解析页面表格 DOM，并自动扫描同源 iframe。
- **本地优先**：账号密码不经过本应用，课表与设置仅保存在设备本地，无任何联网上报。
- **4 种桌面小组件**：4×2 今日课程、2×2 紧凑今日、4×4 完整今日、整周课表。
- **上课提醒**：按课程时间提前通知；系统重启、修改时间或时区后自动重建。
- **手动编辑**：课程增删改、自定义节次时间表，导入失败也能用。

<!--
## 界面预览

截图请放在 docs/screenshots/ 下，然后取消本段注释并改成实际文件名：

| 首页 | 今日小组件 | 周课表小组件 |
| --- | --- | --- |
| ![](docs/screenshots/home.png) | ![](docs/screenshots/widget-today.png) | ![](docs/screenshots/widget-week.png) |
-->

## 环境要求

| 依赖 | 版本 |
| --- | --- |
| JDK | 17（AGP 9.x 强制要求） |
| Android SDK | Platform 36（`compileSdk = 36`），minSdk 24 |
| Gradle | 9.1，由 wrapper 自动下载，无需手动安装 |
| Node.js | 18+（仅在需要重新构建前端时使用） |
| Python | 3.8+（仅在需要运行 mock 教务服务时使用） |

## 构建

### 1. 构建前端（可选）

仓库已提交构建好的前端产物 `app/src/main/assets/www/`，**只改 Android 侧时跳过这一步即可**。修改了 `web/` 下的代码后需要重新构建：

```bash
cd web
npm ci
npm run build          # 产物直接输出到 ../app/src/main/assets/www
```

### 2. 构建 APK

用 Android Studio 打开仓库根目录直接运行，或使用命令行：

```bash
# Windows
gradlew.bat assembleDebug

# macOS / Linux
chmod +x gradlew && ./gradlew assembleDebug
```

产物路径：`app/build/outputs/apk/debug/app-debug.apk`

> `local.properties`（含本机 SDK 绝对路径）不入库。Android Studio 会自动生成；纯命令行构建请设置环境变量 `ANDROID_HOME`，或在根目录新建 `local.properties` 写入 `sdk.dir=<你的 SDK 路径>`。

> `gradle/wrapper/gradle-wrapper.properties` 中默认使用腾讯云 Gradle 镜像以加速国内下载。若在海外网络或 CI 中下载缓慢/失败，可将其中的 `distributionUrl` 换回官方地址：
> `https\://services.gradle.org/distributions/gradle-9.1.0-bin.zip`（`distributionSha256Sum` 无需修改）。

## 本地调试（不需要真实教务账号）

仓库内置了一个假的教务服务器，用于端到端验证登录、解析、小组件全链路：

```bash
python mock-jwxt/server.py 8000
```

| 访问方式 | 地址 |
| --- | --- |
| 电脑浏览器 | `http://127.0.0.1:8000/jwglxt/xtgl/login_slogin.html` |
| Android 模拟器 | `http://10.0.2.2:8000/jwglxt/xtgl/login_slogin.html` |
| 真机（同一局域网） | `http://<电脑内网IP>:8000/jwglxt/xtgl/login_slogin.html` |

登录页、首页 iframe、课表页均已模拟；课表接口仅在 `xnm=2026&xqm=3`（2026-2027 学年第一学期）时返回 `mock-jwxt/kb.json` 中的课程，其余学期返回空列表，用于验证「该学期无课」的分支。

## 测试

解析器有独立单测（Node + jsdom，直接加载 `app/src/main/assets/zf-parser.js`）：

```bash
cd tests
npm ci
npm test
```

## 项目结构

```
.
├── app/                                  # Android 应用模块
│   └── src/main/
│       ├── assets/
│       │   ├── zf-parser.js              # 注入教务页面的课表解析脚本
│       │   └── www/                      # 前端构建产物（由 web/ 生成，已入库）
│       ├── kotlin/com/course/timetable/
│       │   ├── MainActivity.kt           # 首页：加载 Web UI + JS 桥
│       │   ├── BrowserActivity.kt        # 内置浏览器：登录 + 注入解析脚本
│       │   └── widget/                   # 桌面小组件、提醒调度、数据仓库
│       └── res/                          # 布局、图标、小组件描述
├── web/                                  # Vue 3 + Vite 前端源码
│   └── src/
│       ├── App.vue                       # 页面骨架与导入流程
│       ├── components/                   # 课表网格、课程编辑、设置面板
│       └── lib/                          # 存储、桥接、时间与颜色工具
├── mock-jwxt/                            # 本地假教务服务器
├── tests/                                # 解析器单元测试
└── gradle/                               # wrapper 与版本目录
```

## 隐私说明

- **不收集任何数据**，应用无自建服务端，不上传课表、学号或账号信息。
- 登录过程在系统 WebView 内完成，**账号密码由教务页面自己处理，应用不读取、不保存**；`SharedPreferences` 中仅保存「上次访问的教务网址」。
- 课表与个性化设置保存在应用内 WebView 的 `localStorage`，卸载应用即清除。
- 首次进入教务系统需输入网址（不内置任何学校域名）。

## 已知限制

- 仅适配**正方新版（`jwglxt`）**页面结构。部分学校改版或用其他厂商系统（强智、URP、青果等）时会解析失败，需要扩展 `zf-parser.js`。
- 教务系统若为纯 HTTPS + 自签证书，可能受 WebView 证书策略影响。
- 未实现多学期历史课表切换。

## 免责声明

1. 本项目为个人学习作品，与**正方软件股份有限公司**及**任何高等院校**无任何隶属或合作关系。
2. 应用需使用你**本人**的账号登录学校教务系统，请遵守所在学校的网络与信息系统使用规定；不得用于爬取他人数据、绕过认证或任何违规用途。
3. 解析逻辑依赖教务页面的公开结构，可能因学校改版而失效，作者不对可用性作任何保证。
4. 使用本软件产生的一切后果由使用者自行承担。

## 许可证

[MIT](LICENSE)
