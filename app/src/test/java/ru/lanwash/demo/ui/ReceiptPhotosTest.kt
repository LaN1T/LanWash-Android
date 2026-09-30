package ru.lanwash.demo.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Color
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.lanwash.demo.ui.components.orientReceiptBitmap
import ru.lanwash.demo.ui.components.saveReceiptWithPhoto

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class ReceiptPhotosTest {
    @get:Rule val folder = TemporaryFolder()

    @Test fun allExifOrientationsPreserveTheCorrectPixelOrder() {
        val bitmap = Bitmap.createBitmap(2, 3, Bitmap.Config.ARGB_8888)
        val colors = (1..6).map { Color.rgb(it * 30, 0, 0) }
        bitmap.setPixels(colors.toIntArray(), 0, 2, 0, 0, 2, 3)
        val expectations = listOf(
            listOf(1, 2, 3, 4, 5, 6), listOf(2, 1, 4, 3, 6, 5),
            listOf(6, 5, 4, 3, 2, 1), listOf(5, 6, 3, 4, 1, 2),
            listOf(1, 3, 5, 2, 4, 6), listOf(5, 3, 1, 6, 4, 2),
            listOf(6, 4, 2, 5, 3, 1), listOf(2, 4, 6, 1, 3, 5),
        )
        expectations.forEachIndexed { index, order ->
            val orientation = index + 1
            val rotated = orientReceiptBitmap(bitmap, orientation)
            assertEquals("EXIF $orientation width", if (orientation >= 5) 3 else 2, rotated.width)
            assertEquals("EXIF $orientation height", if (orientation >= 5) 2 else 3, rotated.height)
            val actual = IntArray(6)
            rotated.getPixels(actual, 0, rotated.width, 0, 0, rotated.width, rotated.height)
            assertArrayEquals("EXIF $orientation pixels", order.map { colors[it - 1] }.toIntArray(), actual)
        }
    }

    @Test fun successfulReceiptKeepsItsOwnedPhoto() = runBlocking {
        val directory = folder.newFolder("success")
        val path = saveReceiptWithPhoto(directory, "photo", { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }, { false }) { it!! }
        assertArrayEquals(byteArrayOf(1, 2, 3), File(path).readBytes())
    }

    @Test fun rejectedReceiptDeletesItsCopiedPhoto() = runBlocking {
        val directory = folder.newFolder("rejected")
        try {
            saveReceiptWithPhoto<Unit>(directory, "photo", { ByteArrayInputStream(byteArrayOf(1, 2, 3)) }, { false }) {
                throw IllegalArgumentException("Недоступная мойка")
            }
            fail("The repository failure must propagate")
        } catch (expected: IllegalArgumentException) {
            assertEquals("Недоступная мойка", expected.message)
        }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun failedCopyDeletesThePartialFile() = runBlocking {
        val directory = folder.newFolder("partial")
        var sent = false
        val brokenInput = object : InputStream() {
            private var reads = 0
            override fun read(): Int = if (reads++ < 4) 42 else throw IOException("Source disappeared")
        }
        try {
            saveReceiptWithPhoto(directory, "photo", { brokenInput }, { false }) { sent = true }
            fail("The input failure must propagate")
        } catch (_: IOException) { }
        assertFalse(sent)
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancellationBeforeCommitDeletesTheCopy() = runBlocking {
        val directory = folder.newFolder("cancelled")
        try {
            saveReceiptWithPhoto<Unit>(directory, "photo", { ByteArrayInputStream(byteArrayOf(7)) }, { false }) {
                throw CancellationException("Before commit")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
        assertTrue(directory.listFiles().orEmpty().isEmpty())
    }

    @Test fun cancellationAfterCommitKeepsTheReferencedPhoto() = runBlocking {
        val directory = folder.newFolder("committed")
        var owned: String? = null
        try {
            saveReceiptWithPhoto<Unit>(directory, "photo", { ByteArrayInputStream(byteArrayOf(8)) }, { path -> path == owned }) { path ->
                owned = path
                throw CancellationException("Committed before cancellation returned")
            }
            fail("Cancellation must propagate")
        } catch (_: CancellationException) { }
        assertArrayEquals(byteArrayOf(8), File(requireNotNull(owned)).readBytes())
    }
}
