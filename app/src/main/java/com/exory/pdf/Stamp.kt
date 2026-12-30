package com.exory.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.util.Matrix
import kotlin.math.atan2
import kotlin.math.hypot

// Menggambar dengan koordinat halaman seperti yang tampil di layar, termasuk halaman yang diputar
private fun stamp(doc: PDDocument, page: PDPage, draw: (PDPageContentStream, Float, Float) -> Unit) {
    val b = page.cropBox
    val x = b.lowerLeftX
    val y = b.lowerLeftY
    val turn = (page.rotation % 360 + 360) % 360
    val matrix = when (turn) {
        90 -> Matrix(0f, 1f, -1f, 0f, x + b.width, y)
        180 -> Matrix(-1f, 0f, 0f, -1f, x + b.width, y + b.height)
        270 -> Matrix(0f, -1f, 1f, 0f, x, y + b.height)
        else -> Matrix(1f, 0f, 0f, 1f, x, y)
    }
    PDPageContentStream(doc, page, PDPageContentStream.AppendMode.APPEND, true, true).use {
        it.transform(matrix)
        if (turn % 180 == 0) draw(it, b.width, b.height) else draw(it, b.height, b.width)
    }
}

private fun PDPageContentStream.write(text: String, size: Float, matrix: Matrix) {
    beginText()
    setFont(PDType1Font.HELVETICA_BOLD, size)
    setTextMatrix(matrix)
    showText(text)
    endText()
}

private fun textWidth(text: String, size: Float) = PDType1Font.HELVETICA_BOLD.getStringWidth(text) / 1000 * size

fun watermark(doc: PDDocument, text: String, scale: Float = 1f, alpha: Float = 0.25f) {
    for (page in doc.pages) stamp(doc, page) { out, w, h ->
        val size = minOf(hypot(w, h) * 0.7f / textWidth(text, 1f), w / 5) * scale
        val angle = atan2(h, w).toDouble()
        val half = textWidth(text, size) / 2
        val state = PDExtendedGraphicsState()
        state.setNonStrokingAlphaConstant(alpha)
        out.setGraphicsStateParameters(state)
        out.setNonStrokingColor(128, 128, 128)
        val tx = w / 2 - half * Math.cos(angle).toFloat()
        val ty = h / 2 - half * Math.sin(angle).toFloat()
        out.write(text, size, Matrix.getRotateInstance(angle, tx, ty))
    }
}

fun numberPages(doc: PDDocument) {
    doc.pages.forEachIndexed { i, page ->
        stamp(doc, page) { out, w, _ ->
            val text = "${i + 1}"
            out.setNonStrokingColor(0, 0, 0)
            out.write(text, 11f, Matrix(1f, 0f, 0f, 1f, (w - textWidth(text, 11f)) / 2, 20f))
        }
    }
}

fun addImage(doc: PDDocument, index: Int, image: android.graphics.Bitmap, point: android.graphics.PointF, size: Float) {
    val source = com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory.createFromImage(doc, image)
    stamp(doc, doc.getPage(index)) { out, w, h ->
        val iw = w * size
        val ih = iw * image.height / image.width
        out.drawImage(source, point.x * w - iw / 2, h - point.y * h - ih / 2, iw, ih)
    }
}
