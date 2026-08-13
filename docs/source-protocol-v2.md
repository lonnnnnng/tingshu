# 听书书源协议 V2

> 状态：实施中  
> 作者：long  
> 更新时间：2026-08-13 20:10:00（北京时间）

## 1. 目标

V2 不兼容旧小听书规则。旧 APK 和旧 `book.json` 只用于确认站点入口、页面结构和业务流程。

协议只服务于一个结果：稳定完成“发现/搜索 -> 详情 -> 完整目录 -> 真实音频 -> 连续播放”。

设计原则：

- 请求、响应解析和音频解析分层，站点某一环变化时可以单独诊断。
- HTML 与 JSON 明确区分，不再用 `@JSon:` 等字符串暗号切换解析器。
- URL 使用模板变量和 URI resolve，不再使用 `searchLinkPrefix` 一类字符串拼接。
- 远程配置只能引用 App 内置的音频解析器，不允许执行远程脚本。
- 音频解析结果包含 URL、Header、Cookie 和过期时间，满足带防盗链音频播放。
- 每个源可以声明健康检查样例，发布前能自动验证完整链路。

## 2. 顶层目录

```json
{
  "schemaVersion": 2,
  "updatedAt": "2026-08-13T20:10:00+08:00",
  "sources": []
}
```

`id` 是本地启用状态、书架关联和解析器缓存的稳定主键。源名称和域名可以变化，`id` 不应变化。

## 3. 请求与提取

每个操作由 `request` 与 `response` 组成：

```json
{
  "request": {
    "method": "GET",
    "url": "/search?keyword={keyword}&page={page}",
    "headers": {},
    "form": {},
    "charset": "UTF-8",
    "renderMode": "HTTP"
  },
  "response": {
    "format": "HTML",
    "list": { "selector": ".book-item" },
    "fields": {
      "title": { "selector": ".title", "value": "TEXT" },
      "detailUrl": { "selector": "a", "value": "ATTR", "attribute": "href", "resolveUrl": true }
    }
  }
}
```

约束：

- `method`: `GET`、`POST_FORM`、`POST_JSON`。
- `renderMode`: `HTTP` 或 `WEBVIEW`。普通页面优先使用 HTTP。
- `response.format`: `HTML` 或 `JSON`。
- HTML 使用 CSS Selector；JSON 使用 JSONPath，两者不混用。
- 字段变换仅提供受控操作：`trim`、`removePrefix`、`replace`、`regexGroup`。
- 模板变量包括 `{keyword}`、`{page}`、`{bookUrl}`、`{episodeUrl}` 和前一步提取出的命名字段。

## 4. 音频解析

音频解析采用策略链，前一个策略失败才执行下一个：

```json
{
  "audio": {
    "strategies": [
      { "type": "DIRECT_MEDIA" },
      { "type": "HTML_MEDIA_TAG" },
      { "type": "BUILT_IN", "resolverId": "qilin70" },
      { "type": "WEBVIEW_MEDIA_CAPTURE", "timeoutMs": 15000 }
    ]
  }
}
```

解析结果不是单个字符串：

```json
{
  "url": "https://media.example/audio.mp3",
  "headers": {
    "Referer": "https://source.example/episode/1",
    "User-Agent": "..."
  },
  "cookies": "session=...",
  "expiresAtEpochMs": 1786636800000,
  "contentType": "audio/mpeg"
}
```

内置策略职责：

- `DIRECT_MEDIA`：章节地址已经是 mp3/m4a/aac/m3u8。
- `HTML_MEDIA_TAG`：从 `audio/source/video` 标签或结构化数据提取媒体 URL。
- `BUILT_IN`：站点有稳定但特殊的接口、签名或播放器链路时使用版本化适配器。
- `WEBVIEW_MEDIA_CAPTURE`：浏览器执行后监听真实媒体请求，作为反爬/动态站点的最后兜底。

## 5. 健康检查

每个源至少配置一个公开样例：

```json
{
  "healthCheck": {
    "keyword": "斗破苍穹",
    "expectedTitleContains": "斗破苍穹",
    "requireEpisodes": true,
    "requirePlayableAudio": true
  }
}
```

管理页应分别展示：配置可加载、搜索成功、详情成功、目录数量、音频解析成功、媒体 HEAD/Range 请求成功。只有完整链路通过才标记“可用”。

## 6. 失败与回退

- 远程 V2 配置加载失败时使用最近一次校验成功的本地快照。
- 书源失败必须保留阶段、HTTP 状态码和安全截断后的错误摘要，不能简单返回空列表。
- 音频缓存按 `sourceId + episodeUrl` 存储；带过期时间的 URL 到期前主动重新解析。
- 播放失败只重试当前策略一次，然后切换下一策略；禁止无上限重试。
- WebView 捕获在独立、不可见的受控实例中运行，超时后必须销毁。

## 7. 首期实施顺序

1. V2 目录加载、本地快照、启用状态和默认源。
2. HTML 搜索、分类、详情、目录以及目录分页。
3. `ResolvedAudio` 与 Media3 Header/Cookie 播放。
4. 麒麟 `qilin70` 内置解析器。
5. WebView 媒体捕获兜底。
6. 书源完整链路健康检查。

