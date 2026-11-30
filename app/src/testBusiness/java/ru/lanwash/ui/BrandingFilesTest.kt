package ru.lanwash.ui

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.lanwash.domain.BrandingCatalog
import ru.lanwash.domain.BrandingDesign
import ru.lanwash.domain.BrandingFormat
import ru.lanwash.ui.business.BrandingFiles
import java.io.ByteArrayOutputStream
import java.io.File

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, sdk = [28])
class BrandingFilesTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val template = BrandingCatalog.template(BrandingDesign.LIGHT, BrandingFormat.A4_LANDSCAPE)

    @Test fun exportWritesExactBundledPdf() {
        val expected = File("src/business/assets", template.pdfAsset).readBytes()
        val output = ByteArrayOutputStream()

        BrandingFiles.writePdf(context, template, output)

        assertArrayEquals(expected, output.toByteArray())
    }

    @Test fun shareCopyHasReadableNameAndExactContent() {
        val file = BrandingFiles.copyForShare(context, template)

        assertEquals(template.downloadName, file.name)
        assertEquals(File(context.cacheDir, "branding"), file.parentFile)
        assertArrayEquals(File("src/business/assets", template.pdfAsset).readBytes(), file.readBytes())
    }
}
