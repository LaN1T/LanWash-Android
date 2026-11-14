package ru.lanwash.ui

import android.app.Application
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import androidx.exifinterface.media.ExifInterface
import java.io.File
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import ru.lanwash.ui.components.UploadPhotos
import ru.lanwash.ui.components.writeUploadJpeg

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class UploadPhotosTest {
    @get:Rule val folder = TemporaryFolder()

    /** Фото 3200×1600 «как с камеры»: левая половина красная, правая синяя, EXIF с поворотом, GPS и моделью телефона. */
    private fun cameraPhoto(): File {
        val bitmap = Bitmap.createBitmap(3200, 1600, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.RED)
        for (y in 0 until 1600) for (x in 1600 until 3200) bitmap.setPixel(x, y, Color.BLUE)
        val file = folder.newFile("camera.jpg")
        file.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 95, it) }
        ExifInterface(file.path).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_ROTATE_90.toString())
            setLatLong(55.7558, 37.6173)
            setAttribute(ExifInterface.TAG_MAKE, "PhoneMaker")
            saveAttributes()
        }
        return file
    }

    @Test fun photoIsDownscaledRotatedAndLosesExifAndGps() {
        val source = cameraPhoto()
        val sourceBytes = source.readBytes()
        val result = writeUploadJpeg(source, File(folder.root, "upload.jpg"), UploadPhotos.PHOTO_MAX_SIDE)
        // Исходник не меняется: фото, выбранное в форме, остаётся на месте до успешной отправки.
        assertArrayEquals(sourceBytes, source.readBytes())
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(result.path, bounds)
        // Повёрнуто по EXIF (90°) и уменьшено до 1600 по длинной стороне.
        assertEquals(800, bounds.outWidth)
        assertEquals(1600, bounds.outHeight)
        assertEquals("image/jpeg", bounds.outMimeType)
        val exif = ExifInterface(result.path)
        assertNull(exif.latLong)
        assertNull(exif.getAttribute(ExifInterface.TAG_GPS_LATITUDE))
        assertNull(exif.getAttribute(ExifInterface.TAG_MAKE))
        assertTrue(exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_UNDEFINED) in
            setOf(ExifInterface.ORIENTATION_UNDEFINED, ExifInterface.ORIENTATION_NORMAL))
        assertFalse(String(result.readBytes(), Charsets.ISO_8859_1).contains("PhoneMaker"))
        // Поворот на 90° по часовой: левая (красная) половина оказалась сверху.
        val decoded = BitmapFactory.decodeFile(result.path)
        assertTrue(Color.red(decoded.getPixel(400, 200)) > 200 && Color.blue(decoded.getPixel(400, 200)) < 60)
        assertTrue(Color.blue(decoded.getPixel(400, 1400)) > 200 && Color.red(decoded.getPixel(400, 1400)) < 60)
        assertTrue(result.length() < UploadPhotos.MAX_BYTES)
    }

    @Test fun logoIsLimitedTo512AndTransparencyBecomesWhite() {
        val logo = Bitmap.createBitmap(1024, 1024, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.TRANSPARENT) }
        val source = folder.newFile("logo.png")
        source.outputStream().use { logo.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val result = writeUploadJpeg(source, File(folder.root, "logo.jpg"), UploadPhotos.maxSide("logo"))
        val decoded = BitmapFactory.decodeFile(result.path)
        assertEquals(512, decoded.width)
        assertEquals(512, decoded.height)
        val pixel = decoded.getPixel(256, 256)
        assertTrue(Color.red(pixel) > 240 && Color.green(pixel) > 240 && Color.blue(pixel) > 240)
    }

    @Test fun smallPhotoIsNotUpscaledAndBrokenFileIsRejected() {
        val small = Bitmap.createBitmap(300, 200, Bitmap.Config.ARGB_8888).apply { eraseColor(Color.GREEN) }
        val source = folder.newFile("small.jpg")
        source.outputStream().use { small.compress(Bitmap.CompressFormat.JPEG, 90, it) }
        val result = writeUploadJpeg(source, File(folder.root, "small-upload.jpg"), UploadPhotos.PHOTO_MAX_SIDE)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(result.path, bounds)
        assertEquals(300, bounds.outWidth)
        assertEquals(200, bounds.outHeight)
        val broken = folder.newFile("broken.jpg").apply { writeBytes(byteArrayOf(1, 2, 3, 4)) }
        assertTrue(runCatching { writeUploadJpeg(broken, File(folder.root, "broken-upload.jpg"), 1600) }.exceptionOrNull() is IllegalArgumentException)
    }
}
