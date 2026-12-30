package lins.applications.appwidget

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Outline
import android.graphics.Rect
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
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
        val textSizes: List<Float>,
        val baselines: List<Int>,
        val textFits: Boolean,
        val hasCapsuleClip: Boolean,
        val avatarWidth: Int?,
        val hasClick: Boolean,
    )
    private fun px(dp: Int) = (context.resources.displayMetrics.density * dp).roundToInt()

    /** 组合后由 Android 展开 RemoteViews，按宿主给定的尺寸测量并绘制到透明画布。 */
    private suspend fun render(
        width: Int,
        height: Int,
        data: LunarDateResponse?,
        appearance: WidgetAppearance,
        layout: WidgetLayout = WidgetLayout.ONE_UI_8_5,
        hostContext: Context = context,
    ): Frame =
        withContext(Dispatchers.Main) {
            val views = GlanceRemoteViews().compose(hostContext, DpSize(width.dp, height.dp)) {
                WidgetContent(data, null, appearance, interactive = false, layout = layout)
            }.remoteViews
            capture(views, hostContext, width, height)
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
        // 软件 Canvas 不执行 RenderNode 的轮廓裁剪，单独检查宿主收到的裁剪范围与半径。
        val hasCapsuleClip = host.descendants.any { view ->
            if (!view.clipToOutline || view.width < host.width / 2) return@any false
            val outline = Outline()
            view.outlineProvider.getOutline(view, outline)
            val bounds = Rect()
            outline.getRect(bounds) && bounds == Rect(0, 0, view.width, view.height) &&
                outline.radius >= minOf(view.width, view.height) / 2f
        }
        return Frame(
            bitmap,
            labels.map { it.text.toString() },
            labels.map { it.maxLines },
            labels.map { it.currentTextColor },
            labels.map { it.textSize },
            labels.map {
                val bounds = Rect(0, 0, it.width, it.height)
                host.offsetDescendantRectToMyCoords(it, bounds)
                bounds.top + it.baseline
            },
            labels.all { it.layout.height <= it.height },
            hasCapsuleClip,
            host.descendants.filterIsInstance<ImageView>().firstOrNull { it.contentDescription == "默认头像" }?.width,
            host.descendants.any { it.hasOnClickListeners() },
        )
    }

    private fun assertGradient(frame: Frame, insetX: Int, insetY: Int, hostClips: Boolean = false) {
        val bitmap = frame.pixels
        val x = bitmap.width / 2
        val y = px(insetY + 2)
        val top = bitmap.getPixel(x, y)
        val bottom = bitmap.getPixel(x, bitmap.height - 1 - y)
        assertTrue("top ARGB = ${Integer.toHexString(top)}", Color.alpha(top) in 54..85 && Color.red(top) > Color.blue(top))
        assertTrue("bottom ARGB = ${Integer.toHexString(bottom)}", Color.alpha(bottom) in 168..200 && Color.blue(bottom) > Color.red(bottom))
        val corner = bitmap.getPixel(px(insetX + 1), px(insetY + 1))
        if (hostClips) {
            // 9 版的色带应铺满矩形，避免和最终的圆角轮廓叠加出一圈低分辨率半透明边。
            assertTrue(frame.hasCapsuleClip)
            val centerAlpha = Color.alpha(bitmap.getPixel(x, px(insetY + 1)))
            assertEquals(centerAlpha.toFloat(), Color.alpha(corner).toFloat(), 1f)
        } else {
            assertEquals(0, Color.alpha(corner))
        }
        assertFalse("A settings preview must not dispatch a widget click", frame.hasClick)
    }

    /** 在胶囊的水平和垂直中线上检查四条边，避开透明圆角和文字。 */
    private fun assertInsets(frame: Frame, horizontal: Float, vertical: Float) {
        val pixels = frame.pixels
        val cx = pixels.width / 2
        val cy = pixels.height / 2
        val density = context.resources.displayMetrics.density
        for (offset in listOf(-1, 1)) {
            val x = ((horizontal + offset) * density).roundToInt()
            val y = ((vertical + offset) * density).roundToInt()
            for (color in listOf(
                pixels.getPixel(x, cy), pixels.getPixel(pixels.width - 1 - x, cy),
                pixels.getPixel(cx, y), pixels.getPixel(cx, pixels.height - 1 - y),
            )) {
                assertEquals("insets=$horizontal,$vertical offset=$offset", offset > 0, Color.alpha(color) > 0)
            }
        }
    }

    @Test fun eachEntryKeepsItsOwnCapsuleWithOrWithoutCalendarData() = runBlocking {
        val original = MyAppWidget().layout
        val larger = OneUi9AppWidget().layout
        for (data in listOf(date, null)) {
            val legacy = render(394, 102, data, custom, original)
            val updated = render(394, 102, data, custom, larger)
            assertInsets(legacy, 12f, 8f)
            assertInsets(updated, 9f, 5.25f)
            assertGradient(updated, 9, 5, hostClips = true)
            assertEquals(legacy.lines, updated.lines)
            val density = context.resources.displayMetrics.density
            assertEquals(63.0 * density, checkNotNull(legacy.avatarWidth).toDouble(), 1.0)
            assertEquals(68.5 * density, checkNotNull(updated.avatarWidth).toDouble(), 1.0)
            assertTrue(updated.textSizes.first() > legacy.textSizes.first())
        }
    }

    @Test fun oneUi9UsesClockLinePitchAndKeepsBothLinesVisibleAtLargerFontScales() = runBlocking {
        val density = context.resources.displayMetrics.density
        for (scale in listOf(0.8f, 1f, 1.4f)) {
            val scaled = context.createConfigurationContext(
                Configuration(context.resources.configuration).apply { fontScale = scale }
            )
            val frame = render(394, 102, date, custom, WidgetLayout.ONE_UI_9, scaled)
            assertEquals(listOf("山色", "清风"), frame.lines)
            assertTrue("Clipped text at fontScale=$scale", frame.textFits)
            assertEquals(frame.textSizes.first(), frame.textSizes.last())
            if (scale == 0.8f) {
                // 该桌面上胶囊高 91.5dp，目标字号 25.4sp，基线间距 30.5dp。
                assertEquals(25.4f * scale * density, frame.textSizes.first(), 0.5f)
                assertEquals(30.5f * density, (frame.baselines.last() - frame.baselines.first()).toFloat(), 1f)
            }
        }
    }

    @Test fun compactAndEmptyPreviewsRenderTheSavedTextAndTranslucentCapsules() = runBlocking {
        val compact = render(80, 68, date, custom)
        assertEquals(listOf("山色"), compact.lines)
        assertEquals(listOf(1), compact.maxLines)
        assertGradient(compact, 0, 0)
        val oneUi9 = render(80, 68, date, custom, WidgetLayout.ONE_UI_9)
        assertEquals(compact.lines, oneUi9.lines)
        assertEquals(compact.textSizes, oneUi9.textSizes)
        assertGradient(oneUi9, 0, 0, hostClips = true)
        val originalDefault = render(80, 68, date, WidgetAppearance())
        assertTrue(originalDefault.pixels.sameAs(render(80, 68, date, WidgetAppearance(), WidgetLayout.ONE_UI_9).pixels))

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
