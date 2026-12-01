package lins.applications.mychinesecalender.ui.theme

import android.content.Context
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.retryWhen
import lins.libs.module_base.Logger

private val Context.themeStore by preferencesDataStore(name = "app_theme")

internal object AppColorPreference {
    private val followSystem = booleanPreferencesKey("follow_system_colors")

    fun observe(context: Context): Flow<Boolean> = context.applicationContext.themeStore.data
        .map { it[followSystem] ?: true }
        .retryWhen { cause, _ ->
            if (cause !is IOException) return@retryWhen false
            Logger.e("AppTheme", "Unable to read theme preference", cause)
            emit(true)
            delay(5_000)
            true
        }
        .distinctUntilChanged()

    suspend fun save(context: Context, enabled: Boolean) {
        context.applicationContext.themeStore.edit { it[followSystem] = enabled }
    }
}
