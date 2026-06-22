package dev.brahmkshatriya.echo.extensions.repo

import android.content.Context
import dev.brahmkshatriya.echo.common.clients.ExtensionClient
import dev.brahmkshatriya.echo.common.models.Metadata
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import java.io.File

class CombinedRepository(
    scope: CoroutineScope,
    context: Context,
    fileIgnoreFlow: Flow<File?>,
    extensionParser: ExtensionParser,
    vararg builtIns: Pair<Metadata, Lazy<ExtensionClient>>
) : ExtensionRepository {

    private val list = builtIns.map { Result.success(it) }
    private val appRepository = AppRepository(scope, context, extensionParser)
    private val fileRepository = FileRepository(context, extensionParser, fileIgnoreFlow)
    private val extraRepos = mutableListOf<ExtensionRepository>()

    /**
     * 添加额外的扩展仓库（如 ScriptRepository）
     */
    fun addRepository(repo: ExtensionRepository) {
        extraRepos.add(repo)
    }

    override val flow = run {
        var combined = fileRepository.flow.combine(appRepository.flow) { file, app ->
            if (app == null) return@combine null
            list + file + app
        }
        for (repo in extraRepos) {
            combined = combined.combine(repo.flow) { main, extra ->
                if (main == null) return@combine null
                if (extra == null) main else main + extra
            }
        }
        combined.stateIn(scope, SharingStarted.Lazily, list)
    }

    override suspend fun loadExtensions() = flow.first { it != null } ?: list
}