package dev.brahmkshatriya.echo.utils

import android.content.Context
import dev.brahmkshatriya.echo.common.helpers.ContinuationCallback.Companion.await
import dev.brahmkshatriya.echo.common.models.ImportType
import dev.brahmkshatriya.echo.extensions.repo.ExtensionParser
import dev.brahmkshatriya.echo.utils.ContextUtils.getSettings
import dev.brahmkshatriya.echo.utils.Serializer.toData
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import okhttp3.OkHttpClient
import okhttp3.Request
import okio.use
import java.io.File

/**
 * 扩展仓库清单：一个 JSON 里列出多个扩展，[url] 为 APK 直链。
 */
@Serializable
data class RepoManifest(
    val name: String? = null,
    val extensions: List<RepoExtension> = emptyList()
)

@Serializable
data class RepoExtension(
    val id: String,
    val name: String,
    val subtitle: String? = null,
    val iconUrl: String? = null,
    val url: String
)

object ExtensionRepo {
    const val KEY_URL = "extension_repo_url"

    fun getRepoUrl(context: Context): String? =
        context.getSettings().getString(KEY_URL, null)?.takeIf { it.isNotBlank() }

    suspend fun fetch(url: String, client: OkHttpClient): RepoManifest =
        withContext(Dispatchers.IO) {
            val request = Request.Builder().url(url).build()
            client.newCall(request).await().use { response ->
                if (!response.isSuccessful) error("HTTP ${response.code}")
                response.body.string().toData<RepoManifest>().getOrThrow()
            }
        }

    suspend fun download(context: Context, url: String, client: OkHttpClient): File =
        AppUpdater.downloadUpdate(context, url, client).getOrThrow()

    /** 用 APK 内的真实 id 校验清单条目，避免 JSON 手误导致重复安装 */
    fun verifyId(context: Context, parser: ExtensionParser, file: File, expected: String): String {
        val real = parser.parseManifest(file, ImportType.File).id
        require(real == expected) { "Id mismatch: expected $expected, got $real" }
        return real
    }
}
