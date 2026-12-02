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
    vararg builtIns: Pair<Metadata, Lazy<ExtensionClient>>,
    // 必须构造时传入：flow 在属性初始化时构建，之后 add 进来的仓库不会生效
    extraRepos: List<ExtensionRepository> = emptyList()
) : ExtensionRepository {

    private val list = builtIns.map { Result.success(it) }
    private val appRepository = AppRepository(scope, context, extensionParser)
    private val fileRepository = FileRepository(context, extensionParser, fileIgnoreFlow)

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