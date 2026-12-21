package it.csanfilippo.stirpe.ui

import java.text.Normalizer

internal actual fun String.foldedForSearch(): String {
    val decomposed = Normalizer.normalize(lowercase(), Normalizer.Form.NFD)
    return buildString(decomposed.length) {
        for (char in decomposed) {
            when (Character.getType(char).toByte()) {
                Character.NON_SPACING_MARK, Character.COMBINING_SPACING_MARK, Character.ENCLOSING_MARK -> continue
            }
            // Letters that are not a base letter with an accent, so NFD leaves them as they are.
            when (char) {
                'ł' -> append('l')
                'ø' -> append('o')
                'đ', 'ð' -> append('d')
                'ı' -> append('i')
                'ß' -> append("ss")
                'æ' -> append("ae")
                'œ' -> append("oe")
                'þ' -> append("th")
                else -> append(char)
            }
        }
    }
}
