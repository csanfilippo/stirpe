package it.csanfilippo.stirpe.ui

import it.csanfilippo.stirpe.layout.ChartText
import it.csanfilippo.stirpe.model.Approximation
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.Sex

/** What the details panel says about one individual, and the relatives it links to. */
data class IndividualDetails(
    val name: String,
    val sex: String,
    /** Such as `Born` to `12 March 1901, Palermo`. */
    val facts: List<Pair<String, String>>,
    val note: String?,
    /** One entry per family the individual is a child of. */
    val parents: List<ParentsDetails>,
    /** One entry per family the individual is a spouse in, in marriage order. */
    val families: List<FamilyDetails>,
    val siblings: List<Relative>,
    val halfSiblings: List<Relative>,
) {
    companion object {
        fun of(tree: FamilyTree, xref: IndividualXref): IndividualDetails? {
            val individual = tree.individual(xref) ?: return null
            fun relative(xref: IndividualXref) = Relative.of(tree.individual(xref)!!)
            return IndividualDetails(
                name = individual.name.fullName.ifEmpty { "(no name)" },
                sex = when (individual.sex) {
                    Sex.Male -> "Male"
                    Sex.Female -> "Female"
                    Sex.Unknown -> "Sex unknown"
                },
                facts = listOfNotNull(
                    individual.birth?.let { "Born" to DetailText.event(it) },
                    individual.death?.let { "Died" to DetailText.event(it) },
                ),
                note = individual.note,
                parents = tree.familiesAsChild(xref).map { family ->
                    val pedigree = family.children.first { it.individual == xref }.pedigree
                    ParentsDetails(
                        title = when (pedigree) {
                            Pedigree.Birth -> "Parents"
                            Pedigree.Adopted -> "Adoptive parents"
                            Pedigree.Foster -> "Foster parents"
                        },
                        parents = family.spouses.map(::relative),
                    )
                },
                families = tree.familiesAsSpouse(xref).map { family ->
                    FamilyDetails(
                        spouse = family.spouses.firstOrNull { it != xref }?.let(::relative),
                        events = listOfNotNull(
                            family.engagement?.let { "Engaged" to it },
                            family.marriage?.let { "Married" to it },
                            family.separation?.let { "Separated" to it },
                            family.divorce?.let { "Divorced" to it },
                            family.annulment?.let { "Annulled" to it },
                        ).map { (what, event) -> what to DetailText.event(event) },
                        children = family.children.map { child ->
                            relative(child.individual).let {
                                when (child.pedigree) {
                                    Pedigree.Birth -> it
                                    Pedigree.Adopted -> it.copy(lifeSpan = "${it.lifeSpan}, adopted".trimStart(',', ' '))
                                    Pedigree.Foster -> it.copy(lifeSpan = "${it.lifeSpan}, foster child".trimStart(',', ' '))
                                }
                            }
                        },
                    )
                },
                siblings = tree.siblings(xref).map { Relative.of(it) },
                halfSiblings = tree.halfSiblings(xref).map { Relative.of(it) },
            )
        }
    }
}

data class ParentsDetails(val title: String, val parents: List<Relative>)

/** A family the individual is a spouse in: the other spouse, if known, what happened to the couple, and their children. */
data class FamilyDetails(
    val spouse: Relative?,
    val events: List<Pair<String, String>>,
    val children: List<Relative>,
)

/** A relative the panel links to. */
data class Relative(val xref: IndividualXref, val name: String, val lifeSpan: String) {
    companion object {
        fun of(individual: Individual) = Relative(
            individual.xref,
            individual.name.fullName.ifEmpty { "(no name)" },
            ChartText.lifeSpan(individual),
        )
    }
}

/** Dates and events written out in full, as the details panel shows them. */
internal object DetailText {
    private val MONTHS = listOf(
        "January", "February", "March", "April", "May", "June",
        "July", "August", "September", "October", "November", "December",
    )

    /** `12 March 1901, Palermo`; `date unknown` when the event has neither date nor place. */
    fun event(event: Event): String =
        listOfNotNull(event.date?.let(::date), event.place).joinToString(", ").ifEmpty { "date unknown" }

    fun date(date: GenealogicalDate): String = when (date) {
        is GenealogicalDate.Simple -> partial(date.date)
        is GenealogicalDate.Approximate -> when (date.approximation) {
            Approximation.About -> "about ${partial(date.date)}"
            Approximation.Calculated -> "calculated ${partial(date.date)}"
            Approximation.Estimated -> "estimated ${partial(date.date)}"
        }
        is GenealogicalDate.Before -> "before ${partial(date.date)}"
        is GenealogicalDate.After -> "after ${partial(date.date)}"
        is GenealogicalDate.Between -> "between ${partial(date.earliest)} and ${partial(date.latest)}"
        is GenealogicalDate.Phrase -> date.text
    }

    /** `12 March 1901`, `March 1901` or `1901`. */
    fun partial(date: PartialDate): String =
        listOfNotNull(date.day?.toString(), date.month?.let { MONTHS[it - 1] }, date.year.toString()).joinToString(" ")
}
