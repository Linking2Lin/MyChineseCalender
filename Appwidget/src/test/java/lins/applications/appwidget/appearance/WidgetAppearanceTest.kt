package lins.applications.appwidget.appearance

import lins.libs.module_base.model.LunarDateResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WidgetAppearanceTest {
    private val date = LunarDateResponse("丙午年", "八月初三")

    @Test fun defaultsKeepDateAndEmptyStateCopy() {
        val appearance = WidgetAppearance()
        assertEquals("丙午年" to "八月初三", appearance.displayLines(date))
        assertEquals("常能遣其欲而心自静，" to "澄其心而神自清。", appearance.displayLines(null))
        assertEquals("八月初三", appearance.compactText(date))
    }

    @Test fun eachLineHasAnIndependentFallbackAndCompactPrefersFirstCustomLine() {
        val secondOnly = WidgetAppearance(firstLine = "  ", secondLine = "慢慢来")
        assertEquals("丙午年" to "慢慢来", secondOnly.displayLines(date))
        assertEquals("常能遣其欲而心自静，" to "慢慢来", secondOnly.displayLines(null))
        assertEquals("慢慢来", secondOnly.compactText(date))

        val firstOnly = WidgetAppearance(firstLine = "新的一天")
        assertEquals("新的一天" to "八月初三", firstOnly.displayLines(date))
        assertEquals("新的一天" to "澄其心而神自清。", firstOnly.displayLines(null))
        assertEquals("新的一天", firstOnly.copy(secondLine = "慢慢来").compactText(date))
    }

    @Test fun parseAndFormatPreserveAllArgbBits() {
        assertEquals(0, parseWidgetArgb("#00000000"))
        assertEquals(0xFF00AABB.toInt(), parseWidgetArgb(" 00aAbB "))
        assertEquals(0x8045ABCD.toInt(), parseWidgetArgb("#8045abcd"))
        assertEquals("#00000000", formatWidgetArgb(0))
        assertEquals("#00112233", formatWidgetArgb(0x00112233))
        for (color in listOf(0, 0x00FFFFFF, 0x12345678, Int.MIN_VALUE, -1)) {
            assertEquals(color, parseWidgetArgb(formatWidgetArgb(color)))
        }
    }

    @Test fun rejectsMalformedColors() {
        for (input in listOf("", "#", "#123", "#1234567", "#123456789", "##123456", "0x123456", "+12345", "#GG00bb")) {
            assertNull(input, parseWidgetArgb(input))
        }
    }
}
