package it.csanfilippo.stirpe.gedcom

/**
 * This text in Unicode Normalization Form C, where accented letters are single characters: so that
 * a name typed as "è" matches one read from a file that spells it "e" plus a combining accent.
 */
internal expect fun String.toNfc(): String
