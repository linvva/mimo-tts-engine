# 开发文档

本文档记录 Mimo TTS Engine 的开发环境、依赖、构建、签名、版本号和发布规则。普通用户使用说明请看根目录 `README.md`。

## 技术栈

- Kotlin `2.4.0`
- Android Gradle Plugin `9.4.1`
- Gradle wrapper `9.8.0`
- Jetpack Compose BOM `2026.06.01`
- Material 3 `1.5.0-alpha23`
- DataStore Preferences `1.2.0`
- AndroidX Media3 Common `1.11.2`（Sonic）
- OkHttp `5.3.2`
- kotlinx.serialization JSON `1.9.0`
- kotlinx.coroutines Android `1.10.2`
- Haze `2.0.1`（core、blur、glass；Glass API 为实验性 API）
- Compose UI / UI Test `1.12.1`（与 Haze 所需版本对齐）

主要 Android 配置：

- `applicationId`: `io.github.linvva.mimottsengine`
- `namespace`: `io.github.linvva.mimottsengine`
- `minSdk`: `30`
- `targetSdk`: `37`
- `compileSdk`: `37`
- `versionName`: `0.2.2`
- `versionCode`: `9`

默认音频参数：

- 采样率：`24000Hz`
- 声道：单声道
- 编码：`PCM_16BIT`

## 本地开发

推荐使用 Windows + Android Studio 打开仓库根目录，等待 Gradle Sync 完成后运行 App。

Debug 与 Release 使用不同的应用 ID，可同时安装在同一台手机上。在 Android Studio 的 Build Variants 中选择 `debug` 运行开发版。

| 构建类型 | 应用 ID | 应用与 TTS 引擎名称 | 快捷开关名称 | 签名 |
| --- | --- | --- | --- | --- |
| Debug | `io.github.linvva.mimottsengine.debug` | `Mimo TTS Engine (Debug)` | `Mimo HTTP (Debug)` | 默认 Debug keystore |
| Release | `io.github.linvva.mimottsengine` | `Mimo TTS Engine` | `Mimo HTTP` | Release keystore |

两版分别保存 API Key、音色、语速及上次选中的标签页，新 Debug 首次安装需要单独配置。更新 Debug 不会覆盖 Release 的安装或设置。

两版 HTTP 服务都绑定 `127.0.0.1:8765`，需要交替运行。切换版本时，先停止当前版本的 HTTP 服务，再启动另一版；端口已被占用时会显示启动错误，不会自动更换端口。

Debug 构建：

```bash
./gradlew :app:assembleDebug
```

Release 构建：

```bash
./gradlew :app:assembleRelease
```

Release 构建会启用 R8 与资源裁剪：

- `isMinifyEnabled = true`
- `isShrinkResources = true`
- `proguard-android-optimize.txt`
- `app/proguard-rules.pro`

如果在 WSL 中构建，需要确保 Android SDK 路径使用 WSL 路径。例如：

```properties
sdk.dir=/mnt/c/Users/<you>/AppData/Local/Android/Sdk
```

也可以临时指定环境变量：

```bash
ANDROID_HOME=/mnt/c/Users/<you>/AppData/Local/Android/Sdk \
ANDROID_SDK_ROOT=/mnt/c/Users/<you>/AppData/Local/Android/Sdk \
./gradlew :app:assembleDebug
```

`local.properties` 是本机配置文件，不应提交到仓库。

## 签名

Release APK 必须使用 release keystore 签名。keystore、密码和本机签名配置不得提交。

忽略文件包括：

- `keystore.properties`
- `*.jks`
- `*.keystore`
- `local.properties`

本地 release 构建需要以下环境变量：

```bash
ANDROID_KEYSTORE_PATH=/path/to/release.jks
ANDROID_KEYSTORE_PASSWORD=your-store-password
ANDROID_KEY_ALIAS=your-key-alias
ANDROID_KEY_PASSWORD=your-key-password
```

GitHub Actions 发布使用仓库 Secrets：

- `ANDROID_KEYSTORE_BASE64`
- `ANDROID_KEYSTORE_PASSWORD`
- `ANDROID_KEY_ALIAS`
- `ANDROID_KEY_PASSWORD`

`ANDROID_KEYSTORE_BASE64` 是 release keystore 文件的 base64 内容。

## GitHub Actions 发布

Release workflow 显式安装 `platform-tools`，不安装已不可用的旧 `tools` 包，由 tag 触发：

```bash
git tag -a v0.2.2 -m "v0.2.2"
git push origin v0.2.2
```

流程：

1. GitHub Actions 解码 release keystore。
2. 执行 `./gradlew :app:assembleRelease`。
3. 将 APK 重命名为 `mimo-tts-engine-v<version>.apk`。
4. 创建 GitHub Release。
5. tag 中包含 `-beta.` 时自动标记为 pre-release。

当前目标为稳定版：Tag 和 Release 标题为 `v0.2.2`，签名 APK 为 `mimo-tts-engine-v0.2.2.apk`，不标记 pre-release。版本代码修改不等于已提交、推送、创建 Tag 或发布；这些操作在实际发布时执行。

注意：workflow 必须先合入 `main`，再推送 tag。tag 只会运行该 tag 所在 commit 中已经存在的 workflow。

## 版本号规则

项目使用 SemVer 风格版本号，并在正式版前使用 beta 版本。

规则：

- `versionName` 必须与 Git tag 去掉 `v` 后一致。
- `versionCode` 必须永远递增，不复用。
- 测试版使用 `beta.x`，例如 `0.1.0-beta.1`、`0.1.0-beta.2`。
- 正式版不带后缀，例如 `0.2.0`。
- 已经发布的 tag 不覆盖；如果发布有问题，递增到新版本。

示例：

```text
versionName        versionCode   Git tag
0.1.0-beta.1      1             v0.1.0-beta.1
0.1.0-beta.2      2             v0.1.0-beta.2
0.1.0-beta.3      3             v0.1.0-beta.3
0.1.0-beta.4      4             v0.1.0-beta.4
0.1.0-beta.5      5             v0.1.0-beta.5
0.1.0-beta.6      6             v0.1.0-beta.6
0.2.0             7             v0.2.0
0.2.1             8             v0.2.1
0.2.2             9             v0.2.2
```

## 开发规范

- 不提交 `.idea/`、`.gradle/`、`.serena/`、`local.properties`。
- 不提交 `app/build/`、`app/debug/`、`app/release/` 等构建产物。
- 不提交 keystore、签名密码、API Key、设备序列号或本机路径。
- API Key 只通过 App 设置页保存到本地 DataStore。
- 业务代码尽量保持小步修改，避免无关重构。
- 改动发布配置时，同步检查 `app/build.gradle.kts`、tag、Release 标题和 APK 文件名。

## 关键行为说明

页面恢复：

- 普通启动及长按快捷开关进入 App 时，恢复上次选中的 TTS、HTTP 或设置标签页。
- 在现有 DataStore 中使用 `last_selected_tab` 保存稳定标识 `tts`、`http`、`settings`。
- 首次设置和标签记录加载完成后才初始化页面，在页面切换完成后保存标签。
- 没有有效标签记录时，已配置 API Key 默认进入 TTS，否则进入设置页。
- 配置加载或编辑 API Key 不会强制切换标签页，不新增滚动位置持久化。

纯符号段落：

- 设置页统一控制系统 TTS、HTTP 和 App 内试听的本地静音开关与停顿时长。
- 纯符号文本在请求 MiMo 前返回本地静音；系统 TTS 分块输出 PCM16，停止朗读时响应取消。
- 默认开启，停顿默认 300 毫秒，支持 0～10000 毫秒；关闭后保留时长并恢复 MiMo 合成。

系统 TTS 路径：

- 使用 Mimo 流式 SSE。
- 请求 `audio.format = "pcm16"`。
- 读取 `choices[0].delta.audio.data`。
- 系统 TTS 和页内试听都以 1× 请求 MiMo，保留音色和风格提示词。系统 TTS 将引擎语速乘以 `(speechRate / 100f).coerceIn(0.5f, 2f)`，试听只使用引擎语速。
- 解码后的 PCM16 由每次请求独立的 Media3 Sonic 处理器流式变速，保持音高。正常结束时输出尾音，取消时丢弃剩余音频。1× 和本地纯符号停顿直接输出。
- 系统通过 `SynthesisCallback.audioAvailable()` 接收音频，页内试听使用 `AudioTrack`。

本地 HTTP 路径：

- 默认绑定 `127.0.0.1:8765`。
- `GET /health` 返回健康状态。
- `GET /tts?text=...&speed=...&voice=...&stream=1` 返回 chunked `audio/aac`；省略 `stream` 或 `stream=0` 返回完整 `audio/wav`。
- 流式路径用 MiMo SSE PCM16，经 MediaCodec 编码为 24 kHz、单声道、AAC-LC 64 kbps ADTS；WAV 使用 MiMo 非流式接口。
- 两条路径共享 2 个上游合成配额，同参流式请求通过私有临时文件共享合成与编码。
- 请求包含排队的总超时为 180 秒，上游连续 30 秒无数据终止；停止服务会取消任务并关闭连接。
- 完成的流式结果保留 60 秒，完成缓存上限 32 MiB；失败立即移出缓存，停止服务时清理。
- 固定源 ID：Release `87650001`、Debug `87650002`；每次复制更新 `lastUpdateTime`。
- 语速、升级步骤和自动检查见 [HTTP 适配说明](http-tts.md)。

后台保活：

- 系统 TTS 合成期间使用 `mediaPlayback` 前台服务。
- 本地 HTTP 服务运行期间使用 `specialUse` 前台服务，并声明用户控制的本地 HTTP TTS 服务用途。
- 朗读期间持有 `PARTIAL_WAKE_LOCK`。
- Android 14+ 需要声明对应前台服务类型权限。

## 界面风格

经典 / 液态玻璃的组件范围、偏好存储和渲染约定见 [界面风格](ui-styles.md)。默认经典，两个构建变体分别保存外观选择。
