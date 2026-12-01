package lins.applications.appwidget.appearance

import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.preferencesOf
import androidx.datastore.preferences.core.stringPreferencesKey
import java.io.File
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class WidgetAppearanceStoreTest {
    @get:Rule val temporaryFolder = TemporaryFolder()

    @Test fun persistsCompleteAppearanceAcrossReopenAndCanResetGradient() = runTest {
        val file = File(temporaryFolder.root, "widget.preferences_pb")
        val writerJob = SupervisorJob(backgroundScope.coroutineContext[Job])
        val writerScope = CoroutineScope(backgroundScope.coroutineContext + writerJob)
        val appearance = WidgetAppearance("第一行", "第二行", WidgetGradient(0, 0x80445566.toInt()))
        try {
            val writer = PreferenceDataStoreFactory.create(scope = writerScope) { file }
            assertEquals(WidgetAppearance(), WidgetAppearanceStore.observe(writer).first())
            WidgetAppearanceStore.save(writer, appearance)
        } finally {
            writerJob.cancelAndJoin()
        }

        val reader = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        assertEquals(appearance, WidgetAppearanceStore.observe(reader).first())
        val textOnly = appearance.copy(firstLine = "", gradient = null, backgroundMode = WidgetBackgroundMode.DEFAULT)
        WidgetAppearanceStore.save(reader, textOnly)
        assertEquals(textOnly, WidgetAppearanceStore.observe(reader).first())
    }

    @Test fun legacyManualColorsSurviveSwitchingBetweenDefaultAndCustom() = runTest {
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) {
            File(temporaryFolder.root, "legacy.preferences_pb")
        }
        val manual = WidgetGradient(0x00112233, 0x80445566.toInt())
        store.edit {
            it[stringPreferencesKey("first_line")] = "旧文案"
            it[intPreferencesKey("gradient_top_argb")] = manual.top
            it[intPreferencesKey("gradient_bottom_argb")] = manual.bottom
        }
        val legacy = WidgetAppearanceStore.observe(store).first()
        assertEquals(WidgetAppearance("旧文案", gradient = manual), legacy)
        assertEquals(WidgetBackgroundMode.CUSTOM, legacy.backgroundMode)
        for (mode in listOf(WidgetBackgroundMode.DEFAULT, WidgetBackgroundMode.CUSTOM)) {
            val updated = legacy.copy(backgroundMode = mode)
            WidgetAppearanceStore.save(store, updated)
            assertEquals(updated, WidgetAppearanceStore.observe(store).first())
        }
    }

    @Test fun migratingOldSystemModePrefersBothSavedColorsIncludingTransparentBlack() = runTest {
        val mode = stringPreferencesKey("background_mode")
        val top = intPreferencesKey("gradient_top_argb")
        val bottom = intPreferencesKey("gradient_bottom_argb")
        val manual = preferencesOf(mode to "SYSTEM", top to 0, bottom to 0x80445566.toInt())
        val migration = WidgetAppearanceStore.LegacySystemColorMigration { error("unexpected palette lookup") }
        assertTrue(migration.shouldMigrate(manual))
        val migrated = migration.migrate(manual)
        assertEquals(0, migrated[top])
        assertEquals(0x80445566.toInt(), migrated[bottom])
        assertEquals("CUSTOM", migrated[mode])
        assertFalse(migration.shouldMigrate(migrated))
        assertFalse(migration.shouldMigrate(preferencesOf(mode to "DEFAULT")))
    }

    @Test fun migratingAnIncompleteSystemPairFreezesBothEndpointsOnDisk() = runTest {
        val file = File(temporaryFolder.root, "system.preferences_pb")
        val writerJob = SupervisorJob(backgroundScope.coroutineContext[Job])
        try {
            val writer = PreferenceDataStoreFactory.create(
                scope = CoroutineScope(backgroundScope.coroutineContext + writerJob),
            ) { file }
            writer.edit {
                it[stringPreferencesKey("background_mode")] = "SYSTEM"
                it[stringPreferencesKey("second_line")] = "旧文案"
                it[intPreferencesKey("gradient_bottom_argb")] = 0
            }
        } finally {
            writerJob.cancelAndJoin()
        }

        val snapshot = WidgetGradient(0xFF204360.toInt(), 0xFF354C70.toInt())
        val expected = WidgetAppearance(secondLine = "旧文案", gradient = snapshot)
        val migrationJob = SupervisorJob(backgroundScope.coroutineContext[Job])
        var reads = 0
        val migration = WidgetAppearanceStore.LegacySystemColorMigration {
            reads++
            snapshot
        }
        try {
            val store = PreferenceDataStoreFactory.create(
                migrations = listOf(migration),
                scope = CoroutineScope(backgroundScope.coroutineContext + migrationJob),
            ) { file }
            assertEquals(expected, WidgetAppearanceStore.observe(store).first())
            assertEquals(1, reads)
        } finally {
            migrationJob.cancelAndJoin()
        }

        val reopened = PreferenceDataStoreFactory.create(
            migrations = listOf(WidgetAppearanceStore.LegacySystemColorMigration { error("unexpected palette lookup") }),
            scope = backgroundScope,
        ) { file }
        assertEquals(expected, WidgetAppearanceStore.observe(reopened).first())
    }

    @Test fun unreadablePreferencesPropagateFailureInsteadOfShowingFreshDefaults() = runTest {
        val file = File(temporaryFolder.root, "widget.preferences_pb")
        file.writeBytes(byteArrayOf(0x0F))
        val store = PreferenceDataStoreFactory.create(scope = backgroundScope) { file }
        try {
            WidgetAppearanceStore.observe(store).first()
            fail("Expected unreadable preferences to propagate to the editor")
        } catch (_: IOException) {
            // 空文件与损坏文件应当给设置页不同的结果，避免用默认值覆盖已有配置。
        }
    }
}
