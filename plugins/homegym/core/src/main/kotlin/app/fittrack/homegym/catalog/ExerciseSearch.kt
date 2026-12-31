package app.fittrack.homegym.catalog

import app.fittrack.plugin.tr
import java.text.Normalizer

/**
 * Finds exercises by any mix of name, muscle and equipment words: "traps kettlebell",
 * "biceps exercises with cable machine". Accents, case and plurals don't matter, and muscles and
 * equipment are also found by the everyday names in [MuscleGroup.words] and [Equipment.words].
 */
internal class ExerciseSearch(exercises: List<Exercise>) {
    private class Entry(val exercise: Exercise, val name: String, val main: List<String>, val other: List<String>) {
        /** The name in one piece, so "pushup" finds "Push-up". */
        val joined = name.replace(" ", "")

        /** Names of several words for its muscle, equipment and [Exercise.keywords]: "lower back", "med ball". */
        val phrases = listOf(exercise.muscle.label, exercise.muscle.words, exercise.equipment.label, exercise.equipment.words)
            .flatMap { it.split(',') }.plus(exercise.keywords).map(::plain).filter { ' ' in it }
    }

    private val muscles = MuscleGroup.entries.associateWith { words("${it.label}, ${it.words}") }
    private val equipment = Equipment.entries.associateWith { words("${it.label}, ${it.words}") }
    private val filler = words(tr("exercise, exercises, workout, muscle, muscles, for, with, the, and, or, my")).toSet()

    private val entries = exercises.map { e ->
        Entry(
            e, plain(e.name),
            main = muscles.getValue(e.muscle) + equipment.getValue(e.equipment) + e.keywords.flatMap(::words),
            other = e.secondary.flatMap(muscles::getValue),
        )
    }

    /**
     * Main muscle and equipment first, then names, then exercises that only help the muscle. Words
     * that are one name together ("lower back") come before the same words apart ("lower body, back").
     */
    fun find(query: String): List<Exercise> {
        val all = words(query)
        val asked = all.filter { it !in filler }.ifEmpty { all }
        if (asked.isEmpty()) return entries.map { it.exercise }
        val phrase = asked.joinToString(" ").takeIf { asked.size > 1 }
        return entries.mapNotNull { e ->
            val rank = if (phrase != null && e.phrases.any { it.startsWith(phrase) }) -1 else asked.maxOf { rank(it, e) }
            if (rank < NONE) rank to e.exercise else null
        }.sortedBy { it.first }.map { it.second }
    }

    private fun rank(word: String, e: Entry): Int = when {
        matches(word, e.main) -> 0
        word in e.name || word in e.joined -> 1
        matches(word, e.other) -> 2
        // "kettlebells", "Kurzhanteln"
        word.length > 4 && word.last() in "sn" -> rank(word.dropLast(1), e)
        else -> NONE
    }

    /**
     * Short words must start a term ("ab" is not in "cable"); longer ones may be a later part
     * ("hantel" in "kurzhantel", but not "traps" in "straps").
     */
    private fun matches(word: String, terms: List<String>) =
        terms.any { it.startsWith(word) || (word.length >= 4 && it.indexOf(word) >= 3) }

    companion object {
        private const val NONE = 3
        private val marks = Regex("\\p{M}+")
        private val gaps = Regex("[^\\p{L}\\p{N}]+")

        /** Lower case without accents, words separated by one space. */
        fun plain(text: String): String =
            Normalizer.normalize(text.lowercase(), Normalizer.Form.NFD).replace(marks, "").replace(gaps, " ").trim()

        fun words(text: String): List<String> = plain(text).split(' ').filter { it.isNotEmpty() }.distinct()
    }
}
