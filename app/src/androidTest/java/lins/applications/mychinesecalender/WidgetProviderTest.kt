package lins.applications.mychinesecalender

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProviderInfo
import android.content.ComponentName
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lins.applications.appwidget.MyAppWidget
import lins.applications.appwidget.MyAppWidgetReceiver
import lins.applications.appwidget.OneUi9AppWidget
import lins.applications.appwidget.OneUi9AppWidgetReceiver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetProviderTest {
    /** 直接检查安装包向桌面提供的入口，无需申请绑定权限或添加组件实例。 */
    @Test fun bothLayoutsAreAvailableAsSeparateHomeScreenWidgets() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val providers = AppWidgetManager.getInstance(context).installedProviders.associateBy { it.provider }

        fun verify(receiver: GlanceAppWidgetReceiver, label: String): Int {
            val info = providers.getValue(ComponentName(context, receiver.javaClass))
            assertEquals(label, info.loadLabel(context.packageManager))
            assertEquals(label, 0, info.widgetFeatures and AppWidgetProviderInfo.WIDGET_FEATURE_HIDE_FROM_PICKER)
            assertEquals(label, 3, info.targetCellWidth)
            assertEquals(label, 1, info.targetCellHeight)
            assertEquals(label, AppWidgetProviderInfo.RESIZE_BOTH, info.resizeMode)
            assertNotEquals(label, 0, info.previewLayout)
            return info.previewLayout
        }

        val original = MyAppWidgetReceiver()
        val oneUi9 = OneUi9AppWidgetReceiver()
        assertEquals(MyAppWidget::class.java, original.glanceAppWidget.javaClass)
        assertEquals(OneUi9AppWidget::class.java, oneUi9.glanceAppWidget.javaClass)
        assertNotEquals(verify(original, "农历 · One UI 8.5"), verify(oneUi9, "农历 · One UI 9"))
    }
}
