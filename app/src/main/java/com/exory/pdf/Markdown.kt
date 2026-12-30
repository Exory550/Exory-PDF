package com.exory.pdf

import android.graphics.Typeface
import android.text.SpannableStringBuilder
import android.text.style.StyleSpan

// Judul dan **tebal** jadi huruf tebal, daftar jadi bulatan
fun markdown(source: String): CharSequence {
    val text = source.replace(Regex("(?m)^#{1,6} +(.*)$"), "**$1**")
        .replace(Regex("(?m)^(\\s*)[*-] +"), "$1• ")
    val out = SpannableStringBuilder()
    var last = 0
    for (match in Regex("\\*\\*(.+?)\\*\\*").findAll(text)) {
        out.append(text, last, match.range.first)
        val start = out.length
        out.append(match.groupValues[1])
        out.setSpan(StyleSpan(Typeface.BOLD), start, out.length, 0)
        last = match.range.last + 1
    }
    out.append(text.substring(last))
    return out
}
