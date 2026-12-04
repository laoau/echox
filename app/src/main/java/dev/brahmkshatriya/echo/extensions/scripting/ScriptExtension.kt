package dev.brahmkshatriya.echo.extensions.scripting

import android.content.Context
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.clients.HomeFeedClient
import dev.brahmkshatriya.echo.common.clients.SearchFeedClient
import dev.brahmkshatriya.echo.common.clients.TrackClient
import dev.brahmkshatriya.echo.common.helpers.ClientException
import dev.brahmkshatriya.echo.common.helpers.Page
import dev.brahmkshatriya.echo.common.helpers.PagedData
import dev.brahmkshatriya.echo.common.models.*
import dev.brahmkshatriya.echo.common.models.Feed.Companion.toFeed
import dev.brahmkshatriya.echo.common.models.Feed.Companion.toFeedData
import dev.brahmkshatriya.echo.common.settings.Setting
import dev.brahmkshatriya.echo.common.settings.Settings
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import org.json.JSONArray
import org.json.JSONObject

/**
 * 将 JS 脚本适配为 ExtensionClient 的包装类
 * 引擎在首次调用时惰性初始化，避免阻塞主线程
 */
class ScriptExtension(
    val scriptMeta: ScriptMetadata,
    private val scriptContent: String,
    private val context: Context
) : ExtensionClient, HomeFeedClient, SearchFeedClient, TrackClient {

    private var engine: ScriptEngine? = null
    private var engineInitError: Throwable? = null
    private val initMutex = Mutex()

    /**
     * 确保引擎已初始化，在首次调用时异步创建 WebView 并加载脚本
     */
    private suspend fun ensureInitialized(): ScriptEngine {
        engine?.let { return it }
        // 上次初始化失败：清除错误标记，允许本次调用重试一次
        // （成功后 engine 非空会直接返回，不会反复初始化）
        engineInitError = null

        initMutex.withLock {
            engine?.let { return it }
            // 并发协程刚初始化失败，沿用其错误，避免再等一轮 15s 超时
            engineInitError?.let { throw it }

            return runCatching {
                val e = ScriptEngine(context)
                e.init(scriptContent)
                engine = e
                e
            }.getOrElse { error ->
                engineInitError = error
                throw error
            }
        }
    }

    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
        encodeDefaults = true
        classDiscriminatorMode = kotlinx.serialization.json.ClassDiscriminatorMode.NONE
    }

    // ==================== ExtensionClient ====================

    override suspend fun getSettingItems() = listOf<Setting>()
    override fun setSettings(settings: Settings) {}

    override suspend fun onInitialize() {
        ensureInitialized().callFunction("onInitialize")
    }

    override suspend fun onExtensionSelected() {
        ensureInitialized().callFunction("onExtensionSelected")
    }

    // ==================== HomeFeedClient ====================

    override suspend fun loadHomeFeed(): Feed<Shelf> {
        val result = ensureInitialized().callFunction("loadHomeFeed", required = true)
            ?: return emptyFeed()
        val feed = parseFeedFromJson(result) ?: emptyFeed()
        // 首页分页：Concat 页尽第一页后给 Continuous 的首次 token 是 ""（combine(1,null)），
        // 之后是上一页页码字符串
        return Feed(feed.tabs) { tab ->
            val data = feed.getPagedData(tab)
            Feed.Data(
                PagedData.Concat(
                    data.pagedData,
                    PagedData.Continuous<Shelf> { token ->
                        val page = token?.toIntOrNull()?.plus(1) ?: 2
                        // required 默认 false：脚本缺 loadHomeFeedPage 时返回 null → 停止分页
                        val pageResult = ensureInitialized()
                            .callFunction("loadHomeFeedPage", page.toString())
                        val shelves = pageResult?.let { parseShelves(it) }
                        if (shelves.isNullOrEmpty()) Page(emptyList(), null)
                        else Page(shelves, page.toString())
                    }
                ),
                data.buttons,
                data.background
            )
        }
    }

    // ==================== TrackClient ====================

    override suspend fun loadTrack(track: Track, isDownload: Boolean): Track {
        val trackObj = trackToJsonObject(track)
        trackObj.put("isDownload", isDownload)
        val trackJson = trackObj.toString()

        val result = ensureInitialized().callFunction("loadTrack", trackJson, required = true)
            ?: return track
        return parseTrackFromJson(result) ?: track
    }

    override suspend fun loadStreamableMedia(
        streamable: Streamable, isDownload: Boolean
    ): Streamable.Media {
        val sObj = runCatching {
            json.encodeToString(Streamable.serializer(), streamable)
        }.getOrElse { "{}" }.let { raw ->
            // 把 isDownload 合并到 JSON 中传给 JS
            try {
                JSONObject(raw).apply { put("isDownload", isDownload) }.toString()
            } catch (_: Exception) {
                raw
            }
        }

        val result = ensureInitialized().callFunction("loadStreamableMedia", sObj, required = true)
            ?: return simpleServerMedia(streamable)

        return parseStreamableMedia(result, streamable) ?: simpleServerMedia(streamable)
    }

    override suspend fun loadFeed(track: Track): Feed<Shelf>? {
        val trackJson = trackToJsonObject(track).toString()
        val result = ensureInitialized().callFunction("loadTrackFeed", trackJson) ?: return null
        return parseFeedFromJson(result) ?: emptyFeed()
    }

    // ==================== 搜索 ====================

    override suspend fun loadSearchFeed(query: String): Feed<Shelf> {
        // JS 侧 __echoCall__ 会对参数 JSON.parse，需传合法 JSON 字符串
        val encodedQuery = JSONObject.quote(query)
        val result = ensureInitialized().callFunction("loadSearchFeed", encodedQuery)
            ?: return emptyFeed()
        return parseFeedFromJson(result) ?: emptyFeed()
    }

    // ==================== JSON 解析 ====================

    private fun parseFeedFromJson(jsonStr: String): Feed<Shelf>? {
        return runCatching {
            val cleanStr = jsonStr.trim().removeSurrounding("\"")
            val obj = JSONObject(cleanStr)

            val tabs = mutableListOf<Tab>()
            if (obj.has("tabs")) {
                val tabsArr = obj.getJSONArray("tabs")
                for (i in 0 until tabsArr.length()) {
                    val t = tabsArr.getJSONObject(i)
                    tabs.add(Tab(
                        id = t.getString("id"),
                        title = t.optString("title", t.getString("id")),
                        isSort = t.optBoolean("isSort", false),
                        extras = objToMap(t.optJSONObject("extras"))
                    ))
                }
            }

            val shelves = mutableListOf<Shelf>()
            val itemsArr = if (obj.has("items")) obj.getJSONArray("items")
            else if (obj.has("shelves")) obj.getJSONArray("shelves")
            else null

            if (itemsArr != null) {
                for (i in 0 until itemsArr.length()) {
                    parseShelf(itemsArr.getJSONObject(i))?.let { shelves.add(it) }
                }
            }

            if (tabs.isEmpty()) {
                shelves.toFeed()
            } else {
                Feed(tabs) { _ ->
                    shelves.toFeedData()
                }
            }
        }.recoverCatching {
            // 尝试作为纯数组解析
            try {
                val cleanStr = jsonStr.trim().removeSurrounding("\"")
                val arr = JSONArray(cleanStr)
                val shelves = mutableListOf<Shelf>()
                for (i in 0 until arr.length()) {
                    parseShelf(arr.getJSONObject(i))?.let { shelves.add(it) }
                }
                shelves.toFeed()
            } catch (e: Exception) {
                null
            }
        }.getOrNull()
    }

    /** 提取 feed JSON 中的 shelf 数组（{items}/{shelves} 对象，或纯数组回退），失败返回 null */
    private fun parseShelves(jsonStr: String): List<Shelf>? {
        val cleanStr = jsonStr.trim().removeSurrounding("\"")
        return runCatching {
            val obj = JSONObject(cleanStr)
            val arr = when {
                obj.has("items") -> obj.getJSONArray("items")
                obj.has("shelves") -> obj.getJSONArray("shelves")
                else -> JSONArray()
            }
            (0 until arr.length()).mapNotNull { parseShelf(arr.getJSONObject(it)) }
        }.recoverCatching {
            val arr = JSONArray(cleanStr)
            (0 until arr.length()).mapNotNull { parseShelf(arr.getJSONObject(it)) }
        }.getOrNull()
    }

    private fun parseShelf(obj: JSONObject): Shelf? {
        return try {
            val type = obj.optString("type", "item").lowercase()
            when (type) {
                "track", "item" -> {
                    parseMediaItem(obj)?.let { Shelf.Item(it) }
                }
                "items" -> {
                    val items = mutableListOf<EchoMediaItem>()
                    val listArr = obj.getJSONArray("items")
                    for (i in 0 until listArr.length()) {
                        parseMediaItem(listArr.getJSONObject(i))?.let { items.add(it) }
                    }
                    Shelf.Lists.Items(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        list = items,
                        subtitle = obj.optString("subtitle", null),
                        type = if (obj.optString("layout", "linear") == "grid")
                            Shelf.Lists.Type.Grid else Shelf.Lists.Type.Linear,
                        extras = objToMap(obj.optJSONObject("extras"))
                    )
                }
                "tracks" -> {
                    val tracks = mutableListOf<Track>()
                    val listArr = obj.getJSONArray("items")
                    for (i in 0 until listArr.length()) {
                        parseTrackFromJson(listArr.getJSONObject(i).toString())?.let { tracks.add(it) }
                    }
                    Shelf.Lists.Tracks(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        list = tracks,
                        subtitle = obj.optString("subtitle", null),
                        type = if (obj.optString("layout", "linear") == "grid")
                            Shelf.Lists.Type.Grid else Shelf.Lists.Type.Linear,
                        extras = objToMap(obj.optJSONObject("extras"))
                    )
                }
                "category" -> {
                    Shelf.Category(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        subtitle = obj.optString("subtitle", null),
                        extras = objToMap(obj.optJSONObject("extras"))
                    )
                }
                "categories" -> {
                    val cats = mutableListOf<Shelf.Category>()
                    val listArr = obj.getJSONArray("items")
                    for (i in 0 until listArr.length()) {
                        val c = listArr.getJSONObject(i)
                        cats.add(Shelf.Category(
                            id = c.getString("id"),
                            title = c.getString("title"),
                            subtitle = c.optString("subtitle", null),
                            extras = objToMap(c.optJSONObject("extras"))
                        ))
                    }
                    Shelf.Lists.Categories(
                        id = obj.getString("id"),
                        title = obj.getString("title"),
                        list = cats,
                        subtitle = obj.optString("subtitle", null),
                        extras = objToMap(obj.optJSONObject("extras"))
                    )
                }
                else -> {
                    parseMediaItem(obj)?.let { Shelf.Item(it) }
                }
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseMediaItem(obj: JSONObject): EchoMediaItem? {
        return try {
            val type = obj.optString("mediaItemType", obj.optString("type", "track")).lowercase()
            when {
                type == "track" || type == "song" -> parseTrackFromJson(obj.toString())
                type == "album" -> parseAlbumFromJson(obj)
                type == "artist" -> parseArtistFromJson(obj)
                type == "playlist" -> parsePlaylistFromJson(obj)
                else -> parseTrackFromJson(obj.toString())
            }
        } catch (e: Exception) {
            null
        }
    }

    private fun parseTrackFromJson(trackJson: String): Track? {
        return runCatching {
            val obj = JSONObject(trackJson)

            val artists = mutableListOf<Artist>()
            if (obj.has("artists")) {
                val arr = obj.getJSONArray("artists")
                for (i in 0 until arr.length()) {
                    parseArtistFromJson(arr.getJSONObject(i))?.let { artists.add(it) }
                }
            }

            val streamables = mutableListOf<Streamable>()
            if (obj.has("streamables")) {
                val arr = obj.getJSONArray("streamables")
                for (i in 0 until arr.length()) {
                    val s = arr.getJSONObject(i)
                    streamables.add(Streamable(
                        id = s.optString("id", "stream_$i"),
                        quality = s.optInt("quality", 0),
                        type = when (s.optString("type", "Server").lowercase()) {
                            "background" -> Streamable.MediaType.Background
                            "subtitle" -> Streamable.MediaType.Subtitle
                            else -> Streamable.MediaType.Server
                        },
                        title = s.optString("title", null),
                        extras = objToMap(s.optJSONObject("extras"))
                    ))
                }
            }

            val album = obj.optJSONObject("album")?.let { parseAlbumFromJson(it) }

            Track(
                id = obj.getString("id"),
                title = obj.optString("title", "Unknown"),
                type = when (obj.optString("type", "song").lowercase()) {
                    "podcast" -> Track.Type.Podcast
                    "videosong" -> Track.Type.VideoSong
                    "video" -> Track.Type.Video
                    "horizontalvideo" -> Track.Type.HorizontalVideo
                    else -> Track.Type.Song
                },
                cover = obj.optString("cover", null)?.toSimpleImageHolder(),
                artists = artists,
                album = album,
                duration = if (obj.has("duration")) obj.optLong("duration") else null,
                description = obj.optString("description", null),
                subtitle = obj.optString("subtitle", null),
                streamables = streamables,
                isExplicit = obj.optBoolean("isExplicit", false),
                extras = objToMap(obj.optJSONObject("extras")),
                isRadioSupported = obj.optBoolean("isRadioSupported", true),
                isPlayable = if (obj.optBoolean("isPlayable", true)) Track.Playable.Yes
                else Track.Playable.No("Not playable")
            )
        }.getOrNull()
    }

    private fun parseAlbumFromJson(obj: JSONObject): Album? {
        return runCatching {
            Album(
                id = obj.getString("id"),
                title = obj.getString("title"),
                cover = obj.optString("cover", null)?.toSimpleImageHolder(),
                artists = obj.optJSONArray("artists")?.let { arr ->
                    (0 until arr.length()).mapNotNull { i ->
                        parseArtistFromJson(arr.getJSONObject(i))
                    }
                } ?: emptyList(),
                trackCount = if (obj.has("trackCount")) obj.optLong("trackCount") else null,
                subtitle = obj.optString("subtitle", null),
                extras = objToMap(obj.optJSONObject("extras"))
            )
        }.getOrNull()
    }

    private fun parseArtistFromJson(obj: JSONObject): Artist? {
        return runCatching {
            Artist(
                id = obj.getString("id"),
                name = obj.optString("name", obj.optString("title", "Unknown")),
                cover = obj.optString("cover", null)?.toSimpleImageHolder(),
                bio = obj.optString("bio", null) ?: obj.optString("description", null),
                subtitle = obj.optString("subtitle", null),
                extras = objToMap(obj.optJSONObject("extras"))
            )
        }.getOrNull()
    }

    private fun parsePlaylistFromJson(obj: JSONObject): Playlist? {
        return runCatching {
            Playlist(
                id = obj.getString("id"),
                title = obj.getString("title"),
                isEditable = obj.optBoolean("isEditable", false),
                cover = obj.optString("cover", null)?.toSimpleImageHolder(),
                description = obj.optString("description", null),
                trackCount = if (obj.has("trackCount")) obj.optLong("trackCount") else null,
                extras = objToMap(obj.optJSONObject("extras"))
            )
        }.getOrNull()
    }

    private fun parseStreamableMedia(
        result: String, original: Streamable
    ): Streamable.Media? {
        return runCatching {
            val cleanStr = result.trim().removeSurrounding("\"")
            val obj = JSONObject(cleanStr)
            val type = obj.optString("type", "server").lowercase()

            when (type) {
                "server" -> {
                    val sourcesArr = obj.getJSONArray("sources")
                    val sources = mutableListOf<Streamable.Source>()
                    for (i in 0 until sourcesArr.length()) {
                        val s = sourcesArr.getJSONObject(i)
                        val headers = mutableMapOf<String, String>()
                        s.optJSONObject("headers")?.keys()?.forEach { key ->
                            headers[key] = s.getJSONObject("headers").getString(key)
                        }
                        val sid = s.optString("id", original.id)
                        val url = s.optString("url", sid)
                        sources.add(Streamable.Source.Http(
                            request = NetworkRequest(url = url, headers = headers),
                            type = when (s.optString("type", "Progressive").uppercase()) {
                                "HLS" -> Streamable.SourceType.HLS
                                "DASH" -> Streamable.SourceType.DASH
                                else -> Streamable.SourceType.Progressive
                            },
                            quality = s.optInt("quality", 0),
                            title = s.optString("title", null) ?: original.title,
                            isVideo = s.optBoolean("isVideo", false),
                            isLive = s.optBoolean("isLive", false)
                        ))
                    }
                    Streamable.Media.Server(sources, obj.optBoolean("merged", false))
                }
                "background" -> {
                    val bg = obj.getJSONObject("request")
                    Streamable.Media.Background(NetworkRequest(
                        url = bg.getString("url"),
                        headers = bg.optJSONObject("headers")
                            ?.let { h -> h.keys().asSequence().associateWith { h.getString(it) } }
                            ?: emptyMap()
                    ))
                }
                "subtitle" -> Streamable.Media.Subtitle(
                    url = obj.getString("url"),
                    type = when (obj.optString("type", "VTT").uppercase()) {
                        "SRT" -> Streamable.SubtitleType.SRT
                        "ASS" -> Streamable.SubtitleType.ASS
                        else -> Streamable.SubtitleType.VTT
                    }
                )
                "single" -> {
                    val m = obj.getJSONObject("media")
                    val headers = mutableMapOf<String, String>()
                    m.optJSONObject("headers")?.keys()?.forEach { key ->
                        headers[key] = m.getJSONObject("headers").getString(key)
                    }
                    val source = Streamable.Source.Http(
                        request = NetworkRequest(url = m.getString("url"), headers = headers),
                        type = when (m.optString("type", "Progressive").uppercase()) {
                            "HLS" -> Streamable.SourceType.HLS
                            "DASH" -> Streamable.SourceType.DASH
                            else -> Streamable.SourceType.Progressive
                        },
                        quality = m.optInt("quality", 0),
                        title = m.optString("title", null) ?: original.title,
                        isVideo = m.optBoolean("isVideo", false),
                        isLive = m.optBoolean("isLive", false)
                    )
                    Streamable.Media.Server(listOf(source), false)
                }
                else -> {
                    // 无法识别的结构走 simpleServerMedia 兜底
                    null
                }
            }
        }.getOrNull()
    }

    // ==================== 工具函数 ====================

    private fun trackToJsonObject(track: Track): JSONObject {
        val obj = JSONObject()
        obj.put("id", track.id)
        obj.put("title", track.title)
        obj.put("type", track.type.name)
        track.cover?.toString()?.let { obj.put("cover", it) }
        track.duration?.let { obj.put("duration", it) }
        track.description?.let { obj.put("description", it) }
        track.subtitle?.let { obj.put("subtitle", it) }

        val artists = JSONArray()
        track.artists.forEach { a ->
            val aObj = JSONObject()
            aObj.put("id", a.id)
            aObj.put("name", a.name)
            a.cover?.toString()?.let { aObj.put("cover", it) }
            artists.put(aObj)
        }
        obj.put("artists", artists)

        val streamables = JSONArray()
        track.streamables.forEach { s ->
            val sObj = JSONObject()
            sObj.put("id", s.id)
            sObj.put("quality", s.quality)
            sObj.put("type", s.type.name)
            s.title?.let { sObj.put("title", it) }
            streamables.put(sObj)
        }
        obj.put("streamables", streamables)

        track.album?.let { album ->
            val aObj = JSONObject()
            aObj.put("id", album.id)
            aObj.put("title", album.title)
            album.cover?.toString()?.let { aObj.put("cover", it) }
            obj.put("album", aObj)
        }

        if (track.extras.isNotEmpty()) {
            obj.put("extras", JSONObject(track.extras))
        }
        obj.put("isExplicit", track.isExplicit)
        obj.put("isRadioSupported", track.isRadioSupported)
        obj.put("isPlayable", track.isPlayable is Track.Playable.Yes)
        return obj
    }

    private fun simpleServerMedia(streamable: Streamable): Streamable.Media {
        // 非 http(s) 的 id 拼不出合法 URL，抛出让上层走报错链而不是生成坏链接
        val id = streamable.id
        if (!id.startsWith("http://") && !id.startsWith("https://")) {
            throw ClientException.NotSupported("Invalid streamable url: $id")
        }
        return Streamable.Media.Server(
            listOf(Streamable.Source.Http(
                request = NetworkRequest(url = id),
                quality = streamable.quality
            )),
            merged = false
        )
    }

    /** 销毁底层引擎，供仓库刷新后释放旧实例（engine 未初始化时为空操作） */
    fun destroy() {
        engine?.destroy()
    }

    companion object {
        private fun emptyFeed(): Feed<Shelf> = listOf<Shelf>().toFeed()

        private fun String.toSimpleImageHolder(): ImageHolder? {
            if (!startsWith("http")) return null
            return ImageHolder.NetworkRequestImageHolder(
                NetworkRequest(url = this), crop = false
            )
        }

        private fun objToMap(obj: JSONObject?): Map<String, String> {
            if (obj == null) return emptyMap()
            val map = mutableMapOf<String, String>()
            obj.keys().forEach { key ->
                val value = obj.opt(key)
                when (value) {
                    is String -> map[key] = value
                    is Number -> map[key] = value.toString()
                    is Boolean -> map[key] = value.toString()
                }
            }
            return map
        }
    }
}
