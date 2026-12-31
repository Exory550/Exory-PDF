package com.exory.pdf

import android.app.Activity
import android.graphics.Typeface
import android.text.Layout
import android.text.SpannableStringBuilder
import android.text.style.*

// Judul dan **tebal** jadi huruf tebal, *miring* dibersihkan, daftar jadi bulatan
fun markdown(source: String): CharSequence {
    val text = source.replace(Regex("(?m)^#{1,6} +(.*)$"), "**$1**")
        .replace(Regex("(?m)^(\\s*)[*-] +"), "$1• ")
        .replace(Regex("(?<!\\*)\\*(?!\\*)([^*\\n]+)(?<!\\*)\\*(?!\\*)"), "$1")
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

fun Activity.chatText(history: List<Pair<Boolean, String>>, extra: String): CharSequence {
    val out = SpannableStringBuilder()
    val color = accent()
    val you = if (tr("Batal") == "Batal") "Anda" else "You"
    fun mark(span: Any, start: Int) = out.setSpan(span, start, out.length, 33)
    for ((user, message) in history) {
        val start = out.length
        out.append(if (user) you else "AI").append('\n')
        mark(StyleSpan(Typeface.BOLD), start)
        mark(ForegroundColorSpan(color), start)
        mark(RelativeSizeSpan(0.85f), start)
        val body = out.length
        out.append(if (user) message else markdown(message.trim()))
        if (user) {
            mark(BackgroundColorSpan(color and 0x00FFFFFF or 0x33000000), body)
            mark(AlignmentSpan.Standard(Layout.Alignment.ALIGN_OPPOSITE), start)
        }
        out.append("\n\n")
    }
    out.append(extra.trim())
    return out
}
