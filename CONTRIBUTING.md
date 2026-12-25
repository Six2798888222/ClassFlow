# 贡献指南

感谢你愿意改进 ClassFlow。提交前请先看下面几条，能省下很多来回。

## 提 Issue

- **解析失败类问题**：请附上教务系统类型（正方新版 `jwglxt` / 其他）、页面 URL 的**域名结构**（可把学校名替换成 `xxx`），以及课表页 HTML 的**脱敏片段**（删掉姓名、学号、班级等个人信息）。没有 HTML 基本无法定位，因为各校页面结构差异很大。
- 请说明 Android 版本、设备型号、应用版本。
- 一个 issue 只描述一个问题。

## 提交 PR

1. 从 `main` 切出分支，命名建议 `feat/xxx`、`fix/xxx`。
2. 改动范围尽量单一，不要顺手重排无关代码。
3. **改了 `web/` 下的源码，必须重新构建并提交产物**，否则 APK 里跑的还是旧页面：
   ```bash
   cd web && npm ci && npm run build
   ```
4. 改了 `app/src/main/assets/zf-parser.js`，务必跑单测：
   ```bash
   cd tests && npm ci && npm test
   ```
   新增解析能力时，请在 `tests/parser.test.mjs` 里补对应用例（模拟 HTML 片段）。
5. 提交信息用 Conventional Commits：`feat: 支持周次为奇偶周的课程`、`fix: 修复跨学期解析为空`。
6. 不要提交 `build/`、`node_modules/`、`*.apk`、`local.properties`（`.gitignore` 已覆盖）。

## 代码风格

- Kotlin 遵循官方风格（`kotlin.code.style=official`），4 空格缩进。
- 前端 2 空格缩进，Vue 3 `<script setup>` 写法，无 ESLint 强制要求但请保持一致。
- JS 里对教务返回的字段一律按「可能为空、可能是数组也可能是单值」处理——这是正方接口的常见坑。

## 新增教务系统支持

`zf-parser.js` 目前只实现正方新版。若要扩展，建议保持其导出契约不变（返回统一结构的课程数组），把厂商差异收敛在内部，这样 `BrowserActivity` 和测试都无需改动。
