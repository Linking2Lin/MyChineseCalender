package lins.applications.mychinesecalender

import android.content.res.Configuration
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.StateRestorationTester
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import lins.applications.appwidget.appearance.WidgetAppearance
import lins.applications.appwidget.appearance.WidgetGradient
import lins.applications.appwidget.appearance.formatWidgetArgb
import lins.applications.mychinesecalender.ui.content.WidgetAppearanceEditor
import lins.applications.mychinesecalender.ui.content.WidgetAppearancePreview
import lins.applications.mychinesecalender.ui.theme.MyChineseCalendarTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetAppearanceEditorTest {
    @get:Rule val ui = createComposeRule()

    private fun field(label: String) = ui.onNode(hasSetTextAction() and hasText(label))

    @Test fun switchingPreviewKeepsTheSharedAppearanceUnchanged() {
        val initial = WidgetAppearance("山色", "清风")
        var committed: WidgetAppearance? = null
        ui.setContent {
            MaterialTheme {
                WidgetAppearanceEditor(initial, false, null, { committed = it }, {}) {
                    WidgetAppearancePreview(it)
                }
            }
        }
        ui.onNodeWithText("农历 · One UI 8.5").assertIsSelected()
        ui.onNodeWithText("农历 · One UI 9").performClick().assertIsSelected()
        ui.runOnIdle { assertNull(committed) }
        ui.onNodeWithText("确认保存").performClick()
        ui.runOnIdle { assertEquals(initial, committed) }
    }

    @Test fun draftsAndIncompleteColorsSurviveRestorationUntilConfirmed() {
        var committed: WidgetAppearance? = null
        val restoration = StateRestorationTester(ui)
        restoration.setContent {
            MaterialTheme {
                WidgetAppearanceEditor(WidgetAppearance(), false, null, { committed = it }, {}) { draft ->
                    Text("草稿/${draft.firstLine}/${draft.secondLine}/${draft.gradient?.top?.let(::formatWidgetArgb)}")
                }
            }
        }
        field("第一行文字").performScrollTo().performTextReplacement("山色")
        field("第二行文字").performScrollTo().performTextReplacement("清风")
        ui.onNodeWithText("自定义渐变").performScrollTo().performClick()
        field("顶部颜色").performScrollTo().performTextReplacement("#8099AABB")
        field("底部颜色").performScrollTo().performTextReplacement("#")
        ui.onNodeWithText("确认保存").assertIsNotEnabled()
        ui.onNodeWithText("草稿/山色/清风/#8099AABB").assertExists()
        restoration.emulateSavedInstanceStateRestore()
        field("底部颜色").assertTextContains("#")
        ui.onNodeWithText("确认保存").assertIsNotEnabled()
        ui.onNodeWithText("草稿/山色/清风/#8099AABB").assertExists()
        ui.runOnIdle { assertNull(committed) }
        field("底部颜色").performScrollTo().performTextReplacement("#00000000")
        ui.onNodeWithText("确认保存").assertIsEnabled().performClick()
        ui.runOnIdle {
            assertEquals(WidgetAppearance("山色", "清风", WidgetGradient(0x8099AABB.toInt(), 0)), committed)
        }
    }

    @Test fun resetOnlyChangesDraftAndBackDiscardsIt() {
        var commits = 0
        var backs = 0
        ui.setContent {
            MaterialTheme {
                WidgetAppearanceEditor(
                    WidgetAppearance("旧年", "旧日", WidgetGradient(-1, 0)), false, null,
                    { commits++ }, { backs++ },
                ) { draft -> Text(if (draft == WidgetAppearance()) "已预览默认外观" else "已预览自定义外观") }
            }
        }
        ui.onNodeWithText("恢复默认").performScrollTo().performClick()
        ui.onNodeWithText("已预览默认外观").assertExists()
        ui.onNodeWithText("使用当前系统配色").performScrollTo().performClick()
        ui.onNodeWithText("已预览自定义外观").assertExists()
        ui.onNodeWithText("返回").performClick()
        ui.runOnIdle {
            assertEquals(0, commits)
            assertEquals(1, backs)
        }
    }

    @Test fun editingOnlyTextPreservesBothCustomArgbValues() {
        val initial = WidgetAppearance(gradient = WidgetGradient(0x00112233, 0x80556677.toInt()))
        var committed: WidgetAppearance? = null
        ui.setContent {
            MaterialTheme {
                WidgetAppearanceEditor(initial, false, null, { committed = it }, {}) { Text("预览") }
            }
        }
        field("顶部颜色").assertTextContains("#00112233")
        field("底部颜色").assertTextContains("#80556677")
        field("第一行文字").performScrollTo().performTextReplacement("清风")
        ui.onNodeWithText("确认保存").performClick()
        ui.runOnIdle { assertEquals(initial.copy(firstLine = "清风"), committed) }
    }

    @Test fun currentSystemColorsAreSampledOnClickAndRemainEditableWithAFixedAppTheme() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        fun themedContext(nightMode: Int) = context.createConfigurationContext(
            Configuration(context.resources.configuration).apply {
                uiMode = (uiMode and Configuration.UI_MODE_NIGHT_MASK.inv()) or nightMode
            },
        )
        val day = themedContext(Configuration.UI_MODE_NIGHT_NO)
        val night = themedContext(Configuration.UI_MODE_NIGHT_YES)
        val dayColors = dynamicLightColorScheme(day)
        val nightColors = dynamicDarkColorScheme(night)
        val nightEnabled = mutableStateOf(false)
        var committed: WidgetAppearance? = null
        val restoration = StateRestorationTester(ui)
        restoration.setContent {
            CompositionLocalProvider(LocalContext provides if (nightEnabled.value) night else day) {
                MyChineseCalendarTheme(darkTheme = nightEnabled.value, dynamicColor = false) {
                    WidgetAppearanceEditor(WidgetAppearance(), false, null, { committed = it }, {}) { draft ->
                        Text("预览/${draft.gradient?.top}/${draft.gradient?.bottom}")
                    }
                }
            }
        }
        ui.onNodeWithText("使用当前系统配色").performScrollTo().performClick()
        ui.onNodeWithText("自定义渐变").assertIsSelected()
        val dayPreview = "预览/${dayColors.primary.toArgb()}/${dayColors.secondary.toArgb()}"
        ui.onNodeWithText(dayPreview).assertExists()
        ui.runOnIdle { nightEnabled.value = true }
        restoration.emulateSavedInstanceStateRestore()
        ui.onNodeWithText(dayPreview).assertExists()
        ui.onNodeWithText("使用当前系统配色").performScrollTo().performClick()
        field("顶部颜色").assertTextContains(formatWidgetArgb(nightColors.primary.toArgb()))
        field("底部颜色").assertTextContains(formatWidgetArgb(nightColors.secondary.toArgb()))
        field("底部颜色").performScrollTo().performTextReplacement("#4099AABB")
        ui.runOnIdle { assertNull(committed) }
        ui.onNodeWithText("确认保存").performClick()
        ui.runOnIdle {
            assertEquals(WidgetAppearance(gradient = WidgetGradient(nightColors.primary.toArgb(), 0x4099AABB)), committed)
        }
    }

    @Test fun swatchPreservesEndpointAlphaAndSliderChangesOnlySelectedEndpoint() {
        var committed: WidgetAppearance? = null
        ui.setContent {
            MaterialTheme {
                WidgetAppearanceEditor(
                    WidgetAppearance(gradient = WidgetGradient(0x40112233, 0xFF123456.toInt())),
                    false, null, { committed = it }, {},
                ) { Text("预览") }
            }
        }
        ui.onNodeWithContentDescription("顶部颜色 · 青绿").performScrollTo().performClick()
        ui.onNodeWithContentDescription("底部颜色 · 不透明度").performScrollTo()
            .performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        ui.onNodeWithText("确认保存").performClick()
        ui.runOnIdle {
            assertEquals(WidgetGradient(0x404D8A77, 0x00123456), committed?.gradient)
        }
    }
}
