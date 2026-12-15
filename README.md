# Shiroha Quiz — 个人分支构建归档

这是 **`ablikim-gt` 个人分支**的代码与构建镜像，只收录本分支自己打出来的包，不镜像、不转存任何上游 Release。

- 主线分支：`feature/ai-auto-refactor`（Kotlin + Jetpack Compose 原生 Android 实现）
- 每个版本对应一个 tag + Release，Release 里挂 **APK + 当轮 `DELIVERY_REPORT.md`**
- 全部为 **Debug 构建、仅 `arm64-v8a`**，用于自测留存，不提供担保

代码基线来自 GPL-3.0 项目的公开代码；本分支的改动、构建与文档由本仓库维护。许可与第三方组件说明见 `LICENSE`、`THIRD_PARTY_NOTICES.md`。

---

## 版本归档

按时间倒序，每个 Release 都带完整的变更说明与测试数据（见附件报告）。

| 版本 | 内容要点 | versionCode / versionName | APK 大小 | SHA-256 |
|---|---|---|---|---|
| [`v0.9.22-native-r12.4`](https://github.com/ablikim-gt/shiroha-quiz/releases/tag/v0.9.22-native-r12.4) | 识别结果导出 md + docx + 每文档独立 `image/` 目录；结果迁出 `inbox/` 到专用 `ocr/`；新增「导出格式」开关 | 224 / `0.9.22` | 29,028,722 | `1c6a9977d6154202afc812806f6d3dfb54138127574cb64d4ba821ac054f0aa7` |
| [`v0.9.21-native-r12.3`](https://github.com/ablikim-gt/shiroha-quiz/releases/tag/v0.9.21-native-r12.3) | 修复 MinerU 文件名净化正则的字符类未闭合崩溃；失败链路补全日志与 `flush()`；崩溃处理器前移到 `attachBaseContext` | 223 / `0.9.21` | 29,049,314 | `d3f1d133eef2e1de1d0896d0d4fa4832d6a9272f14686f8a7c784f10f07ecdc5` |
| [`v0.9.20-native-r12.2`](https://github.com/ablikim-gt/shiroha-quiz/releases/tag/v0.9.20-native-r12.2) | 拆分超大 `ImportScreen` 解决 ART 校验失败；导航加崩溃守护 | 222 / `0.9.20` | 28,994,842 | `a890f7f7f8bb0eaa94abf105c09d187de6aeefaec812cbf77d6feccd16cb863c` |

安装前先校验：

```
sha256sum Shiroha_Quiz_AI_Optimized_arm64-v8a.apk
```

## 分支自测方法

```bash
git clone git@github.com:ablikim-gt/shiroha-quiz.git
cd shiroha-quiz/apps/android
./gradlew testNativeDebugUnitTest   # 单元测试
./gradlew assembleNativeDebug       # 产出 debug APK
```

## 许可与合规

- 代码沿用 **GPL-3.0**（`LICENSE`）：允许再分发与修改，须随附完整许可与版权声明——本仓库已随附。
- 第三方组件许可见 `THIRD_PARTY_NOTICES.md`（Compose/AndroidX 等 Apache-2.0、KaTeX MIT 等）。
- MinerU 仅通过其官方 API 调用，**未打包其代码**，因此不触发其 AGPL 分发义务。
- 本仓库不转存上游构建产物，`Releases` 里的 APK 均由本分支自行编译产出。
