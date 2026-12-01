package lins.applications.appwidget.appearance

import android.content.Context
import androidx.datastore.core.DataMigration
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

private val Context.widgetAppearanceDataStore by preferencesDataStore(
    name = "widget_appearance",
    produceMigrations = { context ->
        listOf(WidgetAppearanceStore.LegacySystemColorMigration { currentSystemWidgetGradient(context) })
    },
)

object WidgetAppearanceStore {
    private val firstLine = stringPreferencesKey("first_line")
    private val secondLine = stringPreferencesKey("second_line")
    private val gradientTop = intPreferencesKey("gradient_top_argb")
    private val gradientBottom = intPreferencesKey("gradient_bottom_argb")
    private val backgroundMode = stringPreferencesKey("background_mode")

    /** 旧版 SYSTEM 有备用手动色对时优先恢复，否则在首次读写前固定当时的系统色。 */
    internal class LegacySystemColorMigration(private val systemGradient: () -> WidgetGradient) :
        DataMigration<Preferences> {
        override suspend fun shouldMigrate(currentData: Preferences): Boolean =
            currentData[backgroundMode] == "SYSTEM"

        override suspend fun migrate(currentData: Preferences): Preferences =
            currentData.toMutablePreferences().apply {
                if (this[gradientTop] == null || this[gradientBottom] == null) {
                    val colors = systemGradient()
                    this[gradientTop] = colors.top
                    this[gradientBottom] = colors.bottom
                }
                this[backgroundMode] = WidgetBackgroundMode.CUSTOM.name
            }

        override suspend fun cleanUp() = Unit
    }

    /** 首次使用时返回默认样式，读盘失败时向收集方抛出异常。 */
    fun observe(context: Context): Flow<WidgetAppearance> =
        observe(context.applicationContext.widgetAppearanceDataStore)

    /** 在同一次 DataStore 事务内修改文案和背景，写盘失败时由调用方保留草稿。 */
    suspend fun save(context: Context, appearance: WidgetAppearance) =
        save(context.applicationContext.widgetAppearanceDataStore, appearance)

    internal fun observe(store: DataStore<Preferences>): Flow<WidgetAppearance> =
        store.data.map { values ->
            val top = values[gradientTop]
            val bottom = values[gradientBottom]
            val gradient = if (top != null && bottom != null) WidgetGradient(top, bottom) else null
            // 旧配置只有手动渐变端点。缺失或未知的模式沿用升级前的显示方式。
            val mode = WidgetBackgroundMode.entries.find { it.name == values[backgroundMode] }
                ?: if (gradient == null) WidgetBackgroundMode.DEFAULT else WidgetBackgroundMode.CUSTOM
            WidgetAppearance(
                firstLine = values[firstLine].orEmpty(),
                secondLine = values[secondLine].orEmpty(),
                gradient = gradient,
                backgroundMode = mode,
            )
        }.distinctUntilChanged()

    internal suspend fun save(store: DataStore<Preferences>, appearance: WidgetAppearance) {
        store.edit { values ->
            values[firstLine] = appearance.firstLine
            values[secondLine] = appearance.secondLine
            values[backgroundMode] = appearance.backgroundMode.name
            val gradient = appearance.gradient
            if (gradient == null) {
                values.remove(gradientTop)
                values.remove(gradientBottom)
            } else {
                values[gradientTop] = gradient.top
                values[gradientBottom] = gradient.bottom
            }
        }
    }
}
