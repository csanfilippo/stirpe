package it.csanfilippo.stirpe.model

import kotlin.jvm.JvmInline

/**
 * The cross-reference identifier (xref) of an [Individual], such as `I1`.
 *
 * It holds the identifier only, without any file-format syntax. Within a [FamilyTree] an xref
 * value is unique across individuals and families.
 */
@JvmInline
value class IndividualXref(val value: String) {
    init {
        require(value.isNotBlank()) { "An xref can't be blank" }
    }

    override fun toString(): String = value
}

/**
 * The cross-reference identifier (xref) of a [Family], such as `F1`.
 *
 * It holds the identifier only, without any file-format syntax. Within a [FamilyTree] an xref
 * value is unique across individuals and families.
 */
@JvmInline
value class FamilyXref(val value: String) {
    init {
        require(value.isNotBlank()) { "An xref can't be blank" }
    }

    override fun toString(): String = value
}
