package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.CoupleStatus
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual

/** The short texts of a chart: years on cards and labels under couples. */
internal object ChartText {

    /** The year of [date] as a card shows it, such as `1901`, `c. 1901` or `bef. 1901`. */
    fun year(date: GenealogicalDate?): String? = when (date) {
        null, is GenealogicalDate.Phrase -> null
        is GenealogicalDate.Simple -> "${date.date.year}"
        is GenealogicalDate.Approximate -> "c. ${date.date.year}"
        is GenealogicalDate.Before -> "bef. ${date.date.year}"
        is GenealogicalDate.After -> "aft. ${date.date.year}"
        is GenealogicalDate.Between ->
            if (date.earliest.year == date.latest.year) "${date.earliest.year}" else "${date.earliest.year}/${date.latest.year}"
    }

    /** `1901 – 1975`, `b. 1950`, `1890 – ?` (deceased, year of death unknown), `d. 1975`, or empty. */
    fun lifeSpan(individual: Individual): String {
        val born = year(individual.birth?.date)
        val died = year(individual.death?.date)
        return when {
            born != null && died != null -> "$born – $died"
            born != null && individual.isDeceased -> "$born – ?"
            born != null -> "b. $born"
            died != null -> "d. $died"
            else -> ""
        }
    }

    /** What the line between a couple says: `m. 1925`, `div. 1975`, `div.` … or nothing for partners. */
    fun coupleLabel(family: Family): String? = when (family.status) {
        CoupleStatus.Annulled -> stage("ann.", family.annulment)
        CoupleStatus.Divorced -> stage("div.", family.divorce)
        CoupleStatus.Separated -> stage("sep.", family.separation)
        CoupleStatus.Married -> year(family.marriage?.date)?.let { "m. $it" }
        CoupleStatus.Engaged -> stage("eng.", family.engagement)
        CoupleStatus.Partners -> null
    }

    private fun stage(abbreviation: String, event: Event?): String =
        year(event?.date)?.let { "$abbreviation $it" } ?: abbreviation
}
