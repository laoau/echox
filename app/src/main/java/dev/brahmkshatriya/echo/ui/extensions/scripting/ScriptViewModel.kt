package dev.brahmkshatriya.echo.ui.extensions.scripting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.brahmkshatriya.echo.extensions.ExtensionLoader
import dev.brahmkshatriya.echo.extensions.scripting.ScriptMetadata
import dev.brahmkshatriya.echo.extensions.scripting.ScriptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * 脚本管理页面的 ViewModel
 */
class ScriptViewModel(
    val extensionLoader: ExtensionLoader
) : ViewModel() {

    val scriptRepository = extensionLoader.scriptRepository

    private val _scripts = MutableStateFlow<List<ScriptFileInfo>>(emptyList())
    val scripts = _scripts.asStateFlow()

    private val _editorContent = MutableStateFlow("")
    val editorContent = _editorContent.asStateFlow()

    private val _currentFileName = MutableStateFlow<String?>(null)
    val currentFileName = _currentFileName.asStateFlow()

    private val _isLoading = MutableStateFlow(false)
    val isLoading = _isLoading.asStateFlow()

    // 脚本读取失败态：保存入口据此禁用，避免用空/旧内容覆盖文件
    private val _loadError = MutableStateFlow(false)
    val loadError = _loadError.asStateFlow()

    private var refreshJob: Job? = null
    private var loadJob: Job? = null

    data class ScriptFileInfo(
        val fileName: String,
        val id: String,
        val name: String,
    )

    init {
        refreshList()
    }

    fun refreshList() {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch(Dispatchers.IO) {
            val files = scriptRepository.listScripts()
            val infos = files.mapNotNull { fileName ->
                val content = scriptRepository.readScript(fileName) ?: return@mapNotNull null
                val meta = ScriptMetadata.fromScript(content, fileName)
                if (meta == null) ScriptFileInfo(fileName, fileName.removeSuffix(".js"), fileName.removeSuffix(".js"))
                else ScriptFileInfo(fileName, meta.id, meta.name)
            }
            _scripts.value = infos
        }
    }

    suspend fun createScript(name: String? = null): Boolean {
        return withContext(Dispatchers.IO) {
            val baseName = if (name != null) {
                name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            } else {
                "my_extension_${System.currentTimeMillis()}"
            }
            val created = runCatching {
                scriptRepository.createScript(baseName, baseName) != null
            }.getOrDefault(false)
            refreshList()
            created
        }
    }

    suspend fun deleteScript(fileName: String) {
        scriptRepository.deleteScript(fileName)
        refreshList()
    }

    fun loadScript(fileName: String) {
        loadJob?.cancel()
        // 同步复位，确保 UI 观察者拿到新一轮加载前的干净状态
        _loadError.value = false
        loadJob = viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            val content = scriptRepository.readScript(fileName)
            if (content == null) {
                // 不回填空串：进入错误态，由 UI 禁用保存
                _loadError.value = true
                _isLoading.value = false
                return@launch
            }
            _currentFileName.value = fileName
            _editorContent.value = content
            _isLoading.value = false
        }
    }

    suspend fun saveScript(fileName: String, content: String): Boolean {
        return withContext(Dispatchers.IO) {
            runCatching {
                scriptRepository.saveScript(fileName, content)
                refreshList()
                true
            }.getOrDefault(false)
        }
    }

    fun setEditorContent(content: String) {
        _editorContent.value = content
    }
}
