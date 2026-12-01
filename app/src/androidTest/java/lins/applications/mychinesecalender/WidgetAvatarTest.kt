package lins.applications.mychinesecalender

import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ImageDecoder
import android.graphics.Paint
import android.media.ExifInterface
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import lins.applications.appwidget.WIDGET_CUSTOM_IMAGE_FILE
import lins.applications.appwidget.WidgetImages
import lins.applications.mychinesecalender.util.WidgetImageManager
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class WidgetAvatarTest {
    private val target = InstrumentationRegistry.getInstrumentation().targetContext
    @get:Rule val folder = TemporaryFolder(target.cacheDir)
    private val context = object : ContextWrapper(target) {
        override fun getFilesDir(): File = folder.root
    }

    @Test fun panoramaKeepsCenterDetailThroughPngAndWidgetDecode() {
        val input = folder.newFile("panorama.png")
        val panorama = Bitmap.createBitmap(8192, 512, Bitmap.Config.RGB_565)
        try {
            val canvas = Canvas(panorama)
            canvas.drawColor(Color.GREEN)
            val paint = Paint()
            for (stripe in 0 until 32) {
                paint.color = if (stripe % 2 == 0) Color.RED else Color.BLUE
                val x = 3840f + 16 * stripe
                canvas.drawRect(x, 0f, x + 16f, 512f, paint)
            }
            input.outputStream().use { assertTrue(panorama.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { panorama.recycle() }

        val avatar = WidgetImageManager.decodeAvatar(ImageDecoder.createSource(input))
        try {
            assertEquals(256, avatar.width)
            assertEquals(avatar.width, avatar.height)
            val saved = File(folder.root, WIDGET_CUSTOM_IMAGE_FILE)
            saved.outputStream().use { assertTrue(avatar.compress(Bitmap.CompressFormat.PNG, 100, it)) }
        } finally { avatar.recycle() }

        val displayed = requireNotNull(WidgetImages.load(context))
        try {
            assertEquals(256, displayed.width)
            assertEquals(0, Color.alpha(displayed.getPixel(0, 0)))
            for (stripe in 1 until 31) {
                val expected = if (stripe % 2 == 0) Color.RED else Color.BLUE
                assertEquals(expected, displayed.getPixel(stripe * 8 + 4, 128))
            }
        } finally { displayed.recycle() }
    }

    @Test fun rotatedJpegKeepsExifOrientationInCenterCrop() {
        val input = folder.newFile("rotated.jpg")
        val image = Bitmap.createBitmap(160, 80, Bitmap.Config.ARGB_8888)
        try {
            val canvas = Canvas(image)
            canvas.drawColor(Color.RED)
            canvas.drawRect(80f, 0f, 160f, 80f, Paint().apply { color = Color.BLUE })
            input.outputStream().use { assertTrue(image.compress(Bitmap.CompressFormat.JPEG, 100, it)) }
        } finally { image.recycle() }
        ExifInterface(input.absolutePath).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            saveAttributes()
        }
        val avatar = WidgetImageManager.decodeAvatar(ImageDecoder.createSource(input))
        try {
            assertEquals(80, avatar.width)
            assertEquals(80, avatar.height)
            val top = avatar.getPixel(40, 20)
            val bottom = avatar.getPixel(40, 60)
            assertTrue(Color.red(top) > 200 && Color.blue(top) < 30)
            assertTrue(Color.blue(bottom) > 200 && Color.red(bottom) < 30)
        } finally { avatar.recycle() }
    }

    @Test fun previouslySavedSmallAvatarRetainsAllItsPixels() {
        val image = Bitmap.createBitmap(48, 48, Bitmap.Config.ARGB_8888)
        try {
            File(folder.root, WIDGET_CUSTOM_IMAGE_FILE).outputStream().use {
                assertTrue(image.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally { image.recycle() }
        val displayed = requireNotNull(WidgetImages.load(context))
        try {
            assertEquals(48, displayed.width)
            assertEquals(48, displayed.height)
        } finally { displayed.recycle() }
    }
}
