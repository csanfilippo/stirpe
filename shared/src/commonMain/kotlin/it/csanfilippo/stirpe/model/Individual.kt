package it.csanfilippo.stirpe.model

/** A person in a [FamilyTree]. Relationships are held by [Family] records, not here. */
data class Individual(
    val xref: IndividualXref,
    val name: PersonalName = PersonalName(),
    val sex: Sex = Sex.Unknown,
    val birth: Event? = null,
    val death: Event? = null,
    val note: String? = null,
) {
    init {
        require(note == null || note.isNotBlank()) { "A note can't be blank; use null" }
    }

    /** Whether the individual has died, which is known from a [death] event even without details. */
    val isDeceased: Boolean
        get() = death != null
}

/** An individual's name. Either part may be unknown. */
data class PersonalName(
    val given: String? = null,
    val surname: String? = null,
) {
    init {
        require(given == null || given.isNotBlank()) { "Given names can't be blank; use null" }
        require(surname == null || surname.isNotBlank()) { "A surname can't be blank; use null" }
    }

    /** Given names then surname, separated by a space; empty if both are unknown. */
    val fullName: String
        get() = listOfNotNull(given, surname).joinToString(" ")
}

enum class Sex { Male, Female, Unknown }
