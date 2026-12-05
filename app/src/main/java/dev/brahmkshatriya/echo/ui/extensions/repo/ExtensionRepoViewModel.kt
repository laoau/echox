package dev.brahmkshatriya.echo.ui.extensions.repo

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import dev.brahmkshatriya.echo.di.App
import dev.brahmkshatriya.echo.extensions.ExtensionLoader
import dev.brahmkshatriya.echo.utils.ExtensionRepo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import java.io.File

class ExtensionRepoViewModel(
    private val app: App,
    private val extensionLoader: ExtensionLoader,
) : ViewModel() {

    data class Item(
        val extension: dev.brahmkshatriya.echo.utils.RepoExtension,
        val installed: Boolean,
        val downloading: Boolean = false,
        val downloadUrl: String? = null,
    )

    data class UiState(
        val loading: Boolean = false,
        val items: List<Item> = emptyList(),
        val error: String? = null,
    )

    var onDownloaded: ((File) -> Unit)? = null

    private val client = OkHttpClient()
    val state = MutableStateFlow(UiState())

    private fun installedIds() = extensionLoader.all.value.map { it.id }.toSet()

    fun refresh() = viewModelScope.launch {
        val url = ExtensionRepo.getRepoUrl(app.context)
        if (url == null) {
            state.value = UiState(error = "未配置仓库地址")
            return@launch
        }
        state.value = state.value.copy(loading = true, error = null)
        val installed = installedIds()
        val result = runCatching { ExtensionRepo.fetch(url, client) }.getOrElse {
            state.value = UiState(error = it.message ?: it.toString())
            return@launch
        }
        state.value = UiState(items = result.extensions.map { ext ->
            Item(ext, installed = ext.id in installed)
        })
    }

    fun download(item: Item) = viewModelScope.launch {
        if (item.downloading) return@launch
        setDownloading(item, true)
        val file = runCatching { ExtensionRepo.download(app.context, item.extension.url, client) }.getOrElse {
            setDownloading(item, false)
            app.throwFlow.emit(it)
            return@launch
        }
        val verified = runCatching {
            withContext(Dispatchers.IO) {
                ExtensionRepo.verifyId(app.context, extensionLoader.parser, file, item.extension.id)
            }
        }.getOrElse {
            setDownloading(item, false)
            app.throwFlow.emit(it)
            return@launch
        }
        setDownloading(item, false)
        state.update { s ->
            s.copy(items = s.items.map { if (it.extension.id == verified) it.copy(installed = true) else it })
        }
        onDownloaded?.invoke(file)
    }

    private fun setDownloading(item: Item, value: Boolean) = state.update { s ->
        s.copy(items = s.items.map {
            if (it.extension.id == item.extension.id) it.copy(downloading = value) else it
        })
    }
}
