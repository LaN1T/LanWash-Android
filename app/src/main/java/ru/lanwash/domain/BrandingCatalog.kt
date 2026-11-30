package ru.lanwash.domain

enum class BrandingDesign(val id: String) {
    BLUE("blue"),
    LIGHT("light"),
    DARK("dark"),
}

enum class BrandingFormat(val id: String, val shortName: String, val widthMm: Int, val heightMm: Int) {
    A4_LANDSCAPE("a4-landscape", "A4", 297, 210),
    A5_PORTRAIT("a5-portrait", "A5", 148, 210),
}

data class BrandingTemplate(val design: BrandingDesign, val format: BrandingFormat) {
    val id = "${design.id}-${format.id}"
    val pdfAsset = "branding/lanwash-$id.pdf"
    val previewAsset = "branding/lanwash-$id.png"
    val downloadName = "LanWash-${design.id}-${format.shortName}.pdf"
}

object BrandingCatalog {
    const val CLIENT_APP_URL = "https://www.rustore.ru/catalog/app/ru.lanwash.app?utm_source=lanwash_flyer"

    val templates: List<BrandingTemplate> = BrandingDesign.entries.flatMap { design ->
        BrandingFormat.entries.map { format -> BrandingTemplate(design, format) }
    }

    fun template(design: BrandingDesign, format: BrandingFormat) = BrandingTemplate(design, format)
}
