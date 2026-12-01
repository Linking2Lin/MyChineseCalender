package lins.applications.appwidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.view.View
import android.widget.FrameLayout
import android.widget.RemoteViews
import android.widget.TextView
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.core.graphics.ColorUtils
import androidx.core.graphics.createBitmap
import androidx.core.view.descendants
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.appearance.WidgetGradient
import lins.libs.module_base.model.LunarDateResponse
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
@OptIn(ExperimentalGlanceRemoteViewsApi::class)
class WidgetRenderingTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    private val date = LunarDateResponse("丙午年", "初九")
    private val custom = WidgetAppearance("山色", "清风", WidgetGradient(0x40FF0000, 0xC00000FF.toInt()))

    private data class Frame(
        val pixels: Bitmap,
        val lines: List<String>,
        val maxLines: List<Int>,
        val textColors: List<Int>,
        val hasClick: Boolean,
    )
    private fun px(dp: Int) = (context.resources.displayMetrics.density * dp).roundToInt()

    /** 组合后由 Android 展开 RemoteViews，按宿主给定的尺寸测量并绘制到透明画布。 */
    private suspend fun render(width: Int, height: Int, data: LunarDateResponse?, appearance: WidgetAppearance): Frame =
        withContext(Dispatchers.Main) {
            val views = GlanceRemoteViews().compose(context, DpSize(width.dp, height.dp)) {
                WidgetContent(data, null, appearance, interactive = false)
            }.remoteViews
            capture(views, context, width, height)
        }

    private fun capture(views: RemoteViews, hostContext: Context, width: Int, height: Int): Frame {
        val host = FrameLayout(hostContext)
        host.addView(views.apply(hostContext, host))
        host.measure(
            View.MeasureSpec.makeMeasureSpec(px(width), View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(px(height), View.MeasureSpec.EXACTLY),
        )
        host.layout(0, 0, host.measuredWidth, host.measuredHeight)
        val bitmap = createBitmap(host.width, host.height)
        host.draw(Canvas(bitmap))
        val labels = host.descendants.filterIsInstance<TextView>().toList()
        return Frame(
            bitmap,
            labels.map { it.text.toString() },
            labels.map { it.maxLines },
            labels.map { it.currentTextColor },
            host.descendants.any { it.hasOnClickListeners() },
        )
    }

    private fun assertGradient(frame: Frame, insetX: Int, insetY: Int) {
        val bitmap = frame.pixels
        val x = bitmap.width / 2
        val y = px(insetY + 2)
        val top = bitmap.getPixel(x, y)
        val bottom = bitmap.getPixel(x, bitmap.height - 1 - y)
        assertTrue("top ARGB = ${Integer.toHexString(top)}", Color.alpha(top) in 54..85 && Color.red(top) > Color.blue(top))
        assertTrue("bottom ARGB = ${Integer.toHexString(bottom)}", Color.alpha(bottom) in 168..200 && Color.blue(bottom) > Color.red(bottom))
        assertEquals(0, Color.alpha(bitmap.getPixel(px(insetX + 1), px(insetY + 1))))
        assertFalse("A settings preview must not dispatch a widget click", frame.hasClick)
    }

    @Test fun compactAndEmptyPreviewsRenderTheSavedTextAndTranslucentCapsules() = runBlocking {
        val compact = render(80, 68, date, custom)
        assertEquals(listOf("山色"), compact.lines)
        assertEquals(listOf(1), compact.maxLines)
        assertGradient(compact, 0, 0)

        val empty = render(300, 100, null, custom)
        assertEquals(listOf("山色", "清风"), empty.lines)
        assertGradient(empty, 12, 8)
        assertEquals(0, Color.alpha(empty.pixels.getPixel(0, px(50))))
    }

    @Test fun defaultAppearanceKeepsTheCalendarAndEmptyText() = runBlocking {
        assertEquals(listOf("初九"), render(80, 68, date, WidgetAppearance()).lines)
        assertEquals(listOf("丙午年", "初九"), render(300, 100, date, WidgetAppearance()).lines)
        assertEquals(listOf("常能遣其欲而心自静，", "澄其心而神自清。"), render(300, 100, null, WidgetAppearance()).lines)
    }

    /** 分别保存浅色和深色系统色值，在两种宿主配置中验证已保存的端点与文字对比度。 */
    @Test fun sampledSystemGradientAndReadableTextStayFixedInBothHostThemes() = runBlocking {
        withContext(Dispatchers.Main) {
            val contexts = listOf(Configuration.UI_MODE_NIGHT_NO, Configuration.UI_MODE_NIGHT_YES).map { mode ->
                val config = Configuration(context.resources.configuration).apply {
                    uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or mode
                }
                context.createConfigurationContext(config)
            }
            for (source in contexts) {
                val gradient = WidgetGradient(
                    source.getColor(R.color.widget_system_primary),
                    source.getColor(R.color.widget_system_secondary),
                )
                val appearance = custom.copy(gradient = gradient)
                val views = GlanceRemoteViews().compose(source, DpSize(300.dp, 100.dp)) {
                    WidgetContent(date, null, appearance, interactive = false)
                }.remoteViews
                val frames = contexts.map { host -> capture(views, host, 300, 100) }
                assertEquals(frames.first().textColors, frames.last().textColors)
                for (frame in frames) {
                    val x = frame.pixels.width / 2
                    val edge = px(8) + 1
                    assertNear(gradient.top, frame.pixels.getPixel(x, edge))
                    assertNear(gradient.bottom, frame.pixels.getPixel(x, frame.pixels.height - 1 - edge))
                    assertEquals(listOf("山色", "清风"), frame.lines)
                    for (text in frame.textColors) {
                        assertTrue(ColorUtils.calculateContrast(text, gradient.top) >= 4.5)
                        assertTrue(ColorUtils.calculateContrast(text, gradient.bottom) >= 4.5)
                    }
                }
            }
        }
    }

    private fun assertNear(expected: Int, actual: Int) {
        val channels: List<(Int) -> Int> = listOf(Color::alpha, Color::red, Color::green, Color::blue)
        assertTrue("expected ${Integer.toHexString(expected)}, actual ${Integer.toHexString(actual)}",
            channels.all { component -> kotlin.math.abs(component(expected) - component(actual)) <= 3 })
    }
}
