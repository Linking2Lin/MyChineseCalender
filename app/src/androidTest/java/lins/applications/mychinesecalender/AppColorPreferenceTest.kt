package lins.applications.mychinesecalender

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.SideEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import lins.applications.mychinesecalender.ui.content.AppColorSwitch
import lins.applications.mychinesecalender.ui.theme.AppColorPreference
import lins.applications.mychinesecalender.ui.theme.CalendarAppTheme
import lins.applications.mychinesecalender.ui.theme.Purple40
import lins.applications.mychinesecalender.ui.theme.Purple80
import lins.applications.mychinesecalender.ui.theme.PurpleGrey40
import lins.applications.mychinesecalender.ui.theme.PurpleGrey80
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppColorPreferenceTest {
    @get:Rule val ui = createComposeRule()
    private data class Palette(val system: Boolean, val primary: Color, val secondary: Color)

    /** 在真实系统色板上切换主页开关，同时检查 Compose 颜色角色和设置读回值。 */
    @Test fun switchUpdatesBothMaterialRolesAndPersistsTheChoice() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val original = runBlocking { AppColorPreference.observe(context).first() }
        val night = context.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK ==
            Configuration.UI_MODE_NIGHT_YES
        val system = if (night) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        val systemRoles = Palette(true, system.primary, system.secondary)
        val fixedRoles = if (night) Palette(false, Purple80, PurpleGrey80) else Palette(false, Purple40, PurpleGrey40)
        val rendered = AtomicReference<Palette>()

        try {
            runBlocking { AppColorPreference.save(context, true) }
            ui.setContent {
                CalendarAppTheme { enabled ->
                    val scheme = MaterialTheme.colorScheme
                    SideEffect { rendered.set(Palette(enabled, scheme.primary, scheme.secondary)) }
                    AppColorSwitch(enabled)
                }
            }

            ui.waitUntil(5_000) { rendered.get() == systemRoles }
            val toggle = ui.onNodeWithText("应用跟随系统配色")
            toggle.assertIsOn().performClick()
            ui.waitUntil(5_000) { rendered.get() == fixedRoles }
            assertEquals(false, runBlocking { AppColorPreference.observe(context).first() })

            toggle.assertIsOff().performClick()
            ui.waitUntil(5_000) { rendered.get() == systemRoles }
            assertEquals(true, runBlocking { AppColorPreference.observe(context).first() })
        } finally {
            runBlocking { AppColorPreference.save(context, original) }
        }
    }
}
