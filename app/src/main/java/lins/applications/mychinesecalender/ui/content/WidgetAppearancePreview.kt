package lins.applications.mychinesecalender.ui.content

import android.appwidget.AppWidgetHostView
import android.widget.RemoteViews
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.glance.appwidget.ExperimentalGlanceRemoteViewsApi
import androidx.glance.appwidget.GlanceRemoteViews
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import lins.applications.appwidget.WidgetContent
import lins.applications.appwidget.WidgetImages
import lins.applications.appwidget.WidgetLayout
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.data.CalendarRepositories
import lins.applications.mychinesecalender.R
import lins.libs.module_base.Logger
import lins.libs.module_base.time.CalendarDates

/** 用桌面的 Glance 布局生成只读 RemoteViews。棋盘底纹用于观察两个色值的实际透明度。 */
@OptIn(ExperimentalGlanceRemoteViewsApi::class, ExperimentalCoroutinesApi::class)
@Composable
internal fun WidgetAppearancePreview(appearance: WidgetAppearance) {
    val context = LocalContext.current
    // 只切换当前页面的预览。桌面实例由各自的 receiver 决定布局，保存外观时不写入此选择。
    var layout by rememberSaveable { mutableStateOf(WidgetLayout.ONE_UI_8_5) }
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        WidgetLayout.entries.forEachIndexed { index, option ->
            SegmentedButton(
                selected = layout == option,
                onClick = { layout = option },
                shape = SegmentedButtonDefaults.itemShape(index, WidgetLayout.entries.size),
            ) {
                val label = when (option) {
                    WidgetLayout.ONE_UI_8_5 -> R.string.widget_label_one_ui_8_5
                    WidgetLayout.ONE_UI_9 -> R.string.widget_label_one_ui_9
                }
                Text(stringResource(label))
            }
        }
    }
    val dates = remember(context) {
        val repository = CalendarRepositories.get(context).lunar
        CalendarDates.changes().flatMapLatest(repository::observe)
    }
    val images = remember(context) {
        WidgetImages.revision.map { withContext(Dispatchers.IO) { WidgetImages.load(context) } }
    }
    val dateState by dates.collectAsStateWithLifecycle(null)
    val date = dateState?.takeIf { it.date == CalendarDates.today() }?.data
    val bitmap by images.collectAsStateWithLifecycle(null)
    val renderer = remember(context) { GlanceRemoteViews() }
    val background = MaterialTheme.colorScheme.surfaceContainer
    val tile = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.07f)
    val configuration = LocalConfiguration.current
    BoxWithConstraints(
        Modifier.fillMaxWidth().height(100.dp).clip(RoundedCornerShape(16.dp)).drawBehind {
            drawRect(background)
            val side = 12.dp.toPx()
            for (row in 0..(size.height / side).toInt()) {
                for (column in row % 2..(size.width / side).toInt() step 2) {
                    drawRect(tile, Offset(column * side, row * side), Size(side, side))
                }
            }
        },
        contentAlignment = Alignment.Center,
    ) {
        val size = DpSize(maxWidth, maxHeight)
        var views by remember { mutableStateOf<RemoteViews?>(null) }
        var unavailable by remember { mutableStateOf(false) }
        LaunchedEffect(size, appearance, date, bitmap, configuration, layout) {
            // 合并快速键入或拖动色值产生的中间帧，保留上一个预览直到新帧就绪。
            delay(80)
            try {
                views = renderer.compose(context, size) {
                    WidgetContent(date, bitmap, appearance, interactive = false, layout = layout)
                }.remoteViews
                unavailable = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("WidgetAppearance", "Unable to render widget preview", e)
                unavailable = true
            }
        }
        if (unavailable) {
            Text("预览暂时不可用")
        } else {
            AndroidView(
                modifier = Modifier.fillMaxSize(),
                factory = { AppWidgetHostView(it).apply { setPadding(0, 0, 0, 0) } },
                update = { host ->
                    val rendered = views
                    if (rendered != null && host.tag !== rendered) {
                        host.updateAppWidget(rendered)
                        host.tag = rendered
                    }
                },
            )
        }
    }
}
