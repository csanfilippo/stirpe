package it.csanfilippo.stirpe.model

internal fun i(value: String) = IndividualXref(value)

internal fun f(value: String) = FamilyXref(value)

internal fun person(xref: String, given: String? = null, surname: String? = null) =
    Individual(IndividualXref(xref), PersonalName(given, surname))

internal fun family(
    xref: String,
    spouses: List<String> = emptyList(),
    children: List<String> = emptyList(),
    marriage: Event? = null,
) = Family(
    xref = FamilyXref(xref),
    spouses = spouses.map(::IndividualXref),
    children = children.map { Child(IndividualXref(it)) },
    marriage = marriage,
)

internal fun year(year: Int) = GenealogicalDate.Simple(PartialDate(year))

internal fun FamilyTree.withIndividuals(vararg xrefs: String): FamilyTree =
    xrefs.fold(this) { tree, xref -> tree.addIndividual(person(xref)) }

internal fun FamilyTree.withFamilies(vararg families: Family): FamilyTree =
    families.fold(this) { tree, family -> tree.addFamily(family) }

internal fun List<Individual>.xrefValues(): List<String> = map { it.xref.value }

internal fun Set<IndividualXref>.xrefValues(): Set<String> = mapTo(mutableSetOf()) { it.value }
