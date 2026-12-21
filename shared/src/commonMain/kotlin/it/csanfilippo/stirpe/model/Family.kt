package it.csanfilippo.stirpe.model

/**
 * A family: up to two spouses, their children, and the events of the couple.
 *
 * Spouses have no gender roles and are kept in the order given. A family needs at least one member,
 * either a spouse or a child: a family with one spouse records a partner who is not known; a family
 * with no spouses groups children whose parents are not known.
 *
 * Each kind of family event is held at most once.
 */
data class Family(
    val xref: FamilyXref,
    val spouses: List<IndividualXref> = emptyList(),
    val children: List<Child> = emptyList(),
    val engagement: Event? = null,
    val marriage: Event? = null,
    val separation: Event? = null,
    val divorce: Event? = null,
    val annulment: Event? = null,
) {
    init {
        require(spouses.size <= 2) { "Family $xref has more than two spouses: $spouses" }
        require(spouses.toSet().size == spouses.size) { "Family $xref lists a spouse twice: $spouses" }
        val childXrefs = children.map { it.individual }
        require(childXrefs.toSet().size == childXrefs.size) { "Family $xref lists a child twice: $childXrefs" }
        require(spouses.none { it in childXrefs }) { "In family $xref an individual is both spouse and child" }
        require(spouses.isNotEmpty() || children.isNotEmpty()) { "Family $xref has no spouses and no children" }
    }

    /** Spouses and children, in that order. */
    val members: List<IndividualXref>
        get() = spouses + children.map { it.individual }

    /** Whether any family event is recorded. */
    val hasEvents: Boolean
        get() = listOf(engagement, marriage, separation, divorce, annulment).any { it != null }

    /**
     * The state of the couple, from its events. When several apply, the later stage wins:
     * annulled, then divorced, then separated, then married, then engaged.
     */
    val status: CoupleStatus
        get() = when {
            annulment != null -> CoupleStatus.Annulled
            divorce != null -> CoupleStatus.Divorced
            separation != null -> CoupleStatus.Separated
            marriage != null -> CoupleStatus.Married
            engagement != null -> CoupleStatus.Engaged
            else -> CoupleStatus.Partners
        }
}

/** A child of a [Family], and how the child belongs to it. */
data class Child(
    val individual: IndividualXref,
    val pedigree: Pedigree = Pedigree.Birth,
)

/** How a child belongs to a family. */
enum class Pedigree { Birth, Adopted, Foster }

/** The state of a couple, derived from the events of its [Family]. */
enum class CoupleStatus {
    /**
     * No engagement, marriage, separation, divorce or annulment is recorded: unmarried partners,
     * or a marriage no one has recorded.
     */
    Partners,
    Engaged,
    Married,
    Separated,
    Divorced,
    Annulled,
}
