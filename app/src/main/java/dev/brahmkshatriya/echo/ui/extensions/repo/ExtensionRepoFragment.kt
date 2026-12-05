package dev.brahmkshatriya.echo.ui.extensions.repo

import android.os.Bundle
import androidx.fragment.app.Fragment
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import androidx.core.view.isVisible
import androidx.recyclerview.widget.DiffUtil
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.ListAdapter
import androidx.recyclerview.widget.RecyclerView
import dev.brahmkshatriya.echo.R
import dev.brahmkshatriya.echo.common.models.ImageHolder.Companion.toImageHolder
import dev.brahmkshatriya.echo.common.models.ImageHolder.Companion.toResourceImageHolder
import dev.brahmkshatriya.echo.databinding.FragmentExtensionRepoBinding
import dev.brahmkshatriya.echo.databinding.ItemExtensionRepoBinding
import dev.brahmkshatriya.echo.ui.extensions.ExtensionsViewModel
import dev.brahmkshatriya.echo.ui.settings.BaseSettingsFragment
import dev.brahmkshatriya.echo.utils.ContextUtils.observe
import dev.brahmkshatriya.echo.utils.image.ImageUtils.loadAsCircle
import org.koin.androidx.viewmodel.ext.android.activityViewModel
import org.koin.androidx.viewmodel.ext.android.viewModel

class ExtensionRepoFragment : BaseSettingsFragment() {
    override val title get() = getString(R.string.extension_repository)
    override val icon get() = R.drawable.ic_extension_32dp.toResourceImageHolder()
    override val creator = { RepoFragment() }

    class RepoFragment : Fragment() {

        override fun onCreateView(
            inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
        ): View {
            val binding = FragmentExtensionRepoBinding.inflate(inflater, container, false)
            val viewModel by viewModel<ExtensionRepoViewModel>()
            val extensionsViewModel by activityViewModel<ExtensionsViewModel>()
            val adapter = Adapter { viewModel.download(it) }

            binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
            binding.recyclerView.adapter = adapter
            binding.refreshButton.setOnClickListener { viewModel.refresh() }

            viewModel.onDownloaded = { file ->
                extensionsViewModel.installWithPrompt(listOf(file))
            }
            observe(viewModel.state) { state ->
                binding.loading.root.isVisible = state.loading
                adapter.submitList(state.items)
            }
            viewModel.refresh()
            return binding.root
        }
    }

    class Adapter(
        val onDownload: (ExtensionRepoViewModel.Item) -> Unit
    ) : ListAdapter<ExtensionRepoViewModel.Item, Adapter.ViewHolder>(Diff) {

        object Diff : DiffUtil.ItemCallback<ExtensionRepoViewModel.Item>() {
            override fun areItemsTheSame(
                oldItem: ExtensionRepoViewModel.Item, newItem: ExtensionRepoViewModel.Item
            ) = oldItem.extension.id == newItem.extension.id

            override fun areContentsTheSame(
                oldItem: ExtensionRepoViewModel.Item, newItem: ExtensionRepoViewModel.Item
            ) = oldItem == newItem
        }

        inner class ViewHolder(val binding: ItemExtensionRepoBinding) :
            RecyclerView.ViewHolder(binding.root)

        override fun onCreateViewHolder(parent: ViewGroup, viewType: Int) = ViewHolder(
            ItemExtensionRepoBinding.inflate(LayoutInflater.from(parent.context), parent, false)
        )

        override fun onBindViewHolder(holder: ViewHolder, position: Int) {
            val item = getItem(position)
            val binding = holder.binding
            val context = binding.root.context
            binding.extensionName.text =
                if (item.installed) context.getString(R.string.extension_installed, item.extension.name)
                else item.extension.name
            binding.extensionSubtitle.text = item.extension.subtitle ?: item.extension.id
            item.extension.iconUrl?.toImageHolder()
                .loadAsCircle<ImageView>(binding.itemExtension, R.drawable.ic_extension_32dp) {
                    binding.itemExtension.setImageDrawable(it)
                }
            binding.installButton.apply {
                isEnabled = !item.installed && !item.downloading
                text = when {
                    item.downloading -> context.getString(R.string.loading)
                    item.installed -> context.getString(R.string.installed)
                    else -> context.getString(R.string.download)
                }
                setOnClickListener { onDownload(item) }
            }
        }
    }
}
