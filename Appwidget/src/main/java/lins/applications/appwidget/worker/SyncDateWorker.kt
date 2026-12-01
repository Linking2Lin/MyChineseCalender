package lins.applications.appwidget.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.ListenableWorker
import androidx.work.WorkerParameters
import java.time.LocalDate
import lins.applications.appwidget.helper.WidgetDataSyncHelper
import lins.applications.appwidget.helper.WidgetScheduler
import lins.libs.module_base.time.CalendarDates

/**
 * WorkManager 持久任务入口，承接周期兜底和即时刷新。构造器由框架反射调用，
 * 类名还会被 WorkManager 保存，发布压缩规则中须保留它以兼容已有排队任务。
 * @param context 框架提供的应用 Context，不持有 Activity。
 * @param parameters 框架提供的任务参数，包括任务身份、运行次数等元数据。
 */
class SyncDateWorker(context: Context, parameters: WorkerParameters) : CoroutineWorker(context, parameters) {
    /**
     * 检查桌面实例、重排午夜任务、同步今天，并在成功后尽力预取明天。
     * @return WorkManager Result；过期或无实例时结束，后台失败退避，点击失败允许再次点击重试。
     */
    override suspend fun doWork(): Result {
        // 排队后用户可能已经删除所有实例，执行前再次检查，避免无意义的联网。
        if (!WidgetScheduler.hasWidgets(applicationContext)) return Result.success()
        val fromClick = inputData.getBoolean(WidgetScheduler.USER_CLICK, false)
        return executeWidgetSync(
            requestedDate = inputData.getString(WidgetScheduler.TARGET_DATE),
            today = CalendarDates.today(),
            fromClick = fromClick,
        ) {
            WidgetScheduler.scheduleMidnight(applicationContext)
            val result = WidgetDataSyncHelper.syncAndUpdate(applicationContext)
            // 周期及自动刷新负责预取。手动任务在今天处理完成时即可结束，接收后续点击。
            if (result.succeeded && !fromClick) {
                WidgetDataSyncHelper.prefetchTomorrow(applicationContext)
            }
            result.succeeded
        }
    }
}

/** 无日期参数的周期任务和旧版本已排队任务继续同步今天。过期的定日任务不触发网络。 */
internal suspend fun executeWidgetSync(
    requestedDate: String?,
    today: LocalDate,
    fromClick: Boolean,
    sync: suspend () -> Boolean,
): ListenableWorker.Result = when {
    requestedDate != null && requestedDate != today.toString() -> ListenableWorker.Result.success()
    sync() -> ListenableWorker.Result.success()
    fromClick -> ListenableWorker.Result.failure()
    else -> ListenableWorker.Result.retry()
}
