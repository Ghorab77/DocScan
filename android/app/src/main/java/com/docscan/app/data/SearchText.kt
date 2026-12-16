package com.docscan.app.data

import com.docscan.app.ocr.OcrLine
import java.text.Normalizer
import java.util.Locale

/** Text made comparable for the library search. */
object SearchText {
    private val marks = Regex("\\p{Mn}+")

    /**
     * Small letters, no accents or Arabic vowel marks, one form of alef, yeh, teh marbuta and kaf, and plain
     * digits, so a word is found however it was typed or read.
     */
    fun fold(text: String): String {
        val plain = marks.replace(Normalizer.normalize(text, Normalizer.Form.NFKD), "").lowercase(Locale.ROOT)
        val out = StringBuilder(plain.length)
        for (c in plain) when {
            c == 'ـ' -> Unit // tatweel, the stretched line inside a word
            c == 'ٱ' -> out.append('ا')
            c == 'ى' || c == 'ی' -> out.append('ي')
            c == 'ة' -> out.append('ه')
            c == 'ک' -> out.append('ك')
            c > '\u007F' && Character.isDigit(c) -> out.append(Character.digit(c, 10))
            else -> out.append(c)
        }
        return out.toString()
    }
}

/** A name for a document from its own first page. */
object SmartTitle {
    private const val LONGEST = 48

    /** The heading: the first of the largest lines near the top that reads like words. Null when nothing does. */
    fun from(lines: List<OcrLine>): String? {
        val named = lines.take(15).mapNotNull { line -> clean(line.text)?.let { it to line.h } }
        val tallest = named.maxOfOrNull { it.second } ?: return null
        return named.first { it.second >= tallest * 0.85f }.first
    }

    private fun clean(text: String): String? {
        val t = text.replace(Regex("\\s+"), " ").trim { !it.isLetterOrDigit() && it != ')' && it != '(' }
        val letters = t.count { it.isLetter() }
        if (letters < 3 || letters * 2 < t.count { !it.isWhitespace() }) return null
        if (t.length <= LONGEST) return t
        val cut = t.take(LONGEST + 1).lastIndexOf(' ')
        return if (cut > 0) t.take(cut) else t.take(LONGEST)
    }
}
