package lins.applications.appwidget.helper

import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import kotlinx.coroutines.CancellationException
import lins.applications.appwidget.CalendarAppWidget
import lins.applications.appwidget.CalendarWidgetReceiver
import lins.applications.appwidget.MyAppWidget
import lins.applications.appwidget.MyAppWidgetReceiver
import lins.applications.appwidget.OneUi9AppWidget
import lins.applications.appwidget.OneUi9AppWidgetReceiver

/** 调度与刷新共用系统登记的实例。按入口分别查询，避免把另一版布局发给已有实例。 */
internal class WidgetInstances(private val idsFor: (Class<out CalendarWidgetReceiver>) -> IntArray) {
    constructor(context: Context) : this({ receiver ->
        AppWidgetManager.getInstance(context).getAppWidgetIds(ComponentName(context, receiver))
    })

    private companion object {
        val providers = mapOf<Class<out CalendarWidgetReceiver>, () -> CalendarAppWidget>(
            MyAppWidgetReceiver::class.java to ::MyAppWidget,
            OneUi9AppWidgetReceiver::class.java to ::OneUi9AppWidget,
        )
    }

    fun hasWidgets(): Boolean = providers.keys.any { idsFor(it).isNotEmpty() }

    /** 单个入口枚举失败时继续处理另一入口，取消则立即退出。 */
    suspend fun updateAll(
        onEnumerationError: (Class<out CalendarWidgetReceiver>, Exception) -> Unit,
        update: suspend (CalendarAppWidget, Int) -> Unit,
    ): WidgetUpdateResult {
        var total = 0
        var failures = 0
        for ((receiver, createWidget) in providers) {
            val ids = try {
                idsFor(receiver)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                onEnumerationError(receiver, e)
                failures++
                continue
            }
            val result = updateWidgetsIndependently(ids.asList()) { id -> update(createWidget(), id) }
            total += result.total
            failures += result.failures
        }
        return WidgetUpdateResult(total, failures)
    }
}
