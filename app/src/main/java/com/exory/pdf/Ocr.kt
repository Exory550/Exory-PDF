package com.exory.pdf

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import com.google.android.gms.tasks.Tasks
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.io.File

// Harus dipanggil di luar UI thread. Memakai renderer sendiri agar tidak bentrok dengan tampilan
fun readText(file: File, pages: IntRange?): String {
    val recognizer = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
    try {
        PdfRenderer(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)).use { pdf ->
            return (pages ?: 0 until pdf.pageCount).joinToString("\n\n") { i ->
                val bitmap = pdf.openPage(i).use { p ->
                    Bitmap.createBitmap(2000, 2000 * p.height / p.width, Bitmap.Config.ARGB_8888).also {
                        it.eraseColor(Color.WHITE)
                        p.render(it, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                    }
                }
                val text = Tasks.await(recognizer.process(InputImage.fromBitmap(bitmap, 0))).text
                bitmap.recycle()
                text
            }
        }
    } finally {
        recognizer.close()
    }
}
