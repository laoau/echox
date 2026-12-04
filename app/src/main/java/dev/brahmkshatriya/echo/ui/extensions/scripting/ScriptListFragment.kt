package dev.brahmkshatriya.echo.ui.extensions.scripting

import android.os.Bundle
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.TextView
import androidx.core.view.isVisible
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.brahmkshatriya.echo.R
import dev.brahmkshatriya.echo.databinding.FragmentScriptListBinding
import dev.brahmkshatriya.echo.ui.common.FragmentUtils.openFragment
import dev.brahmkshatriya.echo.ui.common.UiViewModel.Companion.applyBackPressCallback
import dev.brahmkshatriya.echo.ui.common.UiViewModel.Companion.applyInsets
import dev.brahmkshatriya.echo.ui.common.UiViewModel.Companion.applyInsetsWithChild
import dev.brahmkshatriya.echo.ui.common.SnackBarHandler.Companion.createSnack
import dev.brahmkshatriya.echo.utils.ContextUtils.observe
import dev.brahmkshatriya.echo.utils.ui.AnimationUtils.setupTransition
import dev.brahmkshatriya.echo.utils.ui.AutoClearedValue.Companion.autoCleared
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.activityViewModel

class ScriptListFragment : Fragment() {

    private var binding by autoCleared<FragmentScriptListBinding>()
    private val viewModel by activityViewModel<ScriptViewModel>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        binding = FragmentScriptListBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupTransition(view)
        applyInsetsWithChild(binding.appBarLayout, binding.recyclerView, 104) {
            binding.fabContainer.applyInsets(it)
        }
        applyBackPressCallback()

        binding.toolBar.setNavigationOnClickListener {
            parentFragmentManager.popBackStack()
        }

        binding.recyclerView.layoutManager = LinearLayoutManager(requireContext())
        binding.recyclerView.adapter = ScriptListAdapter(
            onItemClick = { info ->
                openFragment<ScriptEditorFragment>(
                    bundle = ScriptEditorFragment.getBundle(info.fileName)
                )
            },
            onItemLongClick = { info ->
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.delete_script)
                    .setMessage(R.string.delete_script_confirm)
                    .setPositiveButton(R.string.delete) { _, _ ->
                        lifecycleScope.launch {
                            viewModel.deleteScript(info.fileName)
                            createSnack(getString(R.string.script_deleted))
                        }
                    }
                    .setNegativeButton(R.string.cancel, null)
                    .show()
            }
        )

        observe(viewModel.scripts) { scripts ->
            binding.emptyView.isVisible = scripts.isEmpty()
            (binding.recyclerView.adapter as? ScriptListAdapter)?.submitList(scripts)
        }

        binding.fabAddScript.setOnClickListener {
            val input = EditText(requireContext())
            input.hint = "my_extension"
            MaterialAlertDialogBuilder(requireContext())
                .setTitle(R.string.create_script)
                .setView(input)
                .setPositiveButton(R.string.create) { _, _ ->
                    val name = input.text.toString().trim()
                    lifecycleScope.launch {
                        val created = viewModel.createScript(name.ifEmpty { null })
                        createSnack(getString(
                            if (created) R.string.script_created
                            else R.string.script_create_failed
                        ))
                    }
                }
                .setNegativeButton(R.string.cancel, null)
                .show()
        }
    }
}

/**
 * 脚本列表适配器
 */
private class ScriptListAdapter(
    private val onItemClick: (ScriptViewModel.ScriptFileInfo) -> Unit,
    private val onItemLongClick: (ScriptViewModel.ScriptFileInfo) -> Unit
) : RecyclerView.Adapter<ScriptListAdapter.ViewHolder>() {

    private var items = listOf<ScriptViewModel.ScriptFileInfo>()

    fun submitList(list: List<ScriptViewModel.ScriptFileInfo>) {
        items = list
        notifyDataSetChanged()
    }

    override fun onCreateViewHolder(parent: ViewGroup, viewType: Int): ViewHolder {
        val view = LayoutInflater.from(parent.context)
            .inflate(android.R.layout.simple_list_item_2, parent, false)
        return ViewHolder(view)
    }

    override fun onBindViewHolder(holder: ViewHolder, position: Int) {
        val item = items[position]
        holder.text1.text = item.name
        holder.text2.text = "${item.fileName}"
        holder.itemView.setOnClickListener { onItemClick(item) }
        holder.itemView.setOnLongClickListener {
            onItemLongClick(item)
            true
        }
    }

    override fun getItemCount() = items.size

    class ViewHolder(view: View) : RecyclerView.ViewHolder(view) {
        val text1: TextView = view.findViewById(android.R.id.text1)
        val text2: TextView = view.findViewById(android.R.id.text2)
    }
}
