package com.gesturefx.app.math

/**
 * Sliding-window Temporal Majority Voter with cooldown debounce for discrete gestures.
 * Prevents lighting flicker or 1-frame inference noise from misfiring triggers.
 */
class TemporalMajorityVoter<T>(
    private val windowSize: Int = 5,
    private val minVotes: Int = 3,
    private val cooldownMs: Long = 400L,
    private val neutralValue: T
) {
    private val history = ArrayDeque<T>(windowSize)
    private var lastConfirmed: T = neutralValue
    private var lastFireMs: Long = -cooldownMs

    init {
        require(windowSize >= 1) { "windowSize must be >= 1" }
        require(minVotes in 1..windowSize) { "minVotes must be in 1..windowSize" }
    }

    /**
     * Feeds a new prediction [sample] at [timestampMs].
     * Returns the newly fired non-neutral value ONLY when it reaches majority and cooldown elapsed;
     * otherwise returns null.
     */
    fun pushAndTrigger(sample: T, timestampMs: Long): T? {
        if (history.size >= windowSize) {
            history.removeFirst()
        }
        history.addLast(sample)

        val winner = majority()
        if (winner == null || winner == neutralValue) {
            lastConfirmed = neutralValue
            return null
        }

        val changedFromPrevious = winner != lastConfirmed
        val cooldownElapsed = (timestampMs - lastFireMs) >= cooldownMs
        if (changedFromPrevious && sample == winner) {
            if (cooldownElapsed) {
                lastConfirmed = winner
                lastFireMs = timestampMs
                return winner
            } else {
                // Suppress repeated firing for the same held gesture once cooldown expires.
                lastConfirmed = winner
            }
        }
        return null
    }

    /**
     * Returns the current majority label regardless of trigger debounce.
     */
    fun majority(): T? {
        if (history.isEmpty()) return null
        val counts = HashMap<T, Int>()
        var bestValue: T? = null
        var bestCount = 0
        for (item in history) {
            val count = (counts[item] ?: 0) + 1
            counts[item] = count
            if (count > bestCount) {
                bestCount = count
                bestValue = item
            }
        }
        return if (bestCount >= minVotes) bestValue else null
    }

    fun reset() {
        history.clear()
        lastConfirmed = neutralValue
    }
}
