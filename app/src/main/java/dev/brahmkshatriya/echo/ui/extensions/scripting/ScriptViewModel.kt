package dev.brahmkshatriya.echo.ui.extensions.scripting

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.brahmkshatriya.echo.extensions.ExtensionLoader
import dev.brahmkshatriya.echo.extensions.scripting.ScriptRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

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

    data class ScriptFileInfo(
        val fileName: String,
        val id: String,
        val name: String,
    )

    init {
        refreshList()
    }

    fun refreshList() {
        viewModelScope.launch(Dispatchers.IO) {
            val files = scriptRepository.listScripts()
            val infos = files.mapNotNull { fileName ->
                val content = scriptRepository.readScript(fileName) ?: return@mapNotNull null
                val meta = dev.brahmkshatriya.echo.extensions.scripting.ScriptMetadata.fromScript(content, fileName)
                if (meta == null) ScriptFileInfo(fileName, fileName.removeSuffix(".js"), fileName.removeSuffix(".js"))
                else ScriptFileInfo(fileName, meta.id, meta.name)
            }
            _scripts.value = infos
        }
    }

    fun createScript(name: String? = null) {
        viewModelScope.launch(Dispatchers.IO) {
            val baseName = if (name != null) {
                name.replace(Regex("[^a-zA-Z0-9_\\-]"), "_")
            } else {
                "my_extension_${System.currentTimeMillis()}"
            }
            scriptRepository.createScript(baseName, baseName)
            refreshList()
        }
    }

    fun deleteScript(fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            scriptRepository.deleteScript(fileName)
            refreshList()
        }
    }

    fun loadScript(fileName: String) {
        viewModelScope.launch(Dispatchers.IO) {
            _isLoading.value = true
            val content = scriptRepository.readScript(fileName) ?: ""
            _currentFileName.value = fileName
            _editorContent.value = content
            _isLoading.value = false
        }
    }

    fun saveScript(fileName: String, content: String) {
        viewModelScope.launch(Dispatchers.IO) {
            scriptRepository.saveScript(fileName, content)
            refreshList()
        }
    }

    fun setEditorContent(content: String) {
        _editorContent.value = content
    }

    fun updateExtensionLoader() {
        viewModelScope.launch(Dispatchers.IO) {
            scriptRepository.refresh()
        }
    }
}
