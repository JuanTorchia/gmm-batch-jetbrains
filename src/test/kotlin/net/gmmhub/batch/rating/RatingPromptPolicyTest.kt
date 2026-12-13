package net.gmmhub.batch.rating

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

class RatingPromptPolicyTest {
    private val start = Instant.parse("2026-01-01T10:00:00Z")
    private val startDay = LocalDate.parse("2026-01-01")

    private fun usedOn(days: Int): RatingState {
        var state = RatingState()
        repeat(days) { state = RatingPromptPolicy.recordUse(state, start.plus(Duration.ofDays(it.toLong())), startDay.plusDays(it.toLong())) }
        return state
    }

    private fun prompts(state: RatingState, now: Instant, firstSession: Boolean = false, promptedThisSession: Boolean = false) =
        RatingPromptPolicy.shouldPrompt(state, firstSession, promptedThisSession, now)

    @Test
    fun countsEachDayOnce() {
        var state = RatingPromptPolicy.recordUse(RatingState(), start, startDay)
        state = RatingPromptPolicy.recordUse(state, start.plusSeconds(60), startDay)

        assertEquals(1, state.useDays)
        assertEquals(start, state.firstUseAt)
    }

    @Test
    fun waitsForFiveDaysOfUseAndTwoWeeks() {
        assertFalse(prompts(usedOn(5), start.plus(Duration.ofDays(13))))
        assertTrue(prompts(usedOn(5), start.plus(Duration.ofDays(14))))
        assertFalse(prompts(usedOn(4), start.plus(Duration.ofDays(30))))
        assertFalse(prompts(RatingState(), start.plus(Duration.ofDays(30))))
    }

    @Test
    fun neverInTheFirstSessionOrTwiceInOne() {
        val now = start.plus(Duration.ofDays(20))

        assertFalse(prompts(usedOn(5), now, firstSession = true))
        assertFalse(prompts(usedOn(5), now, promptedThisSession = true))
    }

    @Test
    fun laterSnoozesAndTheSecondPromptIsTheLast() {
        var now = start.plus(Duration.ofDays(20))
        var state = RatingPromptPolicy.applyAnswer(usedOn(5), RatingAnswer.LATER, now)

        assertFalse(prompts(state, now.plus(Duration.ofDays(29))))
        now = now.plus(Duration.ofDays(30))
        assertTrue(prompts(state, now))

        state = RatingPromptPolicy.applyAnswer(state, RatingAnswer.DISMISSED, now)
        assertFalse(prompts(state, now.plus(Duration.ofDays(365))))
    }

    @Test
    fun rateStarAndNeverStopAsking() {
        val now = start.plus(Duration.ofDays(20))
        for (answer in listOf(RatingAnswer.RATE, RatingAnswer.STAR, RatingAnswer.NEVER)) {
            val state = RatingPromptPolicy.applyAnswer(usedOn(5), answer, now)
            assertTrue(state.done)
            assertFalse(prompts(state, now.plus(Duration.ofDays(365))))
        }
    }
}
