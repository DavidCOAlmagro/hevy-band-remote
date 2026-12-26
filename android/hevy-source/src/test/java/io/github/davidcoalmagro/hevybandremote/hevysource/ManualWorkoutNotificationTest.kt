package io.github.davidcoalmagro.hevybandremote.hevysource

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ManualWorkoutNotificationTest {
    @Test
    fun recognisesTheObservedSetFormatsAndOnlyTheCompleteAction() {
        for (fixture in listOf("weighted-set", "timed-set", "bodyweight-set")) {
            val reading = checkNotNull(fixtureWorkout(fixture))
            assertEquals(setOf(ManualHevyAction.COMPLETE_SET), reading.target.actions)
            assertNull(reading.remainingSeconds)
        }
    }

    @Test
    fun recognisesRestFromTheExpandedViewAndAllThreeActions() {
        val reading = checkNotNull(fixtureWorkout("weighted-rest"))
        assertEquals(
            setOf(ManualHevyAction.SKIP_REST, ManualHevyAction.SUBTRACT_REST, ManualHevyAction.ADD_REST),
            reading.target.actions,
        )
        assertEquals("Siguiente: Serie 3 de 8 (77 kg x 13 reps)", reading.target.setDescription)
        assertEquals(154, reading.remainingSeconds)
    }

    @Test
    fun recognisesTheTextsSeenOnThePhone() {
        val set = fixture("weighted-set")
        checkNotNull(set.expanded).findView("set_info_text").put("text", "Serie 5/5 - 22.5 kg x 7 reps")
        assertEquals(5, readWorkout("test", set.actions, set.expanded, 0)?.target?.setNumber)

        for (text in listOf("Siguiente: Serie 3 de 3 (5 reps)", "Siguiente: Serie 3 de 3 (22.5 kg x 7 reps)")) {
            val rest = fixture("weighted-rest")
            checkNotNull(rest.expanded).findView("set_info_text").put("text", text)
            val target = readWorkout("test", rest.actions, rest.expanded, 0)?.target
            assertEquals(text, 3, target?.setNumber)
            assertEquals(text, true, target?.resting)
        }
    }

    @Test
    fun rejectsUnsupportedFixturePhases() {
        for (fixture in listOf("no-values", "add-exercise", "workout-published", "alarm-removed")) {
            assertNull(fixture, fixtureWorkout(fixture))
        }
    }

    @Test
    fun checksEveryActionIncludingItsTitleTypeAndAuthentication() {
        val rest = fixture("weighted-rest")
        val actions = checkNotNull(rest.actions)
        val extraAction = actions.first()?.copy(title = "Otra acción")
        val invalidActions = listOf(
            actions.drop(1),
            actions + extraAction,
            actions + actions.first(),
            listOf(null) + actions.drop(1),
            listOf(actions.first()?.copy(pendingIntentType = null)) + actions.drop(1),
            listOf(actions.first()?.copy(pendingIntentType = "activity")) + actions.drop(1),
            listOf(actions.first()?.copy(isAuthenticationRequired = true)) + actions.drop(1),
            listOf(actions.first()?.copy(title = "Skip")) + actions.drop(1),
            fixture("weighted-set").actions,
        )
        invalidActions.forEach { assertNull(readWorkout("test", it, rest.expanded, 0)) }
        assertEquals(fixtureWorkout("weighted-rest"), readWorkout("test", actions.reversed(), rest.expanded, 0))
    }

    @Test
    fun rejectsAnUnreadableAmbiguousOrContradictoryExpandedTree() {
        val changes: List<(JSONObject) -> Unit> = listOf(
            { it.put("truncated", true) },
            { it.getJSONObject("root").put("visibility", 8) },
            { it.getJSONObject("root").put("diagnostic", JSONObject()) },
            { it.findView("timer_section").put("visibility", 8) },
            { it.findView("rest_timer_text").put("text", "Descanso 2:99") },
            { it.findView("rest_timer_text").put("text", "Descanso 0:00") },
            { it.findView("exercise_title").put("text", " ") },
            { it.findView("set_info_text").put("text", "Siguiente: Serie 9 de 8 (77 kg x 13 reps)") },
            { it.findView("set_info_text").put("text", "Siguiente: Serie 1 de 8 (77 lb x 13 reps)") },
            { it.getJSONObject("root").getJSONArray("children").put(it.findView("exercise_title")) },
        )
        for (change in changes) {
            val rest = fixture("weighted-rest")
            val expanded = checkNotNull(rest.expanded)
            change(expanded)
            assertNull(readWorkout("test", rest.actions, expanded, 0))
        }
        val set = fixture("weighted-set")
        checkNotNull(set.expanded).findView("timer_section").put("visibility", 0)
        assertNull(readWorkout("test", set.actions, set.expanded, 0))
        assertNull(readWorkout("test", set.actions, null, 0))
    }

    private fun JSONObject.findView(field: String): JSONObject = checkNotNull(getJSONObject("root").findNode(field))

    private fun JSONObject.findNode(field: String): JSONObject? {
        if (optString("idName") == "ongoing_notification_expanded_$field") return this
        val children = optJSONArray("children") ?: return null
        return (0 until children.length()).firstNotNullOfOrNull { children.getJSONObject(it).findNode(field) }
    }
}

internal fun fixtureWorkout(name: String): WorkoutReading? = fixture(name).let {
    readWorkout("test", it.actions, it.expanded, 0)
}

internal data class WorkoutFixture(val actions: List<CapturedAction?>?, val expanded: JSONObject?)

internal fun fixture(name: String): WorkoutFixture {
    val resource = checkNotNull(ManualWorkoutNotificationTest::class.java.getResourceAsStream("/poc1/$name.json"))
    val json = resource.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
    val actions = json.optJSONArray("actions")?.let { list ->
        List(list.length()) { index ->
            val action = list.getJSONObject(index)
            CapturedAction(action.getString("title"), action.getBoolean("isAuthenticationRequired"), action.getString("pendingIntentType"))
        }
    }
    return WorkoutFixture(actions, json.optJSONObject("remoteViews")?.optJSONObject("bigContentView"))
}
