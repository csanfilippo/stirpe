package it.csanfilippo.stirpe.gedcom

import java.text.Normalizer

internal actual fun String.toNfc(): String = Normalizer.normalize(this, Normalizer.Form.NFC)
