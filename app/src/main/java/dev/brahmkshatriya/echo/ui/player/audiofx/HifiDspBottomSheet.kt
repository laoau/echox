package dev.brahmkshatriya.echo.ui.player.audiofx

import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.text.TextUtils
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import androidx.core.graphics.ColorUtils
import com.google.android.material.bottomsheet.BottomSheetDialogFragment
import com.google.android.material.chip.Chip
import com.google.android.material.dialog.MaterialAlertDialogBuilder
import dev.brahmkshatriya.echo.R
import dev.brahmkshatriya.echo.databinding.DialogHifiDspBinding
import dev.brahmkshatriya.echo.databinding.ItemHifiBandBinding
import dev.brahmkshatriya.echo.playback.renderer.JamesDsp
import dev.brahmkshatriya.echo.utils.ui.AutoClearedValue.Companion.autoCleared

/**
 * HiFi DSP 调节面板：10 组预设 + 曲线可视化 + 8 段微调 + 前置增益 + 交叉馈送。
 *
 * 每次改动立刻写 SharedPreferences，播放中的 JamesDspSink 每个 buffer 轮询一次配置，
 * 所以调一下滑块就能听见，不需要重开播放。EQ 每次都是 pchip 插值 + IIR 12 阶重建，
 * 只重设计滤波器系数，不重建卷积器，代价很小。
 */
class HifiDspBottomSheet : BottomSheetDialogFragment() {

    private var binding by autoCleared<DialogHifiDspBinding>()

    private var config = JamesDsp.DspConfig()
    private val bandRows = mutableListOf<ItemHifiBandBinding>()
    private val positiveBars = mutableListOf<View>()
    private val negativeBars = mutableListOf<View>()

    override fun onCreateView(
        inflater: LayoutInflater, container: ViewGroup?, savedInstanceState: Bundle?
    ): View {
        binding = DialogHifiDspBinding.inflate(inflater, container, false)
        return binding.root
    }

    override fun onViewCreated(view: View, savedInstanceState: Bundle?) {
        val context = requireContext()
        config = JamesDsp.readPrefs(context)
        binding.topAppBar.setNavigationOnClickListener { dismiss() }
        binding.topAppBar.setOnMenuItemClickListener {
            if (it.itemId == R.id.menu_refresh) {
                MaterialAlertDialogBuilder(context)
                    .setTitle(R.string.hifi_reset_all)
                    .setPositiveButton(R.string.reset) { _, _ ->
                        config = JamesDsp.DspConfig()
                        persist()
                        renderAll()
                    }
                    .setNegativeButton(android.R.string.cancel, null)
                    .show()
                true
            } else false
        }
        buildCurve()
        buildPresets()
        buildBands()
        buildGain()
        buildCrossfeed()
        renderAll()
    }

    private fun persist() = JamesDsp.writePrefs(requireContext(), config)

    // ---------------------------------------------------------------- 预设

    private fun buildPresets() {
        val context = requireContext()
        binding.presetGroup.removeAllViews()
        JamesDsp.EQ_PRESETS.forEachIndexed { index, preset ->
            val chip = Chip(context)
            // id 不能是 0：ChipGroup 用 View id 记录选中项，0 等于 NO_ID 会选不中
            chip.id = index + 1
            chip.text = context.getString(preset.nameRes)
            chip.ellipsize = TextUtils.TruncateAt.END
            chip.isCheckable = true
            chip.textSize = 13f
            binding.presetGroup.addView(chip)
        }
        binding.presetGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val preset = JamesDsp.EQ_PRESETS.getOrNull(checkedId - 1)
                ?: return@setOnCheckedStateChangeListener
            if (preset.id == config.presetId) return@setOnCheckedStateChangeListener
            config = config.copy(presetId = preset.id)
            persist()
            updateCurve()
            refreshHeader()
        }
    }

    /**
     * 曲线柱状图：以中线为 0dB，正增益向上、负增益向下。
     * 直接按 15 点实际下发值绘制，用户调微调滑块时形状实时变化，
     * 所以"预设长什么样"是看得见的，不用靠耳朵猜。
     *
     * 结构只建一次（[buildCurve]），之后只改柱子高度（[updateCurve]），
     * 拖动滑块时不会反复 inflate 几十个 View。
     */
    private fun buildCurve() {
        val context = requireContext()
        val density = resources.displayMetrics.density
        val positive = resolveColor(
            context, androidx.appcompat.R.attr.colorPrimary, android.R.attr.colorAccent
        )
        val negative = ColorUtils.setAlphaComponent(positive, 0x66)
        binding.curveBars.removeAllViews()
        positiveBars.clear()
        negativeBars.clear()
        for (i in 0 until CURVE_POINTS) {
            val column = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f)
                    .apply {
                        marginStart = (1.5f * density).toInt()
                        marginEnd = (1.5f * density).toInt()
                    }
            }
            val top = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.BOTTOM
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val bottom = LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL
                gravity = android.view.Gravity.TOP
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f)
            }
            val posBar = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
                background = bar(positive, density)
            }
            val negBar = View(context).apply {
                layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0)
                background = bar(negative, density)
            }
            top.addView(posBar)
            bottom.addView(negBar)
            column.addView(top)
            column.addView(bottom)
            binding.curveBars.addView(column)
            positiveBars.add(posBar)
            negativeBars.add(negBar)
        }
    }

    private fun updateCurve() {
        val density = resources.displayMetrics.density
        val gains = JamesDsp.gainsOf(config)
        val maxAbs = gains.maxOfOrNull { kotlin.math.abs(it) } ?: 0.0
        val ref = kotlin.math.max(CURVE_MIN_RANGE_DB, maxAbs)
        val half = (CURVE_HALF_HEIGHT_DP * density).toInt()
        val minLen = (1.5f * density).toInt()
        gains.forEachIndexed { i, gain ->
            if (i >= positiveBars.size) return@forEachIndexed
            val ratio = (kotlin.math.abs(gain) / ref).coerceIn(0.0, 1.0)
            val len = (ratio * half).toInt().let { if (gain == 0.0) 0 else it.coerceAtLeast(minLen) }
            positiveBars[i].layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, if (gain > 0) len else 0
            )
            negativeBars[i].layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, if (gain < 0) len else 0
            )
        }
    }

    private fun bar(color: Int, density: Float) = GradientDrawable().apply {
        setColor(color)
        cornerRadius = 2f * density
    }

    /** 依次尝试多个主题属性，取第一个解析出颜色的；全失败时退回系统强调色。 */
    private fun resolveColor(context: Context, vararg attrs: Int): Int {
        for (attr in attrs) {
            val typed = context.obtainStyledAttributes(intArrayOf(attr))
            val color = typed.getColor(0, 0)
            typed.recycle()
            if (color != 0) return color
        }
        return context.getColor(android.R.color.holo_blue_light)
    }

    private fun refreshHeader() {
        binding.headerSubtitle.text = JamesDsp.summaryOf(requireContext(), config)
    }

    // ---------------------------------------------------------------- 频段

    private fun buildBands() {
        binding.bandRows.removeAllViews()
        bandRows.clear()
        for (i in 0 until JamesDsp.BAND_COUNT) {
            val row = ItemHifiBandBinding.inflate(layoutInflater, binding.bandRows, true)
            row.bandLabel.text = JamesDsp.formatFreq(JamesDsp.BAND_FREQS[i])
            row.bandSlider.valueFrom = -12f
            row.bandSlider.valueTo = 12f
            row.bandSlider.stepSize = 1f
            row.bandSlider.value = config.bands[i].toFloat().coerceIn(-12f, 12f)
            row.bandValue.text = dbText(config.bands[i])
            row.bandSlider.addOnChangeListener { _, value, fromUser ->
                if (!fromUser) return@addOnChangeListener
                row.bandValue.text = dbText(value.toInt())
                config = config.copy(bands = config.bands.toMutableList().apply { set(i, value.toInt()) })
                persist()
                updateCurve()
                refreshHeader()
            }
            bandRows.add(row)
        }
        binding.resetBands.setOnClickListener {
            config = config.copy(bands = List(JamesDsp.BAND_COUNT) { 0 })
            persist()
            bandRows.forEach { it.bandSlider.value = 0f }
            refreshBandTexts()
            updateCurve()
            refreshHeader()
        }
    }

    // ---------------------------------------------------------------- 输出

    private fun buildGain() {
        val value = config.gainDb.coerceIn(JamesDsp.GAIN_MIN, JamesDsp.GAIN_MAX)
        binding.preGainSlider.valueFrom = JamesDsp.GAIN_MIN.toFloat()
        binding.preGainSlider.valueTo = JamesDsp.GAIN_MAX.toFloat()
        binding.preGainSlider.stepSize = 1f
        binding.preGainSlider.value = value.toFloat()
        binding.preGainValue.text = dbText(value)
        binding.preGainSlider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.preGainValue.text = dbText(v.toInt())
            config = config.copy(gainDb = v.toInt())
            persist()
            refreshHeader()
        }
    }

    private fun buildCrossfeed() {
        val context = requireContext()
        binding.crossfeedSwitch.isChecked = config.crossfeed
        binding.crossfeedRow.setOnClickListener {
            binding.crossfeedSwitch.isChecked = !binding.crossfeedSwitch.isChecked
        }
        binding.crossfeedSwitch.setOnCheckedChangeListener { _, checked ->
            config = config.copy(crossfeed = checked)
            persist()
            refreshCrossfeedEnabled()
            refreshHeader()
        }

        val feed = config.feedDb.coerceIn(JamesDsp.FEED_MIN, JamesDsp.FEED_MAX)
        binding.feedSlider.valueFrom = JamesDsp.FEED_MIN.toFloat()
        binding.feedSlider.valueTo = JamesDsp.FEED_MAX.toFloat()
        binding.feedSlider.stepSize = 1f
        binding.feedSlider.value = feed.toFloat()
        binding.feedValue.text = "$feed dB"
        binding.feedSlider.addOnChangeListener { _, v, fromUser ->
            if (!fromUser) return@addOnChangeListener
            binding.feedValue.text = "${v.toInt()} dB"
            config = config.copy(feedDb = v.toInt())
            persist()
        }

        binding.xfModeGroup.removeAllViews()
        listOf(
            JamesDsp.XF_MODE_CMOY to R.string.crossfeed_mode_cmoy,
            JamesDsp.XF_MODE_JMEIER to R.string.crossfeed_mode_jmeier
        ).forEachIndexed { index, pair ->
            val chip = Chip(context)
            chip.id = index + 1
            chip.text = context.getString(pair.second)
            chip.ellipsize = TextUtils.TruncateAt.END
            chip.isCheckable = true
            chip.textSize = 13f
            binding.xfModeGroup.addView(chip)
        }
        binding.xfModeGroup.setOnCheckedStateChangeListener { _, checkedIds ->
            val checkedId = checkedIds.firstOrNull() ?: return@setOnCheckedStateChangeListener
            val mode = if (checkedId == 1) JamesDsp.XF_MODE_CMOY else JamesDsp.XF_MODE_JMEIER
            if (mode == config.xfMode) return@setOnCheckedStateChangeListener
            config = config.copy(xfMode = mode)
            persist()
        }
    }

    private fun renderAll() {
        val index = JamesDsp.EQ_PRESETS.indexOfFirst { it.id == config.presetId }
        if (index >= 0) binding.presetGroup.check(binding.presetGroup.getChildAt(index).id)
        bandRows.forEachIndexed { i, row ->
            val v = config.bands[i].toFloat().coerceIn(-12f, 12f)
            row.bandSlider.value = v
            row.bandValue.text = dbText(v.toInt())
        }
        val gain = config.gainDb.coerceIn(JamesDsp.GAIN_MIN, JamesDsp.GAIN_MAX)
        binding.preGainSlider.value = gain.toFloat()
        binding.preGainValue.text = dbText(gain)
        binding.crossfeedSwitch.isChecked = config.crossfeed
        val feed = config.feedDb.coerceIn(JamesDsp.FEED_MIN, JamesDsp.FEED_MAX)
        binding.feedSlider.value = feed.toFloat()
        binding.feedValue.text = "$feed dB"
        binding.xfModeGroup.check(if (config.xfMode == JamesDsp.XF_MODE_CMOY) 1 else 2)
        updateCurve()
        refreshHeader()
        refreshCrossfeedEnabled()
    }

    private fun refreshBandTexts() {
        bandRows.forEachIndexed { i, row -> row.bandValue.text = dbText(config.bands[i]) }
    }

    /** 关掉交叉馈送时整块参数淡出且不可点，避免"调了没反应"。 */
    private fun refreshCrossfeedEnabled() {
        val on = config.crossfeed
        binding.xfParams.alpha = if (on) 1f else 0.38f
        binding.feedSlider.isEnabled = on
        binding.xfModeGroup.isEnabled = on
    }

    private fun dbText(gain: Int): String = when {
        gain > 0 -> "+$gain dB"
        else -> "$gain dB"
    }

    override fun onDestroy() {
        // 参数已随每次改动落盘，这里只通知外层音效面板刷新 HiFi 行摘要
        runCatching { parentFragmentManager.setFragmentResult(RESULT, Bundle.EMPTY) }
        super.onDestroy()
    }

    companion object {
        const val TAG = "HifiDspBottomSheet"
        const val RESULT = "hifi_dsp_changed"

        /** 曲线柱数量（与 EQ_FREQS 的 15 点一致）。 */
        private const val CURVE_POINTS = 15

        /** 柱状图中线到边缘的参考高度（dp），实际高度按最大增益缩放。 */
        private const val CURVE_HALF_HEIGHT_DP = 26f

        /** 缩放下限，避免微小曲线被放大成锯齿。 */
        private const val CURVE_MIN_RANGE_DB = 6.0
    }
}