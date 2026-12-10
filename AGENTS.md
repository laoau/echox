# AGENTS.md

## 项目定位

Echo Music Player（Android 音乐播放器）的 fork。上游 `brahmkshatriya/echo` 已转向 Compose 重写分支，**本仓库停留在旧 XML 版**（ViewBinding + Koin）。本仓库的 remote 是作者自己的镜像 `gitee.com/laoau/echo`，不是上游。

核心增量（约 3000 行 Kotlin）：**App 内 JS 脚本扩展系统**，让用户用 `.js` 脚本接入音源，无需打包 APK。改动几乎全部集中在 `scripting/` 包，其余代码为上游原样。

## 模块边界

- `app/`：Android 应用。XML 布局 + ViewBinding，依赖注入用 **Koin**（`viewModelOf{}`），DI 注册统一在 `app/src/main/java/dev/brahmkshatriya/echo/di/DI.kt`。
- `common/`：KMP 模块（当前仅 `jvm()` target），**纯接口/模型层，不依赖 Koin、不依赖 Android 运行时**。所有扩展接口（`*Client`，在 `common/.../clients/`）和数据模型都在这里，`app` 依赖它。
- 扩展有两套机制，别混淆：
  - **原生扩展** = 独立 APK，`DexLoader` 反射实例化 Kotlin 类（`extensions/repo/DexLoader.kt`）。
  - **JS 扩展** = `.js` 文件，WebView 沙箱执行（`extensions/scripting/`），适配成 `ExtensionClient` 实现（`ScriptExtension.kt`）。

## 构建

- Gradle 9.0.0 wrapper（`./gradlew`），AGP 8.12.2，Kotlin 2.2.10，KSP 2.2.10-2.0.2。
- 构建命令：`./gradlew assembleDebug`。**仓库没有单元测试、没有 lint 任务**，验证靠构建通过 + 人工检查，没有 `test` 可跑。
- `local.properties` 需指定 `sdk.dir`（已被 gitignore）。
- 坑：`compileSdk = 37` 但 AGP 8.12.2 只测到 36，靠 `gradle.properties` 的 `android.suppressUnsupportedCompileSdk=37` 静音；这是为手机 IDE 注入的 `acslogger.aar`（按 API 37 编译）做的妥协，常规 PC 环境可能构建失败。`org.gradle.caching=false` 也是手机 FUSE 存储的绕法。

## 版本号（改构建配置前必读）

`app/build.gradle.kts` 里 `gitCount = 1` 写死，`versionCode` 恒为 1；`gitHash` 手读 `.git/HEAD`，refs 被 pack 进 `packed-refs` 后会静默退回 `0000000`。**发版前必须手动递增 versionCode**，否则无法覆盖安装升级。

## JS 脚本扩展（核心增量，改动需谨慎）

- 关键文件：`app/src/main/java/dev/brahmkshatriya/echo/extensions/scripting/`（引擎/适配/元数据/仓库）+ `ui/extensions/scripting/`（列表/编辑器）。
- 脚本目录：外部 `Android/data/<pkg>/files/scripts/`（优先）+ 内部 `files/scripts/`，同名时外部优先。
- **已知 P0 缺陷**：`ScriptEngine.buildHtml()` 对 `\`、`` ` ``、`$` 做了转义，会破坏用户脚本（正则、模板字符串会出错或静默失效）；只有 `</script>` 需要转义。不要照抄现有转义逻辑。
- 脚本 `@type` 必须是 `MUSIC` 才会进入音乐扩展列表；`ScriptRepository` 未过滤非 MUSIC 类型，非 MUSIC 脚本会在 `Injectable.casted()` 无检查强转时崩溃。
- 脚本运行时错误只写 Logcat（tag `ScriptEngine`），UI 上表现为「首页空白且无报错」——排查要先看 Logcat，别误判为没加载。
- 文档见根目录 `DOCS_SCRIPT_EXTENSIONS.md`（数据模型、JS API、排错表）。根目录 `音乐库示例.js`、`本地音乐示例.js` 是真实脚本示例。
