package it.csanfilippo.stirpe.layout

import it.csanfilippo.stirpe.model.FamilyTree
import kotlin.random.Random

/**
 * A family tree of about [individuals] people over several generations, the same for the same
 * [seed]: founding couples; children who marry spouses from outside, some of whom bring their
 * parents and a sibling, or now and then a cousin or someone of the generation before (an uncle,
 * say); second and third marriages after a divorce, the former spouse sometimes remarrying too,
 * even to the person's parent;
 * parents with no known partner; a few adopted children; and a new founding couple whenever a
 * line dies out.
 */
internal fun randomTree(individuals: Int, seed: Int, founders: Int = maxOf(1, individuals / 100)): FamilyTree {
    val random = Random(seed)

    class Person(val id: Int, val male: Boolean, val born: Int) {
        var parents = -1
        var married = false
    }

    val people = mutableListOf<Person>()
    val spouses = mutableListOf<List<Person>>()
    val children = mutableListOf<MutableList<Person>>()
    val adopted = mutableSetOf<Int>()
    val married = mutableListOf<Int>()
    val divorced = mutableMapOf<Int, Int>()

    fun person(male: Boolean, born: Int) = Person(people.size + 1, male, born).also { people += it }
    fun family(couple: List<Person>, year: Int): Int {
        spouses += couple
        children += mutableListOf<Person>()
        married += year
        couple.forEach { it.married = true }
        return spouses.size - 1
    }
    fun child(family: Int, child: Person) {
        children[family] += child
        child.parents = family
    }

    fun founders(count: Int) = List(count) { family(listOf(person(true, 1700), person(false, 1702)), 1725) }
    var couples = founders(founders)
    var previous = emptyList<Person>()
    while (people.size < individuals) {
        val generation = mutableListOf<Person>()
        for (couple in couples) {
            repeat(random.nextInt(0, 6)) {
                if (people.size >= individuals) return@repeat
                val child = person(random.nextBoolean(), married[couple] + 1 + random.nextInt(15))
                child(couple, child)
                if (random.nextDouble() < 0.03) adopted += child.id
                generation += child
            }
        }
        if (generation.isEmpty()) {
            couples = founders(1)
            continue
        }
        val next = mutableListOf<Int>()
        for (person in generation.shuffled(random)) {
            if (person.married || random.nextDouble() < 0.3 || people.size >= individuals) continue
            if (random.nextDouble() < 0.04) {
                next += family(listOf(person), person.born + 22)
                continue
            }
            val relative = when (random.nextDouble()) {
                in 0.0..<0.05 -> generation.firstOrNull { it.male != person.male && !it.married && it.parents != person.parents }
                in 0.05..<0.08 -> previous.firstOrNull { it.male != person.male && !it.married }
                else -> null
            }
            val spouse = relative ?: person(!person.male, person.born + random.nextInt(-5, 6)).also { spouse ->
                if (random.nextDouble() < 0.2 && people.size + 3 < individuals) {
                    val parents = family(listOf(person(true, spouse.born - 30), person(false, spouse.born - 28)), spouse.born - 5)
                    child(parents, spouse)
                    if (random.nextBoolean()) child(parents, person(random.nextBoolean(), spouse.born + 2))
                }
            }
            val first = family(listOf(person, spouse), person.born + 25)
            next += first
            if (random.nextDouble() < 0.1 && people.size < individuals) {
                divorced[first] = person.born + 30
                if (relative == null && random.nextBoolean()) {
                    // Now and then the former spouse marries the person's parent, which puts parent
                    // and child in one block of spouses and so in a loop.
                    val parent = spouses.getOrNull(person.parents)?.firstOrNull { it.male != spouse.male }
                    val partner = if (parent != null && random.nextDouble() < 0.25) parent else person(person.male, spouse.born)
                    next += family(listOf(spouse, partner), spouse.born + 32)
                }
                val second = family(listOf(person, person(!person.male, person.born + 3)), person.born + 32)
                next += second
                if (random.nextDouble() < 0.3 && people.size < individuals) {
                    divorced[second] = person.born + 40
                    next += family(listOf(person, person(!person.male, person.born + 10)), person.born + 42)
                }
            }
        }
        previous = generation
        couples = next
    }

    return sketch {
        for (person in people) {
            val name = "Given${person.id} Surname${person.id % 300}"
            if (person.male) man("I${person.id}", name, born = person.born) else woman("I${person.id}", name, born = person.born)
        }
        for (index in spouses.indices) {
            val members = children[index].map { "I${it.id}" }
            family(
                "F${index + 1}",
                *spouses[index].sortedBy { !it.male }.map { "I${it.id}" }.toTypedArray(),
                children = members,
                adopted = members.filterTo(mutableSetOf()) { it.drop(1).toInt() in adopted },
                married = married[index].takeIf { spouses[index].size == 2 },
                divorced = divorced[index],
            )
        }
    }
}
