package it.matcive.haframe

import it.matcive.haframe.GestureCore.Result
import org.junit.Assert.assertEquals
import org.junit.Test

/** Gesti con i disturbi tipici di un alimentatore non collegato a terra (coordinate in px, tempi in ms). */
class GestureCoreTest {

    private fun core() = GestureCore(tolerance = 66f, swipeMin = 180f, longMs = 800, bounceMs = 200)

    /** Esegue gli eventi e raccoglie i risultati, chiamando poll ogni 10 ms come farebbe il timer. */
    private fun run(g: GestureCore, until: Long, events: Map<Long, (GestureCore, Long) -> Result?>): List<Result> {
        val out = mutableListOf<Result>()
        for (t in 0..until step 10) {
            g.poll(t).takeIf { it != Result.NONE }?.let { out += it }
            events[t]?.invoke(g, t)?.takeIf { it != Result.NONE }?.let { out += it }
        }
        return out
    }

    private fun down(x: Float = 400f, y: Float = 400f) = { g: GestureCore, t: Long -> g.down(x, y, t) }
    private fun move(x: Float, y: Float = 400f) = { g: GestureCore, _: Long -> g.move(x, y); null }
    private fun up(x: Float = 400f, y: Float = 400f) = { g: GestureCore, t: Long -> g.up(x, y, t); null }

    @Test fun cleanTapAndLongPress() {
        assertEquals(listOf(Result.TAP), run(core(), 600, mapOf(0L to down(), 100L to up())))
        assertEquals(listOf(Result.LONG_PRESS), run(core(), 1500, mapOf(0L to down(), 1200L to up())))
    }

    @Test fun longPressSurvivesBounces() {
        // Il dito resta appoggiato ma il touchscreen segnala due brevi sollevamenti.
        val events = mapOf(0L to down(), 300L to up(), 350L to down(410f), 600L to up(), 640L to down(395f), 1300L to up())
        val g = core()
        assertEquals(listOf(Result.LONG_PRESS), run(g, 1700, events))
        assertEquals(2, g.bounces)
    }

    @Test fun longPressSurvivesIsolatedSpikes() {
        val events = mutableMapOf<Long, (GestureCore, Long) -> Result?>(0L to down(), 1100L to up())
        for (t in 20L..1000L step 20) events[t] = move(if (t % 200 == 0L) 900f else 400f + (t % 60) - 30)
        val g = core()
        assertEquals(listOf(Result.LONG_PRESS), run(g, 1500, events))
        assertEquals(5, g.spikes)
    }

    @Test fun realMovementCancelsLongPress() {
        val events = mapOf(0L to down(), 100L to move(500f), 110L to move(520f), 120L to move(540f), 1200L to up(540f))
        assertEquals(listOf(Result.IGNORED), run(core(), 1600, events))
    }

    @Test fun twoSeparateTaps() {
        // Due tocchi lontani tra loro non vengono uniti anche se ravvicinati nel tempo.
        val events = mapOf(0L to down(), 80L to up(), 150L to down(800f, 800f), 230L to up(800f, 800f))
        assertEquals(listOf(Result.TAP, Result.TAP), run(core(), 700, events))
    }

    @Test fun swipes() {
        val left = mapOf(0L to down(), 50L to move(300f), 60L to move(250f), 70L to move(150f), 100L to up(100f))
        assertEquals(listOf(Result.SWIPE_LEFT), run(core(), 500, left))
        val right = mapOf(0L to down(), 50L to move(500f), 60L to move(600f), 70L to move(650f), 100L to up(700f))
        assertEquals(listOf(Result.SWIPE_RIGHT), run(core(), 500, right))
    }

    /** Valori predefiniti: il touchscreen perde il dito anche per 400 ms e lo ritrova spostato di ~1 cm. */
    @Test fun longPressSurvivesLongGapsWithDefaults() {
        val g = GestureCore(tolerance = 90f, swipeMin = 180f, longMs = 800)
        val events = mapOf(0L to down(), 250L to up(), 650L to down(520f), 700L to up(520f), 1000L to down(470f), 1600L to up())
        assertEquals(listOf(Result.LONG_PRESS), run(g, 2200, events))
        assertEquals(2, g.bounces)
        assertEquals(400, g.maxGapMs)
    }

    @Test fun repeatedTapsInSamePlaceBecomeLongPress() {
        val g = GestureCore(tolerance = 90f, swipeMin = 180f, longMs = 800)
        val events = mapOf(0L to down(), 100L to up(), 300L to down(), 400L to up(), 600L to down(), 700L to up(),
            900L to down(), 950L to up())
        assertEquals(listOf(Result.LONG_PRESS), run(g, 1600, events))
    }

    @Test fun singleTapStillTapAndReportsDuration() {
        val g = GestureCore(tolerance = 90f, swipeMin = 180f, longMs = 800)
        assertEquals(listOf(Result.TAP), run(g, 1000, mapOf(0L to down(), 120L to up())))
        assertEquals(120, g.durationMs)
    }

    @Test fun cancelDropsGesture() {
        val events = mapOf(0L to down(), 100L to { g: GestureCore, _: Long -> g.cancel(); null })
        assertEquals(emptyList<Result>(), run(core(), 1200, events))
    }
}
