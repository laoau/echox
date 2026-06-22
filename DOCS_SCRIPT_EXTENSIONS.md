# Echo 脚本扩展开发文档

## 目录

1. [概述](#1-概述)
2. [脚本结构](#2-脚本结构)
3. [元数据格式](#3-元数据格式)
4. [JavaScript API](#4-javascript-api)
5. [必需函数](#5-必需函数)
6. [可选函数](#6-可选函数)
7. [数据模型格式](#7-数据模型格式)
8. [完整示例](#8-完整示例)
9. [调试技巧](#9-调试技巧)
10. [常见问题](#10-常见问题)

---

## 1. 概述

Echo 支持在 App 内部直接编写 JavaScript 脚本来创建音乐扩展。脚本系统基于 Android 系统 WebView 运行，无需任何外部依赖。

一个脚本扩展本质上是一个 `.js` 文件，包含：
- **元数据块**：定义扩展的名称、ID、版本、类型等
- **功能函数**：实现扩展业务逻辑的 JavaScript 函数

脚本编写完成后放入 `内部存储/Android/data/dev.brahmkshatriya.echo/files/scripts/` 目录，App 会自动加载。

---

## 2. 脚本结构

一个完整的脚本扩展文件结构如下：

```javascript
// == Metadata ==
// @id my-extension
// @name 我的扩展
// @version 1.0.0
// @type MUSIC
// @author 作者名
// @description 扩展描述
// == End Metadata ==

// ========== 必需函数 ==========

function loadHomeFeed() {
  // 返回首页内容
}

function loadTrack(trackJson, isDownload) {
  // 补全 track 信息
}

function loadStreamableMedia(streamableJson, isDownload) {
  // 返回音频流地址
}

// ========== 可选函数 ==========

function loadSearchFeed(query) {
  // 处理搜索请求
}

function loadTrackFeed(trackJson) {
  // 加载相关推荐
}

function onInitialize() {
  // 扩展初始化时调用
}

function onExtensionSelected() {
  // 用户选择此扩展时调用
}
```

---

## 3. 元数据格式

### 3.1 语法

元数据块使用 `//` 注释格式，位于文件最顶部：

```
// == Metadata ==
// @id <扩展ID>
// @name <扩展名称>
// @version <版本号>
// @type <扩展类型>
// @author <作者> (可选)
// @description <描述> (可选)
// @icon <图标URL> (可选)
// == End Metadata ==
```

### 3.2 字段说明

| 字段 | 必需 | 说明 |
|------|------|------|
| `@id` | 是 | 扩展唯一标识符，只能包含字母、数字、连字符 |
| `@name` | 是 | 扩展显示名称 |
| `@version` | 否 | 版本号，默认 `1.0.0` |
| `@type` | 否 | 扩展类型，默认 `MISC` |
| `@author` | 否 | 作者名称 |
| `@description` | 否 | 扩展描述 |
| `@icon` | 否 | 图标 URL（需为 http/https 开头） |

### 3.3 扩展类型（@type）

| 类型 | 说明 |
|------|------|
| `MUSIC` | 音乐扩展——目前唯一被完整支持的类型 |
| `MISC` | 杂项 |
| `LYRICS` | 歌词 |
| `DOWNLOAD` | 下载 |

> **注意**：目前脚本扩展以 `MUSIC` 类型运行最为稳定。`@type MUSIC` 是推荐配置。

---

## 4. JavaScript API

脚本引擎向 JavaScript 暴露了以下 API：

### 4.1 HTTP 请求

```javascript
// GET 请求
var response = http.get(url, headers);
// 参数：
//   url     - 请求地址 (必需)
//   headers - 请求头对象，如 {Authorization: "Bearer xxx"} (可选)
// 返回：响应文本（字符串）

// POST 请求
var response = http.post(url, body, headers);
// 参数：
//   url     - 请求地址 (必需)
//   body    - 请求体字符串，通常是 JSON (必需)
//   headers - 请求头对象 (可选)
// 返回：响应文本（字符串）
```

请求超时时间：连接 30 秒，读取 30 秒。

### 4.2 JSON 工具

```javascript
// JSON 解析
var obj = json.parse(str);
// 相当于 JavaScript 原生 JSON.parse()

// JSON 序列化
var str = json.stringify(obj);
// 相当于 JavaScript 原生 JSON.stringify()
```

### 4.3 日志输出

```javascript
echo.log(message);
// 输出日志到 Android Logcat，标签为 "ScriptEngine"
```

### 4.4 数据转换辅助

不要在函数中返回 JavaScript 对象，**必须返回 JSON 字符串**。框架会自动处理序列化。

```javascript
// 正确写法：
function loadHomeFeed() {
  return json.stringify({ items: [...] });
}

// 错误写法（不会生效）：
function loadHomeFeed() {
  return { items: [...] };
}
```

---

## 5. 必需函数

### 5.1 `loadHomeFeed()` — 首页内容

**签名**：`function loadHomeFeed() -> string`

**说明**：返回扩展的首页内容。当用户在 App 中选择此扩展后，首页会显示此函数返回的内容。

**返回值**：Feed 对象的 JSON 字符串（格式见第 7 节）。

**最小示例**：
```javascript
function loadHomeFeed() {
  return json.stringify({
    items: [{
      type: "track",
      id: "track_001",
      title: "示例歌曲",
      artists: [{ id: "art_001", name: "示例歌手" }],
      cover: "https://example.com/cover.jpg",
      streamables: [{ id: "https://example.com/audio.mp3", quality: 0, type: "Server" }]
    }]
  });
}
```

### 5.2 `loadTrack(trackJson, isDownload)` — 加载 Track

**签名**：`function loadTrack(trackJson, isDownload) -> string`

**参数**：
- `trackJson` — 字符串，Track 的 JSON 表示（包含 id、title、artists、streamables 等字段）
- `isDownload` — 布尔值，是否用于下载

**说明**：App 在播放前会调用此函数，让扩展有机会补全 track 的详细信息（如封面、时长、流地址等）。

**返回值**：Track 对象的 JSON 字符串。如果不需要修改，可以直接返回输入的 `trackJson`。

**示例**：
```javascript
function loadTrack(trackJson, isDownload) {
  var track = json.parse(trackJson);
  // 补全 track 信息
  track.cover = "https://example.com/cover.jpg";
  track.duration = 240000;  // 毫秒
  return json.stringify(track);
}
```

### 5.3 `loadStreamableMedia(streamableJson, isDownload)` — 加载媒体流

**签名**：`function loadStreamableMedia(streamableJson, isDownload) -> string`

**参数**：
- `streamableJson` — 字符串，Streamable 的 JSON
- `isDownload` — 布尔值

**说明**：App 需要播放时调用此函数获取实际的音频流地址。

**返回值**：Media 对象的 JSON 字符串（格式见 7.7 节）。

**示例**：
```javascript
function loadStreamableMedia(streamableJson, isDownload) {
  var s = json.parse(streamableJson);
  return json.stringify({
    type: "server",
    sources: [{
      url: s.id,
      quality: s.quality,
      type: "Progressive"
    }],
    merged: false
  });
}
```

---

## 6. 可选函数

### 6.1 `loadSearchFeed(query)` — 搜索

**签名**：`function loadSearchFeed(query) -> string?`

**说明**：处理用户搜索请求。定义此函数后，扩展的搜索功能会被启用。

**参数**：
- `query` — 搜索关键词字符串

**返回值**：Feed 对象的 JSON 字符串，或返回 `null`（表示无结果）。

**示例**：
```javascript
function loadSearchFeed(query) {
  var data = http.get("https://api.example.com/search?q=" + encodeURIComponent(query));
  var result = json.parse(data);
  return json.stringify({
    tabs: [{ id: "all", title: "全部" }],
    items: result.tracks.map(function(t) {
      return {
        type: "track",
        id: t.id,
        title: t.title,
        artists: t.artists,
        streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
      };
    })
  });
}
```

### 6.2 `loadTrackFeed(trackJson)` — 相关推荐

**签名**：`function loadTrackFeed(trackJson) -> string?`

**说明**：加载与当前 track 相关的推荐内容。定义此函数后，播放页面会显示相关推荐。

**参数**：
- `trackJson` — 当前 Track 的 JSON 字符串

**返回值**：Feed 对象的 JSON 字符串，或 `null`。

### 6.3 `onInitialize()` — 初始化

**签名**：`function onInitialize()`

**说明**：扩展被加载时调用，适合做初始化工作（如验证 token 等）。

### 6.4 `onExtensionSelected()` — 被选中时

**签名**：`function onExtensionSelected()`

**说明**：用户在扩展管理页面点击"打开"选择此扩展时调用。

---

## 7. 数据模型格式

### 7.1 Feed（内容列表）

Feed 是脚本扩展返回的最外层容器，包含标签页和内容槽位。

**JSON 格式**：
```javascript
{
  "tabs": [           // 标签页数组（可选，没有则使用单页）
    {
      "id": "tab_id",     // 标签 ID (必需)
      "title": "标签标题",  // 显示文字 (可选，默认同 id)
      "isSort": false,    // 是否为排序标签 (可选)
      "extras": {}         // 额外信息 (可选)
    }
  ],
  "items": [   // 内容槽位数组（也可用 "shelves" 字段）
    // Shelf 对象...
  ]
}
```

**简化格式**（无标签页时）：
```javascript
[
  // Shelf 对象数组直接作为数组返回
]
```

**纯数据格式**（无标签页、简便写法）：
```javascript
{
  "items": [
    // Shelf 对象
  ]
}
```

### 7.2 Shelf（内容槽位）

Shelf 是页面中的内容区块。支持以下类型：

#### 7.2.1 单个 Track/Item

```javascript
{
  "type": "track",
  "id": "track_001",
  "title": "歌曲标题",
  "artists": [{ "id": "a1", "name": "歌手" }],
  "streamables": [{ "id": "https://...", "quality": 0, "type": "Server" }],
  "cover": "https://example.com/cover.jpg",
  "duration": 200000,
  "album": {
    "id": "alb_001",
    "title": "专辑名",
    "cover": "https://example.com/album.jpg"
  }
}
```

> `type` 也可以是 `"item"`，效果相同。

#### 7.2.2 横向滚动列表（Items）

显示一组可以横向滚动的媒体项（混合类型）。

```javascript
{
  "type": "items",
  "id": "shelf_id",
  "title": "推荐歌曲",
  "subtitle": "副标题（可选）",
  "layout": "linear",  // 或 "grid"
  "items": [
    // Track / Album / Artist / Playlist 对象
    {
      "type": "track",
      "id": "track_001",
      "title": "歌曲1",
      "artists": [{ "id": "a1", "name": "歌手1" }],
      "cover": "https://example.com/c1.jpg",
      "streamables": [{ "id": "https://...", "quality": 0, "type": "Server" }]
    },
    {
      "type": "album",
      "id": "album_001",
      "title": "专辑1",
      "cover": "https://example.com/a1.jpg"
    }
  ]
}
```

#### 7.2.3 横向滚动歌曲列表（Tracks）

专门显示 Track 列表。

```javascript
{
  "type": "tracks",
  "id": "shelf_id",
  "title": "热门歌曲",
  "subtitle": "本周热门",
  "layout": "linear",  // 或 "grid"
  "items": [
    {
      "id": "track_001",
      "title": "歌曲标题",
      "artists": [{ "id": "a1", "name": "歌手" }],
      "cover": "https://example.com/cover.jpg",
      "duration": 200000,
      "streamables": [{ "id": "https://...", "quality": 0, "type": "Server" }]
    }
  ]
}
```

#### 7.2.4 分类（Category）

```javascript
{
  "type": "category",
  "id": "cat_001",
  "title": "流行音乐",
  "subtitle": "热门分类"  // 可选
}
```

#### 7.2.5 分类列表（Categories）

```javascript
{
  "type": "categories",
  "id": "shelf_id",
  "title": "音乐分类",
  "items": [
    { "id": "cat_001", "title": "流行" },
    { "id": "cat_002", "title": "摇滚" },
    { "id": "cat_003", "title": "说唱" }
  ]
}
```

### 7.3 Track（歌曲）

```javascript
{
  "id": "track_001",                  // ID (必需)
  "title": "歌曲标题",                  // 标题 (可选，默认 Unknown)
  "cover": "https://.../cover.jpg",   // 封面 URL (可选)
  "duration": 200000,                  // 时长，毫秒 (可选)
  "subtitle": "副标题",                // 副标题 (可选)
  "description": "描述文字",            // 描述 (可选)
  "isExplicit": false,                 // 是否包含敏感内容 (可选)
  "isPlayable": true,                  // 是否可播放 (可选)
  "isRadioSupported": true,            // 是否支持电台模式 (可选)
  "album": {                           // 所属专辑 (可选)
    "id": "alb_001",
    "title": "专辑名称",
    "cover": "https://.../album.jpg"
  },
  "artists": [                         // 艺术家列表 (可选)
    {
      "id": "artist_001",
      "name": "歌手名称",
      "cover": "https://.../artist.jpg"  // (可选)
    }
  ],
  "streamables": [                     // 音频流列表 (可选)
    {
      "id": "https://.../audio.mp3",  // 音频地址
      "quality": 0,                    // 音质等级，0=最高 (可选)
      "type": "Server",                // Server / Background / Subtitle (可选)
      "title": "高清"                   // 显示名称 (可选)
    }
  ],
  "extras": {}                         // 额外键值对 (可选)
}
```

### 7.4 Album（专辑）

```javascript
{
  "id": "album_001",
  "title": "专辑名称",
  "cover": "https://.../cover.jpg",                 // (可选)
  "subtitle": "副标题",                              // (可选)
  "trackCount": 12,                                  // 曲目数 (可选)
  "artists": [{ "id": "a1", "name": "歌手" }],      // (可选)
  "extras": {}                                       // (可选)
}
```

### 7.5 Artist（艺术家）

```javascript
{
  "id": "artist_001",
  "name": "歌手名称",        // 也支持 "title" 字段
  "cover": "https://.../photo.jpg",  // (可选)
  "bio": "歌手简介",         // (可选)
  "description": "描述",     // (可选，同 bio)
  "subtitle": "副标题",      // (可选)
  "extras": {}               // (可选)
}
```

### 7.6 Playlist（播放列表）

```javascript
{
  "id": "playlist_001",
  "title": "歌单名称",
  "cover": "https://.../cover.jpg",    // (可选)
  "description": "歌单描述",            // (可选)
  "trackCount": 20,                     // 曲目数 (可选)
  "isEditable": false,                  // 是否可编辑 (可选)
  "extras": {}                          // (可选)
}
```

### 7.7 Streamable.Media（媒体流）

`loadStreamableMedia` 函数返回的媒体流信息。

#### Server 类型（最常用）
```javascript
{
  "type": "server",
  "sources": [
    {
      "url": "https://.../audio.mp3",     // 音频 URL (必需)
      "type": "Progressive",              // Progressive / HLS / DASH (可选)
      "quality": 0,                       // 音质等级 (可选)
      "title": "高清",                     // 显示名称 (可选)
      "headers": {                        // 自定义请求头 (可选)
        "Referer": "https://example.com"
      },
      "isVideo": false,                   // 是否为视频 (可选)
      "isLive": false                     // 是否为直播流 (可选)
    }
  ],
  "merged": false   // 多 sources 是否需要合并 (可选，默认 false)
}
```

#### 纯地址简写
```javascript
{
  "type": "server",
  "sources": [{
    "url": "https://.../audio.mp3",
    "quality": 0,
    "type": "Progressive"
  }],
  "merged": false
}
```

#### Background 类型
```javascript
{
  "type": "background",
  "request": {
    "url": "https://.../background.mp4",
    "headers": {}
  }
}
```

#### Subtitle 类型
```javascript
{
  "type": "subtitle",
  "url": "https://.../subtitle.vtt"
}
```

---

## 8. 完整示例

### 示例 1：简单的远程 API 音乐扩展

这个示例调用远程 API 获取音乐数据，是最常见的扩展模式。

```javascript
// == Metadata ==
// @id my-music-api
// @name 我的音乐API
// @version 1.0.0
// @type MUSIC
// @author Echo User
// @description 一个通过远程 API 获取音乐的示例扩展
// == End Metadata ==

var BASE_URL = "https://api.example.com/v1";

// ========== 首页 ==========

function loadHomeFeed() {
  // 获取首页推荐
  var response = http.get(BASE_URL + "/home");
  var data = json.parse(response);

  return json.stringify({
    tabs: [
      { id: "recommended", title: "推荐" },
      { id: "new", title: "最新" }
    ],
    items: [
      {
        type: "items",
        id: "shelf_recommended",
        title: "热门推荐",
        layout: "linear",
        items: data.recommended.map(function(t) {
          return {
            type: "track",
            id: t.id,
            title: t.title,
            cover: t.cover_url,
            duration: t.duration_ms,
            artists: [{ id: t.artist_id, name: t.artist_name }],
            album: { id: t.album_id, title: t.album_name },
            streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
          };
        })
      },
      {
        type: "tracks",
        id: "shelf_new",
        title: "最新发布",
        items: data.new_releases.map(function(t) {
          return {
            id: t.id,
            title: t.title,
            cover: t.cover_url,
            duration: t.duration_ms,
            artists: [{ id: t.artist_id, name: t.artist_name }],
            streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
          };
        })
      }
    ]
  });
}

// ========== 歌曲详情补全 ==========

function loadTrack(trackJson, isDownload) {
  var track = json.parse(trackJson);
  // 如果已有完整信息则直接返回
  if (track.duration && track.cover) {
    return trackJson;
  }
  // 从 API 获取详细信息
  var response = http.get(BASE_URL + "/track/" + track.id);
  var detail = json.parse(response);
  return json.stringify({
    id: track.id,
    title: detail.title,
    cover: detail.cover_url,
    duration: detail.duration_ms,
    description: detail.description,
    artists: [{ id: detail.artist_id, name: detail.artist_name }],
    album: { id: detail.album_id, title: detail.album_name },
    streamables: [{ id: detail.audio_url, quality: 0, type: "Server" }]
  });
}

// ========== 获取播放地址 ==========

function loadStreamableMedia(streamableJson, isDownload) {
  var s = json.parse(streamableJson);
  return json.stringify({
    type: "server",
    sources: [{
      url: s.id,
      quality: s.quality,
      type: "Progressive"
    }],
    merged: false
  });
}

// ========== 搜索 ==========

function loadSearchFeed(query) {
  var response = http.get(BASE_URL + "/search?q=" + encodeURIComponent(query));
  var data = json.parse(response);

  return json.stringify({
    tabs: [{ id: "all", title: "搜索结果" }],
    items: data.results.map(function(t) {
      return {
        type: "track",
        id: t.id,
        title: t.title,
        artists: [{ id: t.artist_id, name: t.artist_name }],
        cover: t.cover_url,
        streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
      };
    })
  });
}

// ========== 相关推荐 ==========

function loadTrackFeed(trackJson) {
  var track = json.parse(trackJson);
  var response = http.get(BASE_URL + "/track/" + track.id + "/related");
  var data = json.parse(response);

  if (!data.related || data.related.length === 0) {
    return null;
  }

  return json.stringify({
    items: [{
      type: "items",
      id: "related",
      title: "相关推荐",
      items: data.related.map(function(t) {
        return {
          type: "track",
          id: t.id,
          title: t.title,
          artists: [{ id: t.artist_id, name: t.artist_name }],
          cover: t.cover_url,
          streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
        };
      })
    }]
  });
}
```

### 示例 2：带多音质和自定义请求头的扩展

```javascript
// == Metadata ==
// @id hifi-music
// @name HiFi音乐
// @version 2.0.0
// @type MUSIC
// @author Music Lover
// @description 支持多音质选择和高解析度音频
// == End Metadata ==

var API = "https://api.hifi-music.example";
var TOKEN = "your_api_token_here";

function getHeaders() {
  return {
    "Authorization": "Bearer " + TOKEN,
    "User-Agent": "Echo/1.0"
  };
}

function loadHomeFeed() {
  var response = http.get(API + "/home", getHeaders());
  var data = json.parse(response);

  return json.stringify({
    items: [
      {
        type: "categories",
        id: "genres",
        title: "音乐风格",
        items: data.genres.map(function(g) {
          return { id: g.id, title: g.name, subtitle: g.song_count + "首歌" };
        })
      },
      {
        type: "tracks",
        id: "hot",
        title: "热播榜",
        items: data.hot_songs.map(function(t) {
          return {
            id: t.id,
            title: t.name,
            cover: t.album.cover_url,
            artists: t.artists,
            duration: t.duration,
            album: { id: t.album.id, title: t.album.name, cover: t.album.cover_url }
          };
        })
      }
    ]
  });
}

function loadTrack(trackJson, isDownload) {
  var track = json.parse(trackJson);
  var response = http.get(API + "/song/" + track.id + "/detail", getHeaders());
  var data = json.parse(response);

  // 多音质：添加多个 streamable
  return json.stringify({
    id: track.id,
    title: data.name,
    cover: data.album.cover_url,
    duration: data.duration,
    artists: [{ id: data.artist.id, name: data.artist.name }],
    album: { id: data.album.id, title: data.album.name },
    streamables: [
      { id: JSON.stringify({sid: track.id, quality: "low"}), quality: 2, type: "Server", title: "标准" },
      { id: JSON.stringify({sid: track.id, quality: "high"}), quality: 1, type: "Server", title: "高品质" },
      { id: JSON.stringify({sid: track.id, quality: "lossless"}), quality: 0, type: "Server", title: "无损" }
    ]
  });
}

function loadStreamableMedia(streamableJson, isDownload) {
  var s = json.parse(streamableJson);
  // streamable 的 id 中存储了音质信息
  var sidInfo = json.parse(s.id);

  var response = http.get(API + "/song/" + sidInfo.sid + "/url?quality=" + sidInfo.quality, getHeaders());
  var data = json.parse(response);

  return json.stringify({
    type: "server",
    sources: [{
      url: data.url,
      quality: s.quality,
      type: "Progressive",
      headers: { "Referer": API }
    }],
    merged: false
  });
}

function loadSearchFeed(query) {
  var response = http.get(API + "/search?keyword=" + encodeURIComponent(query), getHeaders());
  var data = json.parse(response);

  return json.stringify({
    tabs: [{ id: "all", title: "搜索结果" }],
    items: [
      {
        type: "items",
        id: "artists",
        title: "相关歌手",
        items: data.artists.map(function(a) {
          return {
            type: "artist",
            id: a.id,
            name: a.name,
            cover: a.avatar
          };
        })
      },
      {
        type: "items",
        id: "songs",
        title: "相关歌曲",
        items: data.songs.map(function(t) {
          return {
            type: "track",
            id: t.id,
            title: t.name,
            artists: [{ id: t.artist_id, name: t.artist_name }],
            cover: t.cover_url,
            streamables: [{ id: t.audio_url, quality: 0, type: "Server" }]
          };
        })
      }
    ]
  });
}
```

### 示例 3：使用多标签页的分页扩展

```javascript
// == Metadata ==
// @id radio-browser
// @name 网络电台
// @version 1.0.0
// @type MUSIC
// @author Radio Fan
// @description 浏览和收听网络电台
// == End Metadata ==

var API = "https://de1.api.radio-browser.info/json";

function loadHomeFeed() {
  // 获取电台分类
  var tagsResponse = http.get(API + "/tags?limit=10");
  var tags = json.parse(tagsResponse);

  return json.stringify({
    tabs: tags.map(function(t, i) {
      return { id: "tag_" + i, title: t.name };
    }),
    items: [
      {
        type: "categories",
        id: "stations",
        title: "选择分类",
        items: tags.map(function(t, i) {
          return {
            id: "tag_" + i,
            title: t.name,
            subtitle: t.stationcount + "个电台"
          };
        })
      }
    ]
  });
}
```

---

## 9. 调试技巧

### 9.1 使用 echo.log

在脚本中任何地方使用 `echo.log()` 输出调试信息：

```javascript
function loadHomeFeed() {
  echo.log("loadHomeFeed called");

  var response = http.get("https://api.example.com/data");
  echo.log("API response: " + response.substring(0, 200));

  var data = json.parse(response);
  echo.log("Found " + data.tracks.length + " tracks");

  return json.stringify({ items: [] });
}
```

日志会输出到 Android Logcat，过滤标签 `ScriptEngine` 即可查看：

```bash
adb logcat -s ScriptEngine
```

### 9.2 常见错误排查

| 症状 | 可能原因 | 解决方法 |
|------|---------|----------|
| 扩展不显示在列表中 | 元数据格式错误 | 检查 `@id` 和 `@name` 是否完整 |
| 首页空白 | `loadHomeFeed` 返回了无效 JSON | 用 `echo.log` 打印返回值检查 |
| 播放失败 | `loadStreamableMedia` 未正确返回 | 确认返回的 URL 可访问 |
| 搜索无效 | 未定义 `loadSearchFeed` 函数 | 添加搜索函数定义 |
| 数据不显示 | JSON 字段名不匹配 | 对照文档检查字段名 |

### 9.3 开发流程建议

1. **从模板开始**：在扩展管理页面创建新脚本，使用生成的模板
2. **逐步实现**：先实现 `loadHomeFeed` 返回静态数据测试，再接入真实 API
3. **增量调试**：每实现一个函数就测试一次
4. **简化数据结构**：先用 `type: "track"` 和少量字段测试，确认基础流程后再添加复杂布局

---

## 10. 常见问题

### Q: 脚本存储在哪里？

A: App 内部存储的 `scripts/` 目录下：
- 路径：`内部存储/Android/data/dev.brahmkshatriya.echo/files/scripts/`
- 每个脚本一个 `.js` 文件

### Q: 如何创建新脚本？

A: 在 App 的扩展管理页面 → 点击右上角菜单 → 脚本管理 → 点击右下角 `+` 按钮创建。

### Q: 如何更新脚本？

A: 在脚本管理页面点击脚本名称，在编辑器中修改后保存即可。保存后扩展会自动重新加载。

### Q: 一个脚本中可以定义多个扩展吗？

A: 目前一个 `.js` 文件对应一个扩展。需要多个扩展时创建多个 `.js` 文件。

### Q: 脚本支持 ES6+ 语法吗？

A: 取决于设备上 WebView 的版本。Android 5.0+ 的 WebView 支持 ES6 大部分特性（箭头函数、`let`/`const`、`Promise`、`Map`/`Set` 等）。建议使用 ES6 语法以获得更好的开发体验。

### Q: 如何处理 API 认证？

A: 可以使用 `http.get`/`http.post` 的 headers 参数传递 token：
```javascript
function getData() {
  var headers = { "Authorization": "Bearer your_token_here" };
  return http.get("https://api.example.com/data", headers);
}
```

### Q: 为什么我的扩展列表是空的？

A: 检查以下几点：
1. 元数据块格式是否正确（特别是 `// == Metadata ==` 和 `// == End Metadata ==`）
2. `@id` 和 `@name` 字段是否填写
3. `.js` 文件是否在正确的目录下
4. 检查 Logcat 中是否有解析错误日志

### Q: `loadStreamableMedia` 返回了正确的 JSON 但仍然无法播放？

A: 检查：
1. 返回的 URL 是否可以在浏览器中直接访问
2. 是否需要添加 Referer 或其他自定义请求头
3. 服务器是否检查 User-Agent
4. 音频格式是否为 Android 支持的格式（MP3、AAC、OGG、WAV 等）
