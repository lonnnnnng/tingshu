# 听书 App 开发进度存档

> 存档时间：2026-08-13
> 项目路径：`deliver/tingshu-new/`
> 用途：基于逆向分析小听书 App 后，用 **Kotlin + Jetpack Compose** 重新开发的新应用

---

## 一、当前状态总览

| 项 | 状态 |
|---|---|
| 工程编译打包 | ✅ BUILD SUCCESSFUL（`app-debug.apk` 20MB） |
| 安装到 Redmi | ✅ 已安装 `com.tingshu.app` |
| 启动 + 底部导航 | ✅ 正常（书架/发现/设置） |
| 书源加载 | ✅ 从 GitHub 加载 book.json（5 个书源）成功 |
| 多书源搜索 | ✅ 麒麟听书网搜"斗破苍穹"出结果（书名/作者/简介/书源名正确） |
| 详情页 + 目录抓取 | ✅ 麒麟显示"共 1 集 / 第0000章_开场" |
| 播放器 UI + 链路 | ✅ 播放页正常，ExoPlayer 能加载（Source error = URL 需解析） |
| **音频地址解析** | ⚠️ **调试中**（麒麟反爬，见第三节） |

## 二、已完成功能（18 个 Kotlin 文件）

```
app/src/main/java/com/tingshu/app/
├── App.kt                          # Application
├── core/
│   ├── rule/RuleParser.kt          # ★书源规则引擎（CSS选择器+属性提取）
│   ├── network/HttpClient.kt       # OkHttp 封装（字符集检测，已强制 HTTP/1.1）
│   ├── source/WebSourceService.kt  # ★书源加载/搜索/详情抓取
│   ├── source/AudioUrlResolver.kt  # ★音频地址解析（调试中）
│   └── player/PlayerManager.kt     # Media3/ExoPlayer 封装
├── data/
│   ├── model/Models.kt             # WebSource/Book/Episode/BookDetail
│   └── db/AppDatabase.kt           # Room（书架 ShelfBook / 历史 History）
└── ui/
    ├── MainActivity.kt
    ├── navigation/TingshuApp.kt + NavState.kt   # 底部导航 + 跨页传书
    ├── shelf/ShelfScreen.kt        # 书架（Room 持久化）
    ├── search/SearchScreen.kt      # 搜索（多书源）
    ├── detail/DetailScreen.kt      # 详情+目录+加入书架
    ├── player/PlayerScreen.kt + PlayerViewModel.kt  # 播放器（全局共享）
    ├── settings/SettingsScreen.kt  # 设置（书源地址可配）
    └── theme/Theme.kt
```

## 三、当前调试中的问题：音频地址解析

### 现状
- 章节链接（麒麟）`https://m.70ts.com/tingshu/10715/29825.html` 是详情页，内含 player iframe
- 解析链路：详情页 → 提取 `/player/xxx.html?token=` → 带 Referer 抓 player 页 → 正则提取 `url\d+` 变量拼接音频 URL
- **音频 URL 示例**（player 页 JS 变量）：
  ```
  murl5912197679 = '.mp3';
  url5912197679 = 'https://musicc.ysxs.site/c1d7e0773c886a465b340c18a78f6965_1786636800/玄幻奇幻/斗破苍穹/蜡笔小勇_莜儿/1';
  ```

### 卡点
- **电脑 python 复现每次都成功**拿到完整 `url` 变量（含 `https://musicc.ysxs.site/...`）
- **App 内 OkHttp 请求 player 页时 `url` 变量为空**（`urlxxx = ''`），导致解析兜底返回原链接 → ExoPlayer Source error
- 已尝试：强制 HTTP/1.1、重试 4 次、完整 UA → 仍未解决
- 疑似服务器对 OkHttp 客户端（TLS 指纹/连接特征）返回不同内容

### 待试方案
1. 在 HttpClient 里给 player 请求加完整浏览器 header（`Accept`、`Accept-Language`、`Accept-Encoding`、`Connection`）
2. 用 HttpURLConnection 替代 OkHttp 试一次（验证是否 OkHttp 特征问题）
3. 换用其他更直接的书源（听书吧/13听书网）验证播放链路
4. 若麒麟实在不行，AudioUrlResolver 里对空 url 时用 `url` 变量为空但 murl 有值时，尝试从页面其他位置（`musicc.` 域）拼 URL

### 麒麟反爬特征
- iframe token 每次请求都变（时间戳）
- player 页 url 变量内容不稳定（有时完整 URL，有时 `''+murl+''`）
- 音频域 `musicc.ysxs.site`，URL 带时间戳签名 `_1786636800`（推测 6 小时有效）

## 四、下一步待办（按优先级）

1. **打通播放**：解决麒麟音频 URL 解析（见上），或换更直接书源 → 播放页能出声
2. **目录分页**：麒麟目录 `id.playlist` 只抓到 1 集，实际有分页（`p2.html`），需支持 `ruleEpisodePagesList` 分页规则
3. **播放页章节切换**：当前点播放全集，需支持在播放页点章节切换
4. **通知栏播放控制**：Media3 Session 后台播放
5. **历史记录恢复进度**：Room 已有表，播放时记录/恢复 position

## 五、构建 & 安装命令

```bash
cd /Users/long/Documents/OpenCodeProjects/demo02/deliver/tingshu-new
export ANDROID_HOME=$HOME/Library/Android/sdk
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 六、设备实测操作步骤（Redmi，调试用）

1. `adb shell am start -n com.tingshu.app/.ui.MainActivity`
2. 切"发现"tab：`adb shell input tap 540 2219`
3. 点输入框：`adb shell input tap 224 199`
4. 切 ADBKeyBoard 输入法：`adb shell ime set com.android.adbkeyboard/.AdbIME`
5. 输入中文：`adb shell am broadcast -a ADB_INPUT_TEXT --es msg '斗破苍穹'`
6. 点搜索：`adb shell input tap 931 199`（等约 40s，多书源串行）
7. 点结果卡（麒麟 @545,432）→ 详情页 → 点"开始播放"(@187,773)
8. 看日志：`adb logcat -d | grep TingShu`

## 七、相关逆向产物（参考）

- `deliver/refrences/websource_full.json` — 15 个书源规则（原始）
- `deliver/refrences/reverse_engineering_process.md` — 原 app 配置解密/书源链路分析
- `deliver/build_work/` — 原 app smali 可打包工程（v3 已装 Redmi，去广告版）
- `deliver/jadx-src-renamed/` — 原 app 反编译源码（含规则引擎原实现可参考）
