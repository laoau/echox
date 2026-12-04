package dev.brahmkshatriya.echo.extensions.scripting

import android.util.Log
import dev.brahmkshatriya.echo.common.models.ExtensionType

/**
 * 从 JS 文件解析出的脚本扩展元数据
 */
data class ScriptMetadata(
    val id: String,
    val name: String,
    val version: String,
    val type: ExtensionType,
    val author: String = "",
    val description: String = "",
    val icon: String? = null,
    val fileName: String
) {
    companion object {
        private val METADATA_REGEX = Regex(
            """// == Metadata ==\s*(.*?)\s*// == End Metadata ==""",
            setOf(RegexOption.DOT_MATCHES_ALL, RegexOption.MULTILINE)
        )
        // [ \t]* 而非 \s+：避免值为空时跨行吞掉下一行的注释
        private val TAG_REGEX = Regex("""//[ \t]*@(\w+)[ \t]*([^\r\n]*)""")
        private val ID_REGEX = Regex("[A-Za-z0-9_-]+")

        /**
         * 从 JS 源码中解析元数据，解析失败时返回 null
         */
        fun fromScript(source: String, fileName: String): ScriptMetadata? {
            val metadataBlock = METADATA_REGEX.find(source)?.groupValues?.getOrNull(1) ?: return null
            val tags = mutableMapOf<String, String>()
            TAG_REGEX.findAll(metadataBlock).forEach { match ->
                val key = match.groupValues[1]
                val value = match.groupValues[2].trim()
                tags[key] = value
            }

            val id = tags["id"] ?: return null
            if (!ID_REGEX.matches(id)) return null
            val name = tags["name"] ?: return null
            val version = tags["version"] ?: "1.0.0"
            val typeTag = tags["type"]
            val typeStr = typeTag?.uppercase() ?: ExtensionType.MISC.name
            val type = runCatching { ExtensionType.valueOf(typeStr) }.getOrElse {
                if (typeTag != null) Log.w("ScriptMetadata", "Invalid @type '$typeTag', fallback to MISC")
                ExtensionType.MISC
            }
            val author = tags["author"] ?: ""
            val description = tags["description"] ?: ""
            val icon = tags["icon"]

            return ScriptMetadata(
                id = id,
                name = name,
                version = version,
                type = type,
                author = author,
                description = description,
                icon = icon,
                fileName = fileName
            )
        }

        /**
         * 生成默认的脚本模板
         */
        fun createTemplate(id: String, name: String, type: ExtensionType): String {
            return """// == Metadata ==
// @id $id
// @name $name
// @version 1.0.0
// @type ${type.name}
// @author
// @description
// == End Metadata ==

// 可用的 API:
// http.get(url, headersJson?) -> 响应文本
// http.post(url, body, headersJson?) -> 响应文本
// json.parse(str) -> 对象
// json.stringify(obj) -> 字符串
// echo.log(msg) -> 输出日志

// === 首页 Feed (必需) ===
function loadHomeFeed() {
  // 返回 Feed JSON 字符串（根级 items，不能包在 data 里）
  // 示例: 返回空 Feed
  return json.stringify({
    items: []
  });
}

// === 搜索 (可选) ===
function loadSearchFeed(query) {
  return json.stringify({
    items: []
  });
}

// === 加载 Track (必需) ===
function loadTrack(trackObj) {
  // trackObj 包含 track 所有字段 + isDownload 布尔值
  // 返回 track 的 JSON 字符串
  return json.stringify(trackObj);
}

// === 加载媒体流 (必需) ===
function loadStreamableMedia(streamableObj) {
  // streamableObj 包含 streamable 所有字段 + isDownload 布尔值
  // 返回媒体 JSON
  return json.stringify({
    type: "server",
    sources: [{ id: streamableObj.id, url: streamableObj.id, quality: 0, type: "Progressive" }],
    merged: false
  });
}
"""
        }
    }
}
