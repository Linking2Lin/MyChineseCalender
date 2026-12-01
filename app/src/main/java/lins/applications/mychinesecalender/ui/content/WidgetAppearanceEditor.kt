package lins.applications.mychinesecalender.ui.content

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.colorResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt
import lins.applications.appwidget.R as WidgetR
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.appearance.WidgetBackgroundMode
import lins.applications.appwidget.appearance.WidgetGradient
import lins.applications.appwidget.appearance.currentSystemWidgetGradient
import lins.applications.appwidget.appearance.formatWidgetArgb
import lins.applications.appwidget.appearance.parseWidgetArgb

@Composable
fun WidgetAppearanceEditor(
    initial: WidgetAppearance,
    saving: Boolean,
    error: String?,
    onConfirm: (WidgetAppearance) -> Unit,
    onBack: () -> Unit,
    preview: @Composable (WidgetAppearance) -> Unit,
) {
    val context = LocalContext.current
    val defaultTop = colorResource(WidgetR.color.widget_gradient_start).toArgb()
    val defaultBottom = colorResource(WidgetR.color.widget_gradient_end).toArgb()
    var firstLine by rememberSaveable { mutableStateOf(initial.firstLine) }
    var secondLine by rememberSaveable { mutableStateOf(initial.secondLine) }
    var backgroundMode by rememberSaveable { mutableStateOf(initial.backgroundMode) }
    var hasCustomGradient by rememberSaveable { mutableStateOf(initial.gradient != null) }
    var top by rememberSaveable { mutableIntStateOf(initial.gradient?.top ?: defaultTop) }
    var bottom by rememberSaveable { mutableIntStateOf(initial.gradient?.bottom ?: defaultBottom) }
    var topText by rememberSaveable { mutableStateOf(formatWidgetArgb(top)) }
    var bottomText by rememberSaveable { mutableStateOf(formatWidgetArgb(bottom)) }
    val custom = backgroundMode == WidgetBackgroundMode.CUSTOM
    val valid = !custom || (parseWidgetArgb(topText) != null && parseWidgetArgb(bottomText) != null)
    // 编辑半个色值时，预览沿用各自最后一次有效的颜色，确认按钮等待两个值都完整。
    val draft = WidgetAppearance(
        firstLine = firstLine.ifBlank { "" },
        secondLine = secondLine.ifBlank { "" },
        gradient = if (custom || hasCustomGradient) WidgetGradient(top, bottom) else null,
        backgroundMode = backgroundMode,
    )
    BackHandler { if (!saving) onBack() }
    BoxWithConstraints(Modifier.fillMaxSize().imePadding()) {
        val pinPreview = maxHeight >= 520.dp
        Column(Modifier.fillMaxSize()) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onBack, enabled = !saving) { Text("返回") }
                Text("组件外观", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Button(onClick = { onConfirm(draft) }, enabled = valid && !saving) {
                    Text(if (saving) "保存中…" else "确认保存")
                }
            }
            if (pinPreview) AppearancePreview(draft, preview)
            error?.let {
                Text(
                    it,
                    Modifier.padding(horizontal = 16.dp).semantics { liveRegion = LiveRegionMode.Polite },
                    color = MaterialTheme.colorScheme.error,
                )
            }
            Column(
                Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            ) {
                if (!pinPreview) AppearancePreview(draft, preview)
                Column(
                    Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 24.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text("两行文字", style = MaterialTheme.typography.titleMedium)
                    Text(
                        "留空的行沿用组件原有的农历和空态文字。",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        firstLine, { firstLine = it.replace('\n', ' ').replace('\r', ' ') },
                        Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                        label = { Text("第一行文字") }, placeholder = { Text("农历年") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                    )
                    OutlinedTextField(
                        secondLine, { secondLine = it.replace('\n', ' ').replace('\r', ' ') },
                        Modifier.fillMaxWidth(), enabled = !saving, singleLine = true,
                        label = { Text("第二行文字") }, placeholder = { Text("农历月日") },
                        keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    )
                    HorizontalDivider()
                    Text("背景配色", style = MaterialTheme.typography.titleMedium)
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                        WidgetBackgroundMode.entries.forEachIndexed { index, mode ->
                            SegmentedButton(
                                selected = mode == backgroundMode,
                                onClick = { backgroundMode = mode },
                                enabled = !saving,
                                shape = SegmentedButtonDefaults.itemShape(index, WidgetBackgroundMode.entries.size),
                            ) {
                                Text(when (mode) {
                                    WidgetBackgroundMode.DEFAULT -> "默认"
                                    WidgetBackgroundMode.CUSTOM -> "自定义渐变"
                                })
                            }
                        }
                    }
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            val colors = currentSystemWidgetGradient(context)
                            top = colors.top
                            bottom = colors.bottom
                            topText = formatWidgetArgb(top)
                            bottomText = formatWidgetArgb(bottom)
                            hasCustomGradient = true
                            backgroundMode = WidgetBackgroundMode.CUSTOM
                        },
                    ) { Text("使用当前系统配色") }
                    if (custom) {
                        GradientColorField("顶部颜色", topText, top, !saving) { text ->
                            topText = text
                            parseWidgetArgb(text)?.let {
                                top = it
                                hasCustomGradient = true
                            }
                        }
                        HorizontalDivider()
                        GradientColorField("底部颜色", bottomText, bottom, !saving) { text ->
                            bottomText = text
                            parseWidgetArgb(text)?.let {
                                bottom = it
                                hasCustomGradient = true
                            }
                        }
                    }
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            firstLine = ""
                            secondLine = ""
                            backgroundMode = WidgetBackgroundMode.DEFAULT
                            hasCustomGradient = false
                            top = defaultTop
                            bottom = defaultBottom
                            topText = formatWidgetArgb(top)
                            bottomText = formatWidgetArgb(bottom)
                        },
                    ) { Text("恢复默认") }
                }
            }
        }
    }
}

@Composable
private fun AppearancePreview(appearance: WidgetAppearance, preview: @Composable (WidgetAppearance) -> Unit) {
    Column(
        Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text("桌面预览", style = MaterialTheme.typography.titleMedium)
        preview(appearance)
    }
}

private val colorSwatches = listOf(
    "雾蓝" to 0x93B5CF,
    "青绿" to 0x4D8A77,
    "杏黄" to 0xE9A85A,
    "墨灰" to 0x2B333E,
)

@Composable
private fun GradientColorField(
    label: String,
    text: String,
    color: Int,
    enabled: Boolean,
    onTextChange: (String) -> Unit,
) {
    val invalid = parseWidgetArgb(text) == null
    val opacity = color ushr 24
    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = text, onValueChange = onTextChange, modifier = Modifier.fillMaxWidth(),
            enabled = enabled, singleLine = true, isError = invalid, label = { Text(label) },
            supportingText = {
                Text(if (invalid) "请输入 6 位 RGB 或 8 位 ARGB 十六进制颜色" else "#AARRGGBB · 前两位为不透明度")
            },
            keyboardOptions = KeyboardOptions(
                capitalization = KeyboardCapitalization.Characters, keyboardType = KeyboardType.Ascii,
                imeAction = ImeAction.Done,
            ),
        )
        Row {
            for ((name, rgb) in colorSwatches) {
                Box(
                    Modifier.size(48.dp).clip(CircleShape)
                        .clickable(enabled = enabled, role = Role.Button) {
                            onTextChange(formatWidgetArgb((opacity shl 24) or rgb))
                        }.semantics { contentDescription = "$label · $name" },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(Modifier.size(26.dp).background(Color(0xFF000000.toInt() or rgb), CircleShape)
                        .border(1.dp, MaterialTheme.colorScheme.outline, CircleShape))
                }
            }
        }
        Text("不透明度 ${(opacity * 100.0 / 255).roundToInt()}%", style = MaterialTheme.typography.labelLarge)
        Slider(
            value = opacity.toFloat(),
            onValueChange = { onTextChange(formatWidgetArgb((it.roundToInt() shl 24) or (color and 0xFFFFFF))) },
            valueRange = 0f..255f, enabled = enabled,
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = "$label · 不透明度" },
        )
    }
}
