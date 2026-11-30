package ru.lanwash.ui.business

import android.content.Context
import ru.lanwash.domain.BrandingTemplate
import java.io.File
import java.io.OutputStream

object BrandingFiles {
    fun writePdf(context: Context, template: BrandingTemplate, output: OutputStream) {
        context.assets.open(template.pdfAsset).use { input -> input.copyTo(output) }
    }

    fun copyForShare(context: Context, template: BrandingTemplate): File {
        val directory = File(context.cacheDir, "branding").apply { mkdirs() }
        return File(directory, template.downloadName).also { file ->
            file.outputStream().buffered().use { output -> writePdf(context, template, output) }
        }
    }
}
