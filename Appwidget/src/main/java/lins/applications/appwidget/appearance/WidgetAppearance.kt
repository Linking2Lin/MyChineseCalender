package lins.applications.appwidget.appearance

import android.content.Context
import java.util.Locale
import lins.applications.appwidget.R
import lins.libs.module_base.model.LunarDateResponse

/** 两端都使用 Android ARGB 整数，包含各自的透明度。 */
data class WidgetGradient(val top: Int, val bottom: Int)

/** 读取调用时的系统主色与辅助色，返回可保存的 ARGB 值。 */
fun currentSystemWidgetGradient(context: Context): WidgetGradient = WidgetGradient(
    top = context.getColor(R.color.widget_system_primary),
    bottom = context.getColor(R.color.widget_system_secondary),
)

enum class WidgetBackgroundMode { DEFAULT, CUSTOM }

/** 空白文案沿用原有内容。gradient 保留最近的手动色值，切换模式时可以恢复。 */
data class WidgetAppearance(
    val firstLine: String = "",
    val secondLine: String = "",
    val gradient: WidgetGradient? = null,
    val backgroundMode: WidgetBackgroundMode =
        if (gradient == null) WidgetBackgroundMode.DEFAULT else WidgetBackgroundMode.CUSTOM,
)

fun WidgetAppearance.displayLines(date: LunarDateResponse?): Pair<String, String> =
    firstLine.ifBlank { date?.lunarYear ?: "常能遣其欲而心自静，" } to
        secondLine.ifBlank { date?.lunarDate ?: "澄其心而神自清。" }

fun WidgetAppearance.compactText(date: LunarDateResponse): String =
    firstLine.ifBlank { secondLine.ifBlank { date.lunarDate } }

private val widgetColorHex = Regex("[0-9A-Fa-f]{6}(?:[0-9A-Fa-f]{2})?")

/** 接受 RGB 或 ARGB 的十六进制完整字节，可省略 #；六位颜色默认为不透明。 */
fun parseWidgetArgb(input: String): Int? {
    val hex = input.trim().removePrefix("#")
    if (!widgetColorHex.matches(hex)) return null
    val argb = if (hex.length == 6) "FF$hex" else hex
    return argb.toUInt(16).toInt()
}

fun formatWidgetArgb(color: Int): String = String.format(Locale.ROOT, "#%08X", color)
