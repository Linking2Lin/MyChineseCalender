package lins.applications.appwidget

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import lins.applications.appwidget.helper.WidgetInstances
import lins.applications.appwidget.helper.WidgetUpdateResult
import org.junit.Assert.*
import org.junit.Test

class WidgetInstancesTest {
    private val legacy = MyAppWidgetReceiver::class.java
    private val modern = OneUi9AppWidgetReceiver::class.java

    /** 先后添加和删除两个入口，验证仅有其中一版时仍有调度需求，混用时各自只刷新一次。 */
    @Test fun schedulingAndRefreshUseTheSameActiveInstances() = runTest {
        val installed = mutableMapOf<Class<out CalendarWidgetReceiver>, IntArray>()
        val instances = WidgetInstances { installed[it] ?: intArrayOf() }
        suspend fun verify(vararg expected: Pair<Int, WidgetLayout>) {
            assertEquals(expected.isNotEmpty(), instances.hasWidgets())
            val requests = mutableListOf<Pair<Int, WidgetLayout>>()
            val result = instances.updateAll({ _, e -> throw e }) { widget, id ->
                requests += id to widget.layout
            }
            assertEquals(expected.toList(), requests)
            assertEquals(WidgetUpdateResult(expected.size, 0), result)
        }

        verify()
        installed[legacy] = intArrayOf(1)
        verify(1 to WidgetLayout.ONE_UI_8_5)
        installed[modern] = intArrayOf(2, 3)
        verify(1 to WidgetLayout.ONE_UI_8_5, 2 to WidgetLayout.ONE_UI_9, 3 to WidgetLayout.ONE_UI_9)
        installed.remove(legacy)
        verify(2 to WidgetLayout.ONE_UI_9, 3 to WidgetLayout.ONE_UI_9)
        installed.remove(modern)
        verify()
    }

    /** 一个入口枚举失败、另一个入口有实例已被删除时，仍刷新余下实例并分别记录失败。 */
    @Test fun enumerationAndInstanceFailuresAreCountedWithoutSkippingOtherInstances() = runTest {
        val instances = WidgetInstances { if (it == legacy) error("Enumeration failed") else intArrayOf(4, 5) }
        val errors = mutableListOf<Class<out CalendarWidgetReceiver>>()
        val visited = mutableListOf<Int>()
        val result = instances.updateAll({ receiver, _ -> errors += receiver }) { _, id ->
            visited += id
            if (id == 4) error("Widget removed")
        }
        assertEquals(listOf(legacy), errors)
        assertEquals(listOf(4, 5), visited)
        assertEquals(WidgetUpdateResult(2, 2), result)
    }

    /** 无论枚举还是更新期间被取消，都不再访问下一入口。 */
    @Test fun cancellationStopsBothProviders() = runTest {
        for (duringEnumeration in listOf(true, false)) {
            val instances = WidgetInstances { receiver ->
                assertEquals(legacy, receiver)
                if (duringEnumeration) throw CancellationException()
                intArrayOf(1)
            }
            try {
                instances.updateAll({ _, _ -> fail("Unexpected failure") }) { _, _ -> throw CancellationException() }
                fail("Expected cancellation")
            } catch (_: CancellationException) { }
        }
    }
}
