package dev.brahmkshatriya.echo.ui.extensions.scripting

import android.os.Bundle
import android.text.Editable
import android.text.TextWatcher
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import androidx.fragment.app.Fragment
import androidx.lifecycle.lifecycleScope
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.brahmkshatriya.echo.R
import dev.brahmkshatriya.echo.databinding.FragmentScriptEditorBinding
import dev.brahmkshatriya.echo.ui.common.UiViewModel.Companion.applyBackPressCallback
import dev.brahmkshatriya.echo.ui.common.UiViewModel.Companion.applyInsetsWithChild
import dev.brahmkshatriya.echo.ui.common.SnackBarHandler.Companion.createSnack
import dev.brahmkshatriya.echo.utils.ContextUtils.observe
import dev.brahmkshatriya.echo.utils.ui.AnimationUtils.setupTransition
import dev.brahmkshatriya.echo.utils.ui.AutoClearedValue.Companion.autoCleared
import kotlinx.coroutines.launch
import org.koin.androidx.viewmodel.ext.android.activityViewModel

class ScriptEditorFragment : Fragment() {

    private var binding by autoCleared<FragmentScriptEditorBinding>()
    private val viewModel by activityViewModel<ScriptViewModel>()

    private var fileName: String? = null
    private var hasChanges = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        fileName = arguments?.getString(ARG_FILE_NAME)
    }

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        binding = FragmentScriptEditorBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        setupTransition(view)
        applyInsetsWithChild(binding.appBarLayout, binding.codeEditor)
        applyBackPressCallback()

        binding.toolBar.setNavigationOnClickListener {
            if (hasChanges) {
                MaterialAlertDialogBuilder(requireContext())
                    .setTitle(R.string.unsaved_changes)
                    .setMessage(R.string.unsaved_changes_message)
                    .setPositiveButton(R.string.save) { _, _ -> saveAndExit() }
                    .setNegativeButton(R.string.discard) { _, _ -> parentFragmentManager.popBackStack() }
                    .setNeutralButton(R.string.cancel, null)
                    .show()
            } else {
                parentFragmentManager.popBackStack()
            }
        }

        binding.toolBar.setOnMenuItemClickListener { item ->
            when (item.itemId) {
                R.id.menu_save -> {
                    saveScript()
                    true
                }
                else -> false
            }
        }

        // 加载脚本内容
        fileName?.let { name ->
            binding.toolBar.title = name
            observe(viewModel.editorContent) { content ->
                binding.codeEditor.setText(content)
                binding.codeEditor.setSelection(content.length)
                // setText 会触发 TextWatcher，回填不算用户改动
                hasChanges = false
            }
            observe(viewModel.loadError) { error ->
                binding.toolBar.menu.findItem(R.id.menu_save)?.isEnabled = !error
                if (error) createSnack(getString(R.string.script_load_failed))
            }
            viewModel.loadScript(name)
        }

        // 监听内容变化
        binding.codeEditor.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {
                hasChanges = true
            }
            override fun afterTextChanged(s: Editable?) {}
        })
    }

    private fun saveScript() {
        val name = fileName ?: return
        val content = binding.codeEditor.text.toString()
        viewLifecycleOwner.lifecycleScope.launch {
            val saved = performSave(name, content)
            createSnack(getString(if (saved) R.string.script_saved else R.string.script_save_failed))
        }
    }

    private fun saveAndExit() {
        val name = fileName ?: return
        val content = binding.codeEditor.text.toString()
        viewLifecycleOwner.lifecycleScope.launch {
            if (performSave(name, content)) {
                parentFragmentManager.popBackStack()
            } else {
                // 保存失败时留在编辑器，避免丢改动
                createSnack(getString(R.string.script_save_failed))
            }
        }
    }

    private suspend fun performSave(name: String, content: String): Boolean {
        if (viewModel.loadError.value) return false
        val saved = viewModel.saveScript(name, content)
        if (saved) hasChanges = false
        return saved
    }

    companion object {
        private const val ARG_FILE_NAME = "file_name"

        fun getBundle(fileName: String): Bundle {
            return Bundle().apply {
                putString(ARG_FILE_NAME, fileName)
            }
        }
    }
}
