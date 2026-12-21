package it.csanfilippo.stirpe.model

/**
 * Something that happened, such as a birth or a marriage. Which event it is depends on where it is
 * held, for example [Individual.birth] or [Family.marriage].
 *
 * An event with neither date nor place still states that the event happened: a death with no
 * details means "deceased, date unknown".
 */
data class Event(
    val date: GenealogicalDate? = null,
    val place: String? = null,
) {
    init {
        require(place == null || place.isNotBlank()) { "A place can't be blank; use null" }
    }
}
