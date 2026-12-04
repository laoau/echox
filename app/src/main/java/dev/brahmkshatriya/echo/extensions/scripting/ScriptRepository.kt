package dev.brahmkshatriya.echo.extensions.scripting

import android.content.Context
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.models.*
import dev.brahmkshatriya.echo.extensions.repo.ExtensionRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File

/**
 * 脚本扩展仓库，管理 scripts/ 目录下的 .js 脚本
 */
class ScriptRepository(context: Context, private val scope: CoroutineScope) : ExtensionRepository {

    private val internalDir = File(context.filesDir, "scripts").apply { mkdirs() }
    // 文档让用户手动放外部目录（Android/data/<pkg>/files/scripts），两个都扫；
    // 同名时外部优先（用户手动管理的副本视为准）
    private val scriptsDirs = listOfNotNull(
        context.getExternalFilesDir("scripts")?.apply { mkdirs() },
        internalDir
    )
    private val appContext = context.applicationContext

    private fun findScript(fileName: String): File? =
        scriptsDirs.firstNotNullOfOrNull { File(it, fileName).takeIf { f -> f.exists() } }

    private val _flow = MutableStateFlow<List<Result<Pair<Metadata, Lazy<ExtensionClient>>>>?>(null)
    override val flow: Flow<List<Result<Pair<Metadata, Lazy<ExtensionClient>>>>?> = _flow.asStateFlow()
    private val refreshMutex = Mutex()

    init {
        // 使用 scope 异步初始化，不阻塞构造线程
        scope.launch(Dispatchers.IO) { refresh() }
    }

    override suspend fun loadExtensions(): List<Result<Pair<Metadata, Lazy<ExtensionClient>>>> {
        return scanScripts()
    }

    /**
     * 扫描 scripts 目录加载所有脚本
     * 引擎在首次使用时才会初始化（通过 ScriptExtension 惰性初始化），不会阻塞主线程
     */
    private suspend fun scanScripts(): List<Result<Pair<Metadata, Lazy<ExtensionClient>>>> {
        return withContext(Dispatchers.IO) {
            val files = scriptsDirs.flatMap { dir ->
                dir.listFiles()?.filter { it.extension == "js" && it.isFile } ?: emptyList()
            }.distinctBy { it.name }

            files.mapNotNull { file ->
                val content = runCatching { file.readText() }.getOrNull() ?: return@mapNotNull null
                val scriptMeta = ScriptMetadata.fromScript(content, file.name) ?: return@mapNotNull null

                val metadata = Metadata(
                    className = "ScriptExtension:${scriptMeta.id}",
                    path = file.absolutePath,
                    importType = ImportType.BuiltIn,
                    type = scriptMeta.type,
                    id = scriptMeta.id,
                    name = scriptMeta.name,
                    version = scriptMeta.version,
                    description = scriptMeta.description,
                    author = scriptMeta.author,
                    icon = scriptMeta.icon?.let {
                        ImageHolder.NetworkRequestImageHolder(
                            NetworkRequest(url = it), crop = false
                        )
                    }
                )

                // 不在 lazy 中初始化引擎，避免 runBlocking 阻塞线程
                // ScriptExtension 内部会在首次调用时异步初始化引擎
                val scriptContent = content
                Result.success(metadata to lazy {
                    ScriptExtension(scriptMeta, scriptContent, appContext)
                })
            }
        }
    }

    // ==================== CRUD 操作 ====================

    suspend fun createScript(id: String, name: String): File? {
        return withContext(Dispatchers.IO) {
            if (!id.matches(Regex("[A-Za-z0-9_-]+"))) return@withContext null
            val fileName = "${id}.js"
            if (findScript(fileName) != null) return@withContext null
            val file = File(scriptsDirs.first(), fileName)
            val template = ScriptMetadata.createTemplate(id, name, ExtensionType.MUSIC)
            writeScriptFile(file, template)
            refresh()
            file
        }
    }

    suspend fun readScript(fileName: String): String? {
        return withContext(Dispatchers.IO) {
            val file = findScript(fileName) ?: return@withContext null
            // 文件可能在 listScripts 与 readText 之间被删（TOCTOU）
            runCatching { file.readText() }.getOrNull()
        }
    }

    suspend fun saveScript(fileName: String, content: String) {
        withContext(Dispatchers.IO) {
            val file = findScript(fileName) ?: File(scriptsDirs.first(), fileName)
            writeScriptFile(file, content)
            refresh()
        }
    }

    suspend fun deleteScript(fileName: String): Boolean {
        return withContext(Dispatchers.IO) {
            val deleted = scriptsDirs.map { File(it, fileName).delete() }.any { it }
            if (deleted) refresh()
            deleted
        }
    }

    suspend fun listScripts(): List<String> {
        return withContext(Dispatchers.IO) {
            scriptsDirs.flatMap { it.listFiles()?.filter { f -> f.extension == "js" } ?: emptyList() }
                .distinctBy { it.name }
                .map { it.name }
        }
    }

    suspend fun scriptExists(id: String): Boolean {
        return withContext(Dispatchers.IO) {
            findScript("${id}.js") != null
        }
    }

    /** 原子写：先写同目录临时文件（非 .js 后缀不会被扫描）再重命名，避免半写文件 */
    private fun writeScriptFile(file: File, content: String) {
        val tmp = File(file.parentFile, ".${file.name}.tmp")
        val renamed = runCatching {
            tmp.writeText(content)
            tmp.renameTo(file)
        }.getOrDefault(false)
        if (!renamed) {
            runCatching { tmp.delete() }
            file.writeText(content)
        }
    }

    suspend fun refresh() {
        refreshMutex.withLock {
            val old = _flow.value
            _flow.value = scanScripts()
            // 释放旧实例已初始化的 WebView；延迟 5 秒避免打断进行中的调用
            old?.let { previous ->
                scope.launch {
                    delay(5_000)
                    previous.forEach { result ->
                        val client = result.getOrNull()?.second ?: return@forEach
                        if (!client.isInitialized()) return@forEach
                        val extension = client.value
                        if (extension is ScriptExtension) extension.destroy()
                    }
                }
            }
        }
    }
}

