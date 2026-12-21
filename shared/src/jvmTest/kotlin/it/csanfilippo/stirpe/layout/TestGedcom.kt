package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.Sex

/** [tree] as a GEDCOM file with the same xrefs, for tests that need a large file to read. */
internal fun gedcomOf(tree: FamilyTree): ByteArray = buildString {
    fun year(event: Event?) = (event?.date as? GenealogicalDate.Simple)?.date?.year
    append("0 HEAD\n1 GEDC\n2 VERS 5.5.1\n1 CHAR UTF-8\n")
    for (individual in tree.individuals) {
        append("0 @${individual.xref.value}@ INDI\n")
        // Only the parts of the name there are: a missing surname is no surname, not "null".
        val name = listOfNotNull(individual.name.given, individual.name.surname?.let { "/$it/" }).joinToString(" ")
        if (name.isNotEmpty()) append("1 NAME $name\n")
        val sex = when (individual.sex) {
            Sex.Male -> "M"
            Sex.Female -> "F"
            Sex.Unknown -> "U"
        }
        append("1 SEX $sex\n")
        year(individual.birth)?.let { append("1 BIRT\n2 DATE $it\n") }
        year(individual.death)?.let { append("1 DEAT\n2 DATE $it\n") }
        for (family in tree.familiesAsChild(individual.xref)) {
            append("1 FAMC @${family.xref.value}@\n")
            if (family.children.first { it.individual == individual.xref }.pedigree == Pedigree.Adopted) append("2 PEDI adopted\n")
        }
    }
    for (family in tree.families) {
        append("0 @${family.xref.value}@ FAM\n")
        for (spouse in family.spouses) {
            append(if (tree.individual(spouse)!!.sex == Sex.Male) "1 HUSB" else "1 WIFE").append(" @${spouse.value}@\n")
        }
        for (child in family.children) append("1 CHIL @${child.individual.value}@\n")
        year(family.marriage)?.let { append("1 MARR\n2 DATE $it\n") }
        year(family.divorce)?.let { append("1 DIV\n2 DATE $it\n") }
    }
    append("0 TRLR\n")
}.encodeToByteArray()
