# 听书

基于旧版“小听书”UI/UX 重新开发的 Android 听书应用。项目只保留“发现 / 书架 / 设置”三栏，不包含电台；旧 APK 和旧书源仅作为交互与解析路线参考。

技术栈：Kotlin、Jetpack Compose、Media3、OkHttp、Jsoup、Room、WebView。

## 当前能力

- 从 GitHub 在线 V2 `book.json` 加载、启停和切换默认书源；在线失败时回退最近成功快照和 APK 内置配置。
- 根据书源规则展示分类、搜索书籍、解析详情与分页目录。
- 静态解析 iframe/播放器脚本；失败后使用隐藏 WebView 捕获动态真实媒体请求。
- 将媒体 URL、Referer、Cookie、User-Agent 一并交给 Media3 播放。
- ExoPlayer 由 `MediaSessionService` 唯一持有，支持后台、熄屏和最近任务移除后继续播放。
- MediaStyle 通知、锁屏播放卡片和系统媒体键可控制播放/暂停、上一章/下一章并返回 App。
- 完整目录由播放服务持有，当前章播完后会按需解析下一章；Activity 被移除后仍可跨章。
- 播放列表、上一章/下一章、快退/快进、进度拖动和倍速控制。
- 书架与历史记录使用 Room 持久化；后台服务每 5 秒保存进度，历史点击可恢复章节和播放位置。
- 详情页、播放器、搜索页和设置页按旧版紧凑浅色布局还原。

## 书源

远程配置默认读取：

```text
https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json
```

当前远程配置只包含麒麟听书 `qilin70`。App 启动时先下载并校验 V2 配置，成功后原子保存为最近可用快照；网络失败、HTTP 异常或 JSON 校验失败时不会覆盖快照。协议结构见 [docs/source-protocol-v2.md](docs/source-protocol-v2.md)。

## 构建与安装

```zsh
cd /Users/long/Documents/CodexProjects/book/new
export ANDROID_HOME="$HOME/Library/Android/sdk"
JAVA_HOME=$(/usr/libexec/java_home -v 17) ./gradlew :app:testDebugUnitTest :app:assembleDebug
adb -s wsvwypiz7xwslvl7 install -r app/build/outputs/apk/debug/app-debug.apk
```

APK：`app/build/outputs/apk/debug/app-debug.apk`

## 2026-08-14 实测

- Redmi Note 8 Pro 真机安装、启动和三栏导航正常。
- GitHub 远程配置为 V2 单源 `qilin70`，70ts 当前分类页解析为有声小说 11 项、长篇评书 9 项、排行榜 9 项。
- 《四九城往事》详情封面、671 页目录、真实媒体解析和 Media3 播放已通过；首章时长 `6:20`，MediaSession 为 `PLAYING`。
- 历史记录从 `64%` 恢复到 `12:51 / 19:39`，播放后更新到 `67%`，第二次恢复为 `13:19 / 19:39`，未出现进度倒退。
- 后台播放实测：Home 后位置持续增长；系统媒体键可暂停/恢复；从最近任务移除 App 后，前台服务、MediaSession、通知和声音继续存在。
- 熄屏 10 秒后位置继续增长，锁屏显示当前章节、封面、进度和暂停按钮。
- Activity 被移除后 Room 仍持续落库：`Father and Son` 更新至 `442279 / 1157658`，相邻 `Marseilles-The Arrival` 仍为 100%，未串章。
- 系统上一章/下一章已在 128 章目录真机验证：`Father and Son -> The Catalans -> Father and Son` 均重新解析并进入播放。
- Activity 完全移除后，系统媒体键仍能让 Service 独立解析并切章；另已验证 Service 在章节播完后自动进入下一章。
- 快速连续切章只保留最后目标，离开章节的历史分别落库，旧解析不会覆盖新章节。
- ting55 可捕获动态媒体请求，但 WebView 媒体元素报 `NotSupportedError`；ting8 当前受 Cloudflare 520/444；起点需要滑块验证；酷狗需要登录。

## 已知边界

- 当前目录保存在 App 进程内；不在进程被系统杀死或手机重启后自动恢复播放。动态签名 URL、Cookie 和 Header 不能直接长期持久化，恢复前需要重新取得目录并解析章节。
- 自定义书源可能使用 HTTP 页面或从 HTTPS 页面下发 HTTP 媒体 CDN，因此 Manifest 与隐藏 WebView 暂时保留明文/混合媒体能力。WebView 禁止文件、content、intent 等协议，不暴露 Native JavaScript 接口，也不忽略 TLS 错误。
- 动态站点是否可播放会随反爬、登录要求、签名和 CDN 网络状态变化；书源管理中的“启用”只表示参与解析，不代表站点永久可用。

## 目录

```text
app/src/main/java/com/tingshu/app/
├── core/network       # 网络与字符集
├── core/source        # V2 在线书源仓储、分类/详情、静态与 WebView 音频解析
├── core/player        # Media3 播放服务、Session、Controller 与后台历史落库
├── data               # 模型与 Room 数据库
└── ui                 # 三栏、搜索、详情、播放器和设置
```
