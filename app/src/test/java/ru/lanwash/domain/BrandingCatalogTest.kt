package ru.lanwash.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandingCatalogTest {
    @Test fun providesEveryDesignInBothPrintFormats() {
        val templates = BrandingCatalog.templates

        assertEquals(6, templates.size)
        assertEquals(6, templates.map { it.id }.toSet().size)
        BrandingDesign.entries.forEach { design ->
            assertEquals(BrandingFormat.entries.toSet(), templates.filter { it.design == design }.map { it.format }.toSet())
        }
    }

    @Test fun formatsMatchPhysicalPaperSizes() {
        val a4 = BrandingCatalog.template(BrandingDesign.BLUE, BrandingFormat.A4_LANDSCAPE)
        val a5 = BrandingCatalog.template(BrandingDesign.BLUE, BrandingFormat.A5_PORTRAIT)

        assertEquals(297 to 210, a4.format.widthMm to a4.format.heightMm)
        assertEquals(148 to 210, a5.format.widthMm to a5.format.heightMm)
    }

    @Test fun assetsAndDownloadsHaveUniquePredictableNames() {
        val template = BrandingCatalog.template(BrandingDesign.DARK, BrandingFormat.A5_PORTRAIT)

        assertEquals("dark-a5-portrait", template.id)
        assertEquals("branding/lanwash-dark-a5-portrait.pdf", template.pdfAsset)
        assertEquals("branding/lanwash-dark-a5-portrait.png", template.previewAsset)
        assertEquals("LanWash-dark-A5.pdf", template.downloadName)
        assertTrue(BrandingCatalog.templates.flatMap { listOf(it.pdfAsset, it.previewAsset, it.downloadName) }.none { it.contains("..") })
    }

    @Test fun qrLeadsOnlyToClientApplication() {
        assertEquals(
            "https://www.rustore.ru/catalog/app/ru.lanwash.app?utm_source=lanwash_flyer",
            BrandingCatalog.CLIENT_APP_URL,
        )
    }
}
