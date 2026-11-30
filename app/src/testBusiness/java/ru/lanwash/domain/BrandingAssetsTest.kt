package ru.lanwash.domain

import android.app.Application
import android.graphics.BitmapFactory
import com.google.zxing.BinaryBitmap
import com.google.zxing.RGBLuminanceSource
import com.google.zxing.common.HybridBinarizer
import com.google.zxing.qrcode.QRCodeReader
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BrandingAssetsTest {
    @Test fun everyTemplateHasPrintPdfAndPreviewWithClientQr() {
        BrandingCatalog.templates.forEach { template ->
            val pdf = File("src/business/assets", template.pdfAsset)
            val preview = File("src/business/assets", template.previewAsset)
            assertTrue("Нет PDF: $pdf", pdf.isFile)
            assertTrue("Нет превью: $preview", preview.isFile)
            assertTrue("Пустой PDF: $pdf", pdf.length() > 1_000)
            assertEquals("%PDF-", String(pdf.inputStream().use { it.readNBytes(5) }))

            val image = BitmapFactory.decodeFile(preview.absolutePath)
            val pixels = IntArray(image.width * image.height)
            image.getPixels(pixels, 0, image.width, 0, 0, image.width, image.height)
            val source = RGBLuminanceSource(image.width, image.height, pixels)
            val qr = QRCodeReader().decode(BinaryBitmap(HybridBinarizer(source)))
            assertEquals("QR в ${template.id}", BrandingCatalog.CLIENT_APP_URL, qr.text)
        }
    }
}
