# 听书

基于旧版“小听书”UI/UX 重新开发的 Android 听书应用。项目只保留“发现 / 书架 / 设置”三栏，不包含电台；旧 APK 和旧书源仅作为交互与解析路线参考。

技术栈：Kotlin、Jetpack Compose、Media3、OkHttp、Jsoup、Room、WebView。

## 当前能力

- 从可编辑的远程 `book.json` 加载、启停和切换默认书源。
- 根据书源规则展示分类、搜索书籍、解析详情与分页目录。
- 静态解析 iframe/播放器脚本；失败后使用隐藏 WebView 捕获动态真实媒体请求。
- 将媒体 URL、Referer、Cookie、User-Agent 一并交给 Media3 播放。
- 播放列表、上一章/下一章、快退/快进、进度拖动和倍速控制。
- 书架与历史记录使用 Room 持久化；历史点击可恢复章节和播放位置。
- 详情页、播放器、搜索页和设置页按旧版紧凑浅色布局还原。

## 书源

远程配置默认读取：

```text
https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json
```

App 还内置 `公共版权书库 (librivox)`，用于提供稳定、公开授权、可直接播放的基准内容。远程中文源可以独立更新，用户可在“设置 -> 我的书源”中启停或切换默认源。

当前解析器仍可导入旧版扁平 `book.json`，但新功能不再受旧格式约束。后续协议方向见 [docs/source-protocol-v2.md](docs/source-protocol-v2.md)：请求、HTML/JSON 响应、分页和音频 resolver 分层建模，避免继续堆叠含义不明确的字符串规则。

## 构建与安装

```zsh
cd /Users/long/Documents/CodexProjects/book/new
export ANDROID_HOME="$HOME/Library/Android/sdk"
JAVA_HOME=$(/usr/libexec/java_home -v 17) ./gradlew :app:testDebugUnitTest :app:assembleDebug
adb -s wsvwypiz7xwslvl7 install -r app/build/outputs/apk/debug/app-debug.apk
```

APK：`app/build/outputs/apk/debug/app-debug.apk`

## 2026-08-13 实测

- Redmi Note 8 Pro 真机安装、启动和三栏导航正常。
- GitHub 远程配置加载后共显示 5 个中文源，加内置 LibriVox 共 6 个源。
- 70ts 发现页可加载分类与书目，详情和分页目录可解析；其当前媒体域 `musicc.ysxs.site` 在现场网络上 TLS/DNS 路径不可用，不能据此宣称中文内容已稳定播放。
- LibriVox 的《Count of Monte Cristo》解析出 128 章；第一章真实 MP3 返回 HTTP 206、`audio/mpeg`，真机 Media3 播放总时长 `19:39`。
- 历史记录从 `64%` 恢复到 `12:51 / 19:39`，播放后更新到 `67%`，第二次恢复为 `13:19 / 19:39`，未出现进度倒退。
- ting55 可捕获动态媒体请求，但 WebView 媒体元素报 `NotSupportedError`；ting8 当前受 Cloudflare 520/444；起点需要滑块验证；酷狗需要登录。

## 已知边界

- 当前未实现 MediaSession 前台服务，锁屏通知栏控制和长时间后台保活仍需补齐。
- 自定义书源可能使用 HTTP 页面或从 HTTPS 页面下发 HTTP 媒体 CDN，因此 Manifest 与隐藏 WebView 暂时保留明文/混合媒体能力。WebView 禁止文件、content、intent 等协议，不暴露 Native JavaScript 接口，也不忽略 TLS 错误。
- 动态站点是否可播放会随反爬、登录要求、签名和 CDN 网络状态变化；书源管理中的“启用”只表示参与解析，不代表站点永久可用。

## 目录

```text
app/src/main/java/com/tingshu/app/
├── core/network       # 网络与字符集
├── core/rule          # 旧书源规则解析
├── core/source        # 书源仓储、分类/详情、静态与 WebView 音频解析
├── core/player        # Media3 播放器
├── data               # 模型与 Room 数据库
└── ui                 # 三栏、搜索、详情、播放器和设置
```
