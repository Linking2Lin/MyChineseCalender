package lins.applications.mychinesecalender

import android.app.Application
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.appearance.WidgetAppearanceStore
import lins.applications.appwidget.helper.WidgetDataSyncHelper
import lins.applications.mychinesecalender.ui.content.WidgetAppearanceEditor
import lins.applications.mychinesecalender.ui.content.WidgetAppearancePreview
import lins.applications.mychinesecalender.ui.theme.CalendarAppTheme
import lins.libs.module_base.Logger

class WidgetAppearanceActivity : ComponentActivity() {
    private val model: AppearanceEditorModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            CalendarAppTheme {
                val state by model.state.collectAsStateWithLifecycle()
                LaunchedEffect(state.completion) {
                    state.completion?.let {
                        Toast.makeText(this@WidgetAppearanceActivity, it, Toast.LENGTH_SHORT).show()
                        finish()
                    }
                }
                Scaffold { insets ->
                    Box(Modifier.fillMaxSize().padding(insets).consumeWindowInsets(insets), contentAlignment = Alignment.Center) {
                        val initial = state.initial
                        when {
                            initial != null -> WidgetAppearanceEditor(
                                initial = initial,
                                saving = state.saving,
                                error = state.error,
                                onConfirm = model::save,
                                onBack = ::finish,
                                preview = { WidgetAppearancePreview(it) },
                            )
                            state.error != null -> Column(
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(state.error.orEmpty())
                                Button(onClick = model::load) { Text("重新读取") }
                                TextButton(onClick = ::finish) { Text("返回") }
                            }
                            else -> CircularProgressIndicator()
                        }
                    }
                }
            }
        }
    }
}

internal data class AppearanceEditorState(
    val initial: WidgetAppearance? = null,
    val saving: Boolean = false,
    val error: String? = null,
    val completion: String? = null,
)

/** 编辑页持有草稿。这里仅读取一次已保存的设置，并在用户确认后完成写盘和桌面更新。 */
internal class AppearanceEditorModel(application: Application) : AndroidViewModel(application) {
    private val editor = MutableStateFlow(AppearanceEditorState())
    val state = editor.asStateFlow()

    init { load() }

    fun load() {
        editor.value = AppearanceEditorState()
        viewModelScope.launch {
            try {
                val initial = WidgetAppearanceStore.observe(getApplication()).first()
                editor.value = AppearanceEditorState(initial = initial)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("WidgetAppearance", "Unable to read widget appearance", e)
                editor.value = AppearanceEditorState(error = "读取组件外观失败")
            }
        }
    }

    fun save(appearance: WidgetAppearance) {
        val current = editor.value
        if (current.initial == null || current.saving || current.completion != null) return
        editor.value = current.copy(saving = true, error = null)
        viewModelScope.launch {
            try {
                WidgetAppearanceStore.save(getApplication(), appearance)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Logger.e("WidgetAppearance", "Unable to save widget appearance", e)
                editor.value = current.copy(error = "保存失败，请重试")
                return@launch
            }
            val updates = WidgetDataSyncHelper.updateAllWidgets(getApplication())
            val message = if (updates.succeeded) "组件外观已保存" else "外观已保存，部分组件更新失败，可点击组件刷新"
            editor.value = current.copy(completion = message)
        }
    }
}
