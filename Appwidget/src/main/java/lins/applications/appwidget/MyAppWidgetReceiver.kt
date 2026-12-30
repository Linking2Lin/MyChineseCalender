package lins.applications.appwidget

import android.appwidget.AppWidgetManager
import android.content.Context
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import lins.applications.appwidget.helper.WidgetScheduler

/** 保留旧版组件的 ComponentName，两个独立入口可以同时添加。 */
class MyAppWidgetReceiver : CalendarWidgetReceiver(MyAppWidget())

class OneUi9AppWidgetReceiver : CalendarWidgetReceiver(OneUi9AppWidget())

/** 两个入口共享后台任务，实际 RemoteViews 生成仍交给各自的 Glance 组件。 */
abstract class CalendarWidgetReceiver(
    final override val glanceAppWidget: GlanceAppWidget,
) : GlanceAppWidgetReceiver() {

    /**
     * 首个实例启用时建立后台任务；onUpdate 仍会再次确认，覆盖恢复等时序。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Unit；保留父类处理并为首个组件安排后台任务。
     */
    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        WidgetScheduler.ensureScheduled(context)
    }

    /**
     * 首次添加或宿主请求更新时，排队同步并保留父类的 Glance 更新处理。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @param appWidgetManager 系统提供的小组件管理器，继续传给 Glance 父类处理。
     * @param appWidgetIds 本次需要处理的实例标识集合。
     * @return Unit；安排同步并将更新事件继续交给 Glance 父类。
     */
    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        WidgetScheduler.ensureScheduled(context)
        WidgetScheduler.requestSync(context)
        super.onUpdate(context, appWidgetManager, appWidgetIds)
    }

    /**
     * onDisabled 只表示当前入口的最后一个实例被移除，另一个入口仍可能有实例。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Unit；保留父类处理，仅在两个入口都没有实例时取消调度。
     */
    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetScheduler.ensureScheduled(context)
    }
}
