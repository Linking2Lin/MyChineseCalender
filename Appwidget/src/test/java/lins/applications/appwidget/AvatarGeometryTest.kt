package lins.applications.appwidget

import lins.applications.appwidget.helper.ImageGeometry
import lins.applications.appwidget.helper.ImageSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AvatarGeometryTest {
    @Test fun keepsPanoramaDetailWithoutUpscalingSmallImages() {
        assertEquals(ImageSize(4096, 256), ImageGeometry.avatarDecodeSize(8192, 512))
        assertEquals(ImageSize(256, 4096), ImageGeometry.avatarDecodeSize(512, 8192))
        assertEquals(ImageSize(512, 512), ImageGeometry.avatarDecodeSize(2000, 2000))
        assertEquals(ImageSize(17, 63), ImageGeometry.avatarDecodeSize(17, 63))
    }

    @Test fun boundsCanvasBeforeCenterCroppingExtremeInput() {
        for (width in listOf(1, 513, 100_000, Int.MAX_VALUE)) {
            for (height in listOf(1, 1025, 75_000, Int.MAX_VALUE)) {
                val size = ImageGeometry.avatarDecodeSize(width, height)
                assertTrue(size.width in 1..4096 && size.height in 1..4096)
                assertTrue(size.width.toLong() * size.height <= 1024 * 1024)
                assertTrue(minOf(size.width, size.height) <= 512)
            }
        }
    }
}
