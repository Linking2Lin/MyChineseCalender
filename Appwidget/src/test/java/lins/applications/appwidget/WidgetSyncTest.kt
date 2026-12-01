package lins.applications.appwidget

import androidx.work.ListenableWorker.Result
import java.time.LocalDate
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import lins.applications.appwidget.helper.WidgetScheduler
import lins.applications.appwidget.helper.WidgetUpdateResult
import lins.applications.appwidget.helper.syncWidgetDate
import lins.applications.appwidget.worker.executeWidgetSync
import lins.libs.module_base.data.DailyCache
import lins.libs.module_base.data.DailyRepository
import lins.libs.module_base.model.LunarDateResponse
import org.junit.Assert.*
import org.junit.Test

class WidgetSyncTest {
    private val day = LocalDate.of(2026, 9, 13)
    private val lunar = LunarDateResponse("丙午年", "八月初三")

    private class Cache : DailyCache<LunarDateResponse> {
        val entries = mutableMapOf<LocalDate, LunarDateResponse>()
        override suspend fun read(date: LocalDate) = entries[date]
        override fun observe(date: LocalDate) = flowOf(entries[date])
        override suspend fun write(date: LocalDate, data: LunarDateResponse) { entries[date] = data }
        override suspend fun prune(before: LocalDate, after: LocalDate) {}
    }

    @Test fun cachedDateUpdatesAllInstancesOnceWithoutFetching() = runTest {
        val cache = Cache().apply { entries[day] = lunar }
        val repository = DailyRepository(cache, { error("Unexpected fetch") }, { _, _ -> true }, { day })
        var updates = 0
        val result = syncWidgetDate(repository, { day }) {
            updates++
            WidgetUpdateResult(3, 0)
        }
        assertTrue(result.succeeded)
        assertEquals(1, updates)
    }

    @Test fun missingDayRequestsAnEmptyFrameBeforeNetworkAndPublishesCurrentDayAfterMidnight() = runTest {
        val tomorrow = day.plusDays(1)
        var today = day
        val events = mutableListOf<String>()
        val cache = Cache()
        val repository = DailyRepository(cache, { date ->
            events += "fetch $date"
            today = tomorrow
            lunar
        }, { _, _ -> true }, { today })

        val result = syncWidgetDate(repository, { today }) {
            events += if (today in cache.entries) "ready $today" else "empty $today"
            WidgetUpdateResult(1, 0)
        }
        assertTrue(result.succeeded)
        assertEquals(
            listOf("empty $day", "fetch $day", "empty $tomorrow", "fetch $tomorrow", "ready $tomorrow"),
            events,
        )
    }

    @Test fun offlineCrossDayClearsYesterdayAndLeavesFailureRetryable() = runTest {
        val cache = Cache().apply { entries[day.minusDays(1)] = lunar }
        val events = mutableListOf<String>()
        val repository = DailyRepository(cache, {
            events += "network"
            error("Offline")
        }, { _, _ -> true }, { day })
        val result = syncWidgetDate(repository, { day }) {
            assertNull(cache.entries[day])
            events += "update"
            WidgetUpdateResult(1, 0)
        }
        assertEquals(listOf("update", "network", "update"), events)
        assertFalse(result.dataReady)
    }

    @Test fun yesterdayBackoffDoesNotBlockTodayAndRepeatedClicksCoalesceSeparately() = runTest {
        val previous = WidgetScheduler.immediateName(day.minusDays(1), fromClick = false)
        val automatic = WidgetScheduler.immediateName(day, fromClick = false)
        val click = WidgetScheduler.immediateName(day, fromClick = true)
        assertNotEquals(previous, automatic)
        assertNotEquals(automatic, click)
        assertEquals(click, WidgetScheduler.immediateName(day, fromClick = true))
        assertEquals(Result.retry(), executeWidgetSync(day.toString(), day, fromClick = false) { false })
        assertEquals(Result.failure(), executeWidgetSync(day.toString(), day, fromClick = true) { false })
        assertEquals(Result.success(), executeWidgetSync(day.toString(), day, fromClick = true) { true })
    }

    @Test fun expiredWorkExitsBeforeNetworkAndLegacyWorkWithoutDateStillRuns() = runTest {
        assertEquals(Result.success(), executeWidgetSync(day.minusDays(1).toString(), day, fromClick = false) {
            error("Expired work should not run")
        })
        var ran = false
        val legacy = executeWidgetSync(null, day, fromClick = false) {
            ran = true
            true
        }
        assertTrue(ran)
        assertEquals(Result.success(), legacy)
    }
}
