package lins.applications.appwidget.action

import android.content.Context
import android.widget.Toast
import androidx.glance.GlanceId
import androidx.glance.action.ActionParameters
import androidx.glance.appwidget.action.ActionCallback
import androidx.work.await
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import lins.applications.appwidget.helper.WidgetScheduler
import lins.libs.module_base.Logger

/** 由 Glance 通过无参构造器创建。广播只等待 WorkManager 确认入队，联网和落盘由 Worker 承担。 */
class RefreshAction : ActionCallback {
    override suspend fun onAction(
        context: Context,
        glanceId: GlanceId,
        parameters: ActionParameters,
    ) {
        val message = try {
            val operation = WidgetScheduler.requestSync(context, fromClick = true) ?: return
            operation.await()
            "已安排刷新"
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.e("RefreshAction", "Unable to enqueue refresh for $glanceId", e)
            "刷新任务未能安排，请重试"
        }
        withContext(Dispatchers.Main) {
            Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
        }
    }
}
