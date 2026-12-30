package expo.modules.cleanslate

/**
 * Decides when someone has been scrolling fast and without a break for too long.
 *
 * A streak ends after [maxGapMs] without scrolling. Pace is the number of distinct seconds per
 * minute that had any scrolling: one swipe arrives as a burst of events, and with momentum the
 * bursts run together, so neither events nor gaps between them count swipes reliably.
 */
class ScrollStreakTracker(
  private val maxGapMs: Long = 30_000,
  private val minActiveSecondsPerMinute: Double = 8.0
) {
  private var startedAt = 0L
  private var lastAt = 0L
  private var activeSeconds = 0

  /** Returns true once each time a streak reaches [limitMs] at a rapid pace. */
  fun onScroll(now: Long, limitMs: Long): Boolean {
    if (activeSeconds == 0 || now - lastAt > maxGapMs) {
      restart(now)
      return false
    }
    if (now / 1000 != lastAt / 1000) activeSeconds++
    lastAt = now

    val elapsed = now - startedAt
    if (elapsed < limitMs) return false
    val pace = activeSeconds / (elapsed / 60_000.0)
    restart(now)
    return pace >= minActiveSecondsPerMinute
  }

  fun reset() {
    activeSeconds = 0
  }

  private fun restart(now: Long) {
    startedAt = now
    lastAt = now
    activeSeconds = 1
  }
}
