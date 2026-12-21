package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.Child
import it.csanfilippo.stirpe.model.Event
import it.csanfilippo.stirpe.model.Family
import it.csanfilippo.stirpe.model.FamilyTree
import it.csanfilippo.stirpe.model.FamilyXref
import it.csanfilippo.stirpe.model.GenealogicalDate
import it.csanfilippo.stirpe.model.Individual
import it.csanfilippo.stirpe.model.IndividualXref
import it.csanfilippo.stirpe.model.PartialDate
import it.csanfilippo.stirpe.model.Pedigree
import it.csanfilippo.stirpe.model.PersonalName
import it.csanfilippo.stirpe.model.Sex

/** Builds a [FamilyTree] in a few lines, for layout tests. Individuals are named "Given Surname". */
internal class TreeSketch {
    private val individuals = LinkedHashMap<String, Individual>()
    private val families = mutableListOf<Family>()

    fun man(xref: String, name: String = xref, born: Int? = null, died: Int? = null) = person(xref, name, Sex.Male, born, died)

    fun woman(xref: String, name: String = xref, born: Int? = null, died: Int? = null) = person(xref, name, Sex.Female, born, died)

    fun person(xref: String, name: String = xref, sex: Sex = Sex.Unknown, born: Int? = null, died: Int? = null) {
        val words = name.split(' ')
        individuals[xref] = Individual(
            xref = IndividualXref(xref),
            name = PersonalName(words.dropLast(1).joinToString(" ").ifEmpty { null } ?: words.last(), words.last().takeIf { words.size > 1 }),
            sex = sex,
            birth = born?.let { Event(year(it)) },
            death = died?.let { Event(year(it)) },
        )
    }

    /** A family of [spouses] (none, one or two) with [children]; `adopted:` marks adopted children. */
    fun family(
        xref: String,
        vararg spouses: String,
        children: List<String> = emptyList(),
        adopted: Set<String> = emptySet(),
        married: Int? = null,
        divorced: Int? = null,
    ) {
        for (member in spouses.toList() + children) if (member !in individuals) person(member)
        families += Family(
            xref = FamilyXref(xref),
            spouses = spouses.map(::IndividualXref),
            children = children.map { Child(IndividualXref(it), if (it in adopted) Pedigree.Adopted else Pedigree.Birth) },
            marriage = married?.let { Event(year(it)) },
            divorce = divorced?.let { Event(year(it)) },
        )
    }

    fun build(): FamilyTree = FamilyTree.of(individuals.values, families)

    private fun year(value: Int) = GenealogicalDate.Simple(PartialDate(value))
}

internal fun sketch(build: TreeSketch.() -> Unit): FamilyTree = TreeSketch().apply(build).build()

/** The hard cases of the chart (D6), and a few ordinary ones. */
internal object TreeSketches {

    /** Two parents and their three children. */
    val nuclearFamily = sketch {
        man("dad", "Giovanni Russo", born = 1900, died = 1970)
        woman("mum", "Maria Bianchi", born = 1905)
        family("F1", "dad", "mum", children = listOf("c1", "c2", "c3"), married = 1925)
    }

    /**
     * A man divorced and remarried, with children of both marriages; his first wife remarried and
     * had another child. Half-siblings on both sides, and the man's own parents and sister.
     */
    val remarriage = sketch {
        man("p1", "Salvatore Russo", born = 1880, died = 1950)
        woman("p2", "Rosa Greco", born = 1885, died = 1960)
        man("a", "Giuseppe Russo", born = 1910, died = 1980)
        woman("s", "Anna Russo", born = 1912)
        woman("w1", "Lucia Ferraro", born = 1915)
        woman("w2", "Carla Conti", born = 1920)
        man("h2", "Paolo Marino", born = 1912)
        family("F1", "p1", "p2", children = listOf("a", "s"), married = 1908)
        family("F2", "a", "w1", children = listOf("c1", "c2"), married = 1935, divorced = 1950)
        family("F3", "a", "w2", children = listOf("c3"), married = 1955)
        family("F4", "h2", "w1", children = listOf("c4"), married = 1952)
    }

    /** One man with three wives in turn, and children with each. */
    val threeMarriages = sketch {
        man("hub", "Carlo Galli")
        family("F1", "hub", "w1", children = listOf("a1", "a2"), married = 1920)
        family("F2", "hub", "w2", children = listOf("b1"), married = 1930)
        family("F3", "hub", "w3", children = listOf("c1", "c2"), married = 1940)
    }

    /** First cousins who marry: their children have the same great-grandparents twice over. */
    val cousinMarriage = sketch {
        family("F1", "gf", "gm", children = listOf("x", "y"))
        family("F2", "x", "xs", children = listOf("k1"))
        family("F3", "ys", "y", children = listOf("k2"))
        family("F4", "k1", "k2", children = listOf("z1", "z2"))
    }

    /** A man who marries his niece: the niece's generation is one lower than his own. */
    val uncleAndNiece = sketch {
        family("F1", "gf", "gm", children = listOf("uncle", "sister"))
        family("F2", "sister", "brotherInLaw", children = listOf("niece"))
        family("F3", "uncle", "niece", children = listOf("child"))
    }

    /**
     * A marriage that cannot be in one row: B's daughter C marries D, who is the father of B's
     * husband A. A must be below D, D beside C, and C below A.
     */
    val spousesInDifferentRows = sketch {
        family("F1", "d", "e", children = listOf("a"))
        family("F2", "a", "b", children = listOf("c"))
        family("F3", "d", "c", children = listOf("x"))
    }

    /** Twelve generations, each with a sibling, and a spouse who married in with their own parents. */
    val twelveGenerations = sketch {
        person("g0a")
        person("g0b")
        for (generation in 0 until 12) {
            val spouses = if (generation % 3 == 1) {
                family("P$generation", "pp${generation}a", "pp${generation}b", children = listOf("g${generation}b"))
                listOf("g${generation}a", "g${generation}b")
            } else {
                listOf("g${generation}a", "g${generation}b")
            }
            family(
                "F$generation",
                *spouses.toTypedArray(),
                children = listOf("g${generation + 1}a", "sib$generation"),
            )
        }
    }

    /** A single parent; siblings whose parents are unknown; and an adopted child who also has birth parents. */
    val incompleteFamilies = sketch {
        family("F1", "mother", children = listOf("m1", "m2"))
        family("F2", children = listOf("orphan1", "orphan2", "orphan3"))
        family("F3", "birthFather", "birthMother", children = listOf("adoptee"))
        family("F4", "adoptiveFather", "adoptiveMother", children = listOf("adoptee", "own"), adopted = setOf("adoptee"))
    }

    /** Three trees that do not touch, and two people on their own. */
    val separateTrees = sketch {
        family("F1", "a1", "a2", children = listOf("a3", "a4"))
        family("F2", "b1", "b2", children = listOf("b3"))
        family("F3", "b3", "b4", children = listOf("b5", "b6"))
        family("F4", "c1", "c2")
        person("loner1")
        person("loner2")
    }

    /**
     * A couple who divorced and married each other again, recorded as two families, with a child
     * of each; and a childless couple who did the same.
     */
    val marriedTwice = sketch {
        man("a", "Mario Rossi", born = 1895)
        woman("b", "Anna Verdi", born = 1898)
        family("F1", "a", "b", children = listOf("c1"), married = 1920, divorced = 1930)
        family("F2", "a", "b", children = listOf("c2"), married = 1935)
        man("x", "Luigi Neri")
        woman("y", "Rita Gallo")
        family("F3", "x", "y", married = 1950, divorced = 1955)
        family("F4", "x", "y", married = 1960)
    }

    val all: Map<String, FamilyTree> = mapOf(
        "nuclearFamily" to nuclearFamily,
        "remarriage" to remarriage,
        "threeMarriages" to threeMarriages,
        "cousinMarriage" to cousinMarriage,
        "uncleAndNiece" to uncleAndNiece,
        "spousesInDifferentRows" to spousesInDifferentRows,
        "twelveGenerations" to twelveGenerations,
        "incompleteFamilies" to incompleteFamilies,
        "separateTrees" to separateTrees,
        "marriedTwice" to marriedTwice,
    )
}
