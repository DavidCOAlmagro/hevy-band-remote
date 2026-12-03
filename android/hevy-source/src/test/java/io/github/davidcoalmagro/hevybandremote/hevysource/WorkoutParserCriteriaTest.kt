package io.github.davidcoalmagro.hevybandremote.hevysource

import java.util.Random
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// Criterios de aceptación de #36: cada fixture da el estado esperado y una entrada
// cualquiera nunca lanza una excepción (devuelve null = estado seguro).
class WorkoutParserCriteriaTest {
    private data class Expected(
        val exercise: String,
        val description: String,
        val number: Int,
        val total: Int,
        val resting: Boolean,
        val remainingSeconds: Int?,
    )

    @Test
    fun everyFixtureGivesTheExpectedState() {
        val expected = mapOf(
            "weighted-set" to Expected("Ejercicio ficticio A", "Serie 2/8 - 77 kg x 13 reps", 2, 8, false, null),
            "timed-set" to Expected("Ejercicio ficticio B", "Serie 1/7 - 00:37", 1, 7, false, null),
            "bodyweight-set" to Expected("Ejercicio ficticio C", "Serie 4/9 - 17 reps", 4, 9, false, null),
            "weighted-rest" to Expected(
                "Ejercicio ficticio A", "Siguiente: Serie 3 de 8 (77 kg x 13 reps)", 3, 8, true, 154,
            ),
        )
        for ((name, want) in expected) {
            val reading = checkNotNull(fixtureWorkout(name)) { name }
            val target = reading.target
            assertEquals(name, want.exercise, target.exercise)
            assertEquals(name, want.description, target.setDescription)
            assertEquals(name, want.number, target.setNumber)
            assertEquals(name, want.total, target.setTotal)
            assertEquals(name, want.resting, target.resting)
            assertEquals(name, want.remainingSeconds, reading.remainingSeconds)
        }
        // Los demás fixtures (sin valores, añadir ejercicio, publicado, alarma) son estado seguro.
        for (name in listOf("no-values", "add-exercise", "workout-published", "alarm-removed")) {
            assertNull(name, fixtureWorkout(name))
        }
    }

    @Test
    fun randomMutationsOfRealFixturesNeverThrow() {
        val random = Random(36)
        var accepted = 0
        repeat(3000) {
            val name = FIXTURES[random.nextInt(FIXTURES.size)]
            val source = fixture(name)
            val expanded = source.expanded?.let { JSONObject(it.toString()) }
            if (expanded != null && random.nextInt(10) > 0) mutate(expanded, random, 1 + random.nextInt(3))
            val actions = mutateActions(source.actions, random)
            // Si lanzara cualquier excepción, la prueba falla aquí.
            if (readWorkout("fuzz", actions, expanded, random.nextLong()) != null) accepted++
        }
        // Una parte de las mutaciones es inofensiva, así que algunas siguen siendo válidas.
        assertTrue(accepted > 0)
    }

    @Test
    fun completelyRandomTreesNeverThrow() {
        val random = Random(37)
        repeat(3000) {
            val tree = randomValue(random, 0) as? JSONObject
            val actions = List(random.nextInt(5)) {
                CapturedAction(randomText(random), random.nextBoolean(), if (random.nextBoolean()) "broadcast" else randomText(random))
            }
            val reading = readWorkout("fuzz", actions, tree, 0)
            assertTrue(reading == null || reading.target.setTotal >= reading.target.setNumber)
        }
    }

    @Test
    fun hugeNumbersAndLookalikeTextsAreRejectedWithoutOverflow() {
        val rest = fixture("weighted-rest")
        val texts = listOf(
            "Descanso 99999999999:00", "Descanso 35791394:07", "Descanso -1:00", "Descanso ٢:٣٤",
            "Descanso 2:34 ", "descanso 2:34", "Descanso 2:3", "Descanso 2:345",
        )
        for (text in texts) {
            val expanded = JSONObject(checkNotNull(rest.expanded).toString())
            expanded.findText("rest_timer_text").put("text", text)
            assertNull(text, readWorkout("t", rest.actions, expanded, 0))
        }
        val sets = listOf(
            "Siguiente: Serie 99999999999 de 99999999999 (77 kg x 13 reps)",
            "Siguiente: Serie 0 de 8 (77 kg x 13 reps)",
            "Siguiente: Serie 3 de 8 (77 kg x 13 reps) extra",
            "Siguiente: Serie 3 de 8 (77.5 kg x 13 reps)",
        )
        for (text in sets) {
            val expanded = JSONObject(checkNotNull(rest.expanded).toString())
            expanded.findText("set_info_text").put("text", text)
            assertNull(text, readWorkout("t", rest.actions, expanded, 0))
        }
    }

    @Test
    fun missingExpandedViewIsUnknownFormatNotACrash() {
        val set = fixture("weighted-set")
        assertNull(readWorkout("t", set.actions, null, 0))
        assertNull(readWorkout("t", null, set.expanded, 0))
        assertNull(readWorkout("t", emptyList(), set.expanded, 0))
        assertFalse(set.actions.isNullOrEmpty())
    }

    private fun JSONObject.findText(field: String): JSONObject = checkNotNull(getJSONObject("root").find(field))

    private fun JSONObject.find(field: String): JSONObject? {
        if (optString("idName") == "ongoing_notification_expanded_$field") return this
        val children = optJSONArray("children") ?: return null
        for (i in 0 until children.length()) children.optJSONObject(i)?.find(field)?.let { return it }
        return null
    }

    private fun mutateActions(actions: List<CapturedAction?>?, random: Random): List<CapturedAction?>? {
        if (actions == null || random.nextInt(4) == 0) return actions
        val copy = actions.toMutableList()
        when (random.nextInt(5)) {
            0 -> if (copy.isNotEmpty()) copy.removeAt(random.nextInt(copy.size))
            1 -> if (copy.isNotEmpty()) copy.add(copy[random.nextInt(copy.size)])
            2 -> if (copy.isNotEmpty()) copy[random.nextInt(copy.size)] = null
            3 -> if (copy.isNotEmpty()) copy[0] = copy[0]?.copy(title = randomText(random))
            else -> copy.shuffle(random)
        }
        return copy
    }

    // Cambia al azar claves, tipos y valores de nodos del árbol.
    private fun mutate(root: JSONObject, random: Random, times: Int) {
        val nodes = mutableListOf<JSONObject>()
        fun collect(node: JSONObject) {
            nodes += node
            node.optJSONArray("children")?.let { for (i in 0 until it.length()) it.optJSONObject(i)?.let(::collect) }
        }
        collect(root)
        repeat(times) {
            val node = nodes[random.nextInt(nodes.size)]
            val key = listOf("text", "visibility", "idName", "children", "diagnostic", "truncated", "root")[random.nextInt(7)]
            when (random.nextInt(5)) {
                0 -> node.remove(key)
                1 -> node.put(key, randomValue(random, 3))
                2 -> node.put(key, JSONObject.NULL)
                3 -> if (node.has("text")) node.put("text", randomText(random))
                else -> node.put("visibility", random.nextInt(12) - 2)
            }
        }
    }

    private fun randomValue(random: Random, depth: Int): Any = when (random.nextInt(if (depth > 3) 5 else 7)) {
        0 -> random.nextInt()
        1 -> random.nextBoolean()
        2 -> randomText(random)
        3 -> JSONObject.NULL
        4 -> random.nextDouble()
        5 -> JSONArray().also { list -> repeat(random.nextInt(4)) { list.put(randomValue(random, depth + 1)) } }
        else -> JSONObject().also { obj ->
            val keys = listOf("root", "children", "idName", "text", "visibility", "truncated", "diagnostic")
            repeat(random.nextInt(5)) { obj.put(keys[random.nextInt(keys.size)], randomValue(random, depth + 1)) }
        }
    }

    private fun randomText(random: Random): String {
        val pieces = listOf(
            "Serie ", "Siguiente: ", "Descanso ", "ongoing_notification_expanded_", "exercise_title",
            "set_info_text", "rest_timer_text", "timer_section", "77 kg x 13 reps", "9999999999", "-1", "\u0000", "é", "",
        )
        return (0..random.nextInt(4)).joinToString("") { pieces[random.nextInt(pieces.size)] }
    }

    private companion object {
        val FIXTURES = listOf(
            "weighted-set", "weighted-rest", "timed-set", "bodyweight-set",
            "no-values", "add-exercise", "workout-published", "alarm-removed",
        )
    }
}
