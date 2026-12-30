package expo.modules.cleanslate

import expo.modules.cleanslate.NotificationClassifier.Kind
import expo.modules.cleanslate.NotificationClassifier.Signals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LogicTest {
  private val limit = 15 * 60_000L

  private fun scrollFor(tracker: ScrollStreakTracker, durationMs: Long, everyMs: Long, from: Long = 1): Int {
    var fired = 0
    var t = from
    while (t <= from + durationMs) {
      if (tracker.onScroll(t, limit)) fired++
      t += everyMs
    }
    return fired
  }

  @Test fun `rapid scrolling fires once at the limit`() {
    assertEquals(0, scrollFor(ScrollStreakTracker(), limit - 5_000, 3_000))
    assertEquals(1, scrollFor(ScrollStreakTracker(), limit + 5_000, 3_000))
  }

  @Test fun `slow reading never fires`() {
    assertEquals(0, scrollFor(ScrollStreakTracker(), limit * 3, 25_000))
  }

  @Test fun `swipes whose momentum runs together still count`() {
    assertEquals(1, scrollFor(ScrollStreakTracker(), limit + 1_000, 100))
  }

  @Test fun `a break restarts the streak`() {
    val tracker = ScrollStreakTracker()
    assertEquals(0, scrollFor(tracker, limit - 60_000, 3_000))
    assertEquals(0, scrollFor(tracker, limit - 60_000, 3_000, from = limit))
  }

  @Test fun `bedtime crosses midnight`() {
    val start = 23 * 60
    val end = 7 * 60
    assertTrue(Bedtime.contains(23 * 60, start, end))
    assertTrue(Bedtime.contains(0, start, end))
    assertTrue(Bedtime.contains(7 * 60 - 1, start, end))
    assertFalse(Bedtime.contains(7 * 60, start, end))
    assertFalse(Bedtime.contains(12 * 60, start, end))
    assertTrue(Bedtime.contains(60, 0, 120))
    assertFalse(Bedtime.contains(60, 60, 60))
  }

  private fun kind(
    app: String?, title: String, body: String, reply: Boolean = false,
    category: String? = null, feed: Boolean = false
  ) = NotificationClassifier.classify(Signals(app, feed, category, reply, false, title, body))

  @Test fun `people go to the inbox`() {
    assertEquals(Kind.HUMAN, kind("whatsapp", "Maya", "Dinner at 7?", reply = true))
    assertEquals(Kind.HUMAN, kind("snapchat", "Maya", "sent you a Chat"))
    assertEquals(Kind.HUMAN, kind("discord", "Sam", "what's the login for the wifi password", reply = true))
    assertEquals(Kind.HUMAN, kind("sms", "Dr Lee Clinic", "Appointment Tuesday at 9", reply = true))
  }

  @Test fun `promos and algorithms go to the digest`() {
    assertEquals(Kind.DIGEST, kind("instagram", "Instagram", "See what's trending"))
    assertEquals(Kind.DIGEST, kind("instagram", "alex", "alex posted for the first time in a while"))
    assertEquals(Kind.DIGEST, kind("snapchat", "Team Snapchat", "New lenses", reply = true))
    assertEquals(Kind.DIGEST, kind("sms", "72345", "20% off today. Reply STOP to end", reply = true))
    assertEquals(Kind.DIGEST, kind(null, "YouTube", "Recommended: ...", feed = true))
    assertEquals(Kind.DIGEST, kind(null, "Shop", "Deals", category = "promo"))
  }

  @Test fun `time critical and unrelated alerts are left alone`() {
    assertEquals(Kind.LEAVE, kind("sms", "Bank", "Your code is 482913", reply = true))
    assertEquals(Kind.LEAVE, kind("sms", "Messages", "Message not sent"))
    assertEquals(Kind.LEAVE, kind("instagram", "Instagram", "Suspicious login attempt"))
    assertEquals(Kind.LEAVE, kind(null, "Bank", "Card payment"))
  }

  @Test fun `contact names from different apps share a key`() {
    assertEquals(ContactNames.key("Maya  Chen"), ContactNames.key("maya chen (3 messages)"))
    assertEquals("Maya (work)", ContactNames.clean("Maya (work)"))
  }
}
