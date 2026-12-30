package lins.applications.appwidget

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color as ComposeColor
import androidx.compose.ui.unit.DpSize
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.ImageProvider
import androidx.glance.background
import androidx.glance.layout.ContentScale
import androidx.glance.unit.ColorProvider
import kotlin.math.roundToInt
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.appearance.WidgetBackgroundMode
import lins.applications.appwidget.appearance.WidgetGradient

private val WidgetAppearance.customGradient: WidgetGradient?
    get() = gradient.takeIf { backgroundMode == WidgetBackgroundMode.CUSTOM }

/** 自定义背景只读取已保存的 ARGB；默认背景由宿主按日夜资源绘制。 */
@Composable
internal fun GlanceModifier.capsuleBackground(
    appearance: WidgetAppearance,
    size: DpSize,
    layout: WidgetLayout = WidgetLayout.ONE_UI_8_5,
): GlanceModifier {
    val gradient = appearance.customGradient ?: return background(ImageProvider(R.drawable.widget_gradient_background))
    val bitmap = if (layout == WidgetLayout.ONE_UI_9) {
        // 色带只提供纵向颜色。Glance 的 cornerRadius 在宿主实际尺寸下裁剪背景和点击水波纹。
        remember(gradient) { drawGradientStrip(gradient) }
    } else {
        remember(gradient, size) { drawGradient(gradient, size) }
    }
    return background(ImageProvider(bitmap), contentScale = ContentScale.FillBounds)
}

private fun drawGradientStrip(gradient: WidgetGradient): Bitmap {
    val strip = createBitmap(1, 256, Bitmap.Config.ARGB_8888)
    val paint = Paint().apply {
        shader = LinearGradient(0f, 0f, 0f, strip.height.toFloat(), gradient.top, gradient.bottom, Shader.TileMode.CLAMP)
    }
    Canvas(strip).drawPaint(paint)
    return strip
}

@Composable
internal fun WidgetAppearance.capsuleTextColor(): ColorProvider {
    val gradient = customGradient ?: return GlanceTheme.colors.onSurface
    // 半透明背景的最终颜色取决于桌面壁纸，沿用组件主题提供的文字颜色。
    if (Color.alpha(gradient.top) < 255 || Color.alpha(gradient.bottom) < 255) return GlanceTheme.colors.onSurface
    return remember(gradient) {
        fun contrastAtBothEnds(text: Int) = minOf(
            ColorUtils.calculateContrast(text, gradient.top),
            ColorUtils.calculateContrast(text, gradient.bottom),
        )
        val text = if (contrastAtBothEnds(Color.BLACK) >= contrastAtBothEnds(Color.WHITE)) Color.BLACK else Color.WHITE
        ColorProvider(ComposeColor(text))
    }
}

/** 保留 ARGB 和透明圆角，限制为最多 256 × 96 像素，避免按桌面密度放大 RemoteViews 载荷。 */
private fun drawGradient(gradient: WidgetGradient, size: DpSize): Bitmap {
    val widthDp = size.width.value.coerceAtLeast(1f)
    val heightDp = size.height.value.coerceAtLeast(1f)
    val scale = minOf(2f, 256f / widthDp, 96f / heightDp)
    val width = (widthDp * scale).roundToInt().coerceAtLeast(1)
    val height = (heightDp * scale).roundToInt().coerceAtLeast(1)
    val radius = minOf(100f * scale, width / 2f, height / 2f)
    val bitmap = createBitmap(width, height, Bitmap.Config.ARGB_8888)
    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        shader = LinearGradient(
            0f, 0f, 0f, height.toFloat(), gradient.top, gradient.bottom, Shader.TileMode.CLAMP,
        )
    }
    Canvas(bitmap).drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), radius, radius, paint)
    return bitmap
}
