package it.csanfilippo.stirpe.model

/**
 * The date of an event as genealogical records state it: often partial, approximate or bounded,
 * sometimes only a phrase.
 */
sealed interface GenealogicalDate {

    /**
     * The date to sort this one by, or `null` if it has none (a [Phrase]). Bounded and approximate
     * dates sort by the date they name; [Between] sorts by its earliest date.
     */
    val sortDate: PartialDate?

    /** A date with no qualifier, at whatever precision is known: `12 MAR 1901`, `MAR 1901`, `1901`. */
    data class Simple(val date: PartialDate) : GenealogicalDate {
        override val sortDate: PartialDate get() = date
    }

    /** A date that is not certain: about, calculated or estimated. */
    data class Approximate(
        val date: PartialDate,
        val approximation: Approximation = Approximation.About,
    ) : GenealogicalDate {
        override val sortDate: PartialDate get() = date
    }

    /** Some time before [date]. */
    data class Before(val date: PartialDate) : GenealogicalDate {
        override val sortDate: PartialDate get() = date
    }

    /** Some time after [date]. */
    data class After(val date: PartialDate) : GenealogicalDate {
        override val sortDate: PartialDate get() = date
    }

    /** Some time between [earliest] and [latest], both included. */
    data class Between(val earliest: PartialDate, val latest: PartialDate) : GenealogicalDate {
        init {
            require(earliest.firstDay <= latest.lastDay) { "$earliest is after $latest" }
        }

        override val sortDate: PartialDate get() = earliest
    }

    /** A date that only a phrase describes, kept verbatim: "during the war", "Easter 1890". */
    data class Phrase(val text: String) : GenealogicalDate {
        init {
            require(text.isNotBlank()) { "A date phrase can't be blank" }
        }

        override val sortDate: PartialDate? get() = null
    }
}

/** How a [GenealogicalDate.Approximate] date was arrived at. */
enum class Approximation {
    /** The date is near the stated one. */
    About,

    /** The date was computed from other data, such as an age at death. */
    Calculated,

    /** The date was estimated from the surrounding evidence. */
    Estimated,
}
