package lins.applications.appwidget.helper

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.Operation
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import lins.applications.appwidget.MyAppWidgetReceiver
import lins.applications.appwidget.receiver.DateChangeReceiver
import lins.applications.appwidget.worker.SyncDateWorker
import lins.libs.module_base.time.CalendarDates

/**
 * 统一管理有小组件时才需要的后台任务，入口包括 Application、系统广播及组件生命周期。
 *
 * 30 分钟周期任务负责兜底，午夜闹钟负责尽早切日，即时任务处理用户返回应用/系统事件。
 * 三者都受系统后台限制，setAndAllowWhileIdle 是非精确闹钟，不承诺零点准时显示。
 * 所有方法只调度或取消任务，不执行网络、数据库查询，适合广播的短执行窗口。
 */
object WidgetScheduler {
    /** 午夜闹钟的显式广播 action；必须与 DateChangeReceiver 的白名单一致。 */
    const val ACTION_ROLLOVER = "lins.applications.appwidget.ROLLOVER"
    // 周期任务沿用旧名称；即时任务按本地日期合并，统一标签用于最后一个实例删除时清理。
    private const val PERIODIC = "sync_lunar_date"
    private const val LEGACY_IMMEDIATE = "refresh_lunar_date"
    private const val IMMEDIATE_TAG = "lunar_widget_immediate"
    internal const val TARGET_DATE = "widget_target_date"
    internal const val USER_CLICK = "widget_user_click"

    /** 同一天的后台事件去重；点击独立于自动任务的退避，连续点击合并。 */
    internal fun immediateName(date: LocalDate, fromClick: Boolean): String =
        if (fromClick) "${LEGACY_IMMEDIATE}:click:$date" else "${LEGACY_IMMEDIATE}:$date"

    /**
     * 用实际桌面实例判断需求，避免仅因用户打开主页就长期运行农历同步。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Boolean；true 表示系统登记了至少一个本组件实例。
     */
    fun hasWidgets(context: Context): Boolean = AppWidgetManager.getInstance(context)
        .getAppWidgetIds(ComponentName(context, MyAppWidgetReceiver::class.java)).isNotEmpty()

    /**
     * 可重复调用；UPDATE 更新既有周期任务配置，删除最后一个实例后转为取消。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Unit；更新周期任务和午夜闹钟，无实例时取消历史任务。
     */
    fun ensureScheduled(context: Context) {
        if (!hasWidgets(context)) {
            cancel(context)
            return
        }
        // 不设置网络约束：离线跨天也要请求展示新日期的缓存/空态，而不是一直显示昨天。
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(LEGACY_IMMEDIATE)
            enqueueUniquePeriodicWork(
                PERIODIC, ExistingPeriodicWorkPolicy.UPDATE,
                PeriodicWorkRequestBuilder<SyncDateWorker>(30, TimeUnit.MINUTES).build(),
            )
        }
        scheduleMidnight(context)
    }

    /** 系统广播、前台恢复、Glance 订阅等入口共用当天的自动任务。 */
    fun requestSync(context: Context) {
        requestSync(context, fromClick = false)
    }

    /**
     * KEEP 合并同一天、同一来源的即时任务；昨天的退避不阻塞今天，后台退避不阻塞手动重试。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @param fromClick 是否为用户点击；点击任务失败即结束，允许用户再次立即尝试。
     * @return 排队操作，供点击回调确认已入队；没有桌面实例时返回 null。
     */
    internal fun requestSync(context: Context, fromClick: Boolean): Operation? {
        if (!hasWidgets(context)) return null
        val date = CalendarDates.today()
        val request = OneTimeWorkRequestBuilder<SyncDateWorker>()
            .addTag(IMMEDIATE_TAG)
            .setInputData(workDataOf(TARGET_DATE to date.toString(), USER_CLICK to fromClick))
            .build()
        return WorkManager.getInstance(context).enqueueUniqueWork(
            immediateName(date, fromClick), ExistingWorkPolicy.KEEP, request,
        )
    }

    /**
     * 重算下一次本地午夜；闹钟触发后及系统时间/时区改变后都要再次安排。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Unit；设置下一次本地午夜的非精确闹钟，不代表系统会准点执行。
     */
    fun scheduleMidnight(context: Context) {
        if (hasWidgets(context)) {
            // 使用非精确闹钟，不需要“闹钟和提醒”特殊权限；Doze 下仍可能推迟执行。
            context.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(
                AlarmManager.RTC_WAKEUP, CalendarDates.nextMidnightMillis(), rolloverIntent(context),
            )
        }
    }

    /**
     * 停止两种唯一任务与午夜闹钟。这里只处理本小组件的任务，不取消应用其他 Work。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return Unit；取消本小组件的两类唯一任务及午夜闹钟，不影响其他后台任务。
     */
    fun cancel(context: Context) {
        WorkManager.getInstance(context).apply {
            cancelUniqueWork(PERIODIC)
            cancelUniqueWork(LEGACY_IMMEDIATE)
            cancelAllWorkByTag(IMMEDIATE_TAG)
        }
        context.getSystemService(AlarmManager::class.java).cancel(rolloverIntent(context))
    }

    // 固定组件、action 和 requestCode，确保重设/取消指向同一个 PendingIntent。
    /**
     * 标识固定的不可变 PendingIntent，供设置和取消同一个午夜闹钟使用。
     * @param context 调用入口的 Context；长生命周期依赖使用 applicationContext，避免持有页面。
     * @return 标识固定的不可变 PendingIntent，供设置和取消同一个午夜闹钟使用。
     */
    private fun rolloverIntent(context: Context) = PendingIntent.getBroadcast(
        context, 0, Intent(context, DateChangeReceiver::class.java).setAction(ACTION_ROLLOVER),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
