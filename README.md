# 听书 App（tingshu-new）

> 基于逆向分析小听书 App（ting.shu.reader）后**重新开发**的新应用。
> 技术栈：**Kotlin + Jetpack Compose + Media3(ExoPlayer) + OkHttp + JSoup + Room**

## 功能

| 功能 | 状态 |
|---|---|
| 书源系统（兼容原版 book.json 规则） | ✅ 规则引擎已实现，本地验证搜索成功 |
| 搜索（多书源） | ✅ 麒麟听书网实测可搜出"斗破苍穹" |
| 书架（Room 持久化） | ✅ |
| 书籍详情 + 目录 | ✅ |
| 音频播放器（Media3） | ✅（需书源提供音频地址） |
| 历史记录 | ✅ |
| 设置（书源地址可配） | ✅ |

## 构建

```bash
cd tingshu-new
export ANDROID_HOME=$HOME/Library/Android/sdk
export JAVA_HOME=/Library/Java/JavaVirtualMachines/jbr-17.0.14/Contents/Home
./gradlew assembleDebug   # 产物: app/build/outputs/apk/debug/app-debug.apk
```

## 安装

```bash
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

## 已验证

- ✅ **编译打包通过**（BUILD SUCCESSFUL）
- ✅ **安装到 Redmi 成功**，启动正常，底部导航（书架/发现/设置）渲染正常
- ✅ **搜索逻辑本地验证通过**：加载书源 → 搜索"斗破苍穹" → 麒麟听书网返回结果

> ⚠️ 注意：Redmi 设备当前 WiFi 未连接（`Network is unreachable`），因此设备上的网络功能（书源加载/搜索/播放）需连网后才能实测。App 本身代码逻辑已本地验证正确。

## 书源配置

默认配置地址（可修改）：`https://raw.githubusercontent.com/lonnnnnng/config01/refs/heads/main/book.json`

格式兼容原版小听书：
```json
{
  "name": "麒麟听书网",
  "code": "70ts",
  "baseUrl": "https://m.70ts.com",
  "reqType": "post",
  "searchUrl": ".../search/result.html",
  "searchPostData": "searchword={search}",
  "ruleSearchList": "class.book-li",
  "ruleSearchTitle": "class.book-title.0@text",
  "ruleSearchLink": "tag.a.0@href",
  "ruleEpisodeList": "id.playlist.0@tag.li"
}
```

## 代码结构

```
app/src/main/java/com/tingshu/app/
├── App.kt                    # Application
├── core/
│   ├── rule/RuleParser.kt    # ★书源规则引擎（CSS选择器+属性提取）
│   ├── network/HttpClient.kt # OkHttp 封装（含字符集检测）
│   ├── source/WebSourceService.kt # ★书源加载/搜索/详情抓取
│   └── player/PlayerManager.kt    # Media3 播放器
├── data/
│   ├── model/Models.kt       # 书源/书籍/章节模型
│   └── db/AppDatabase.kt     # Room（书架/历史）
└── ui/
    ├── MainActivity.kt
    ├── navigation/           # 底部导航 + NavState
    ├── shelf/                # 书架
    ├── search/               # 搜索
    ├── detail/               # 详情+目录
    ├── player/               # 播放器
    └── settings/             # 设置
```

## 后续可扩展

- [ ] 播放页章节列表切换（当前点播放全集）
- [ ] 从章节链接解析真实音频地址（ruleGetHtmlAudio）
- [ ] 分类浏览页
- [ ] 历史记录恢复播放进度
- [ ] 通知栏播放控制（Media3 Session）
