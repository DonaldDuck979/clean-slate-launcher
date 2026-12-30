package expo.modules.cleanslate

import android.content.Context
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * Today's time in other apps, counted by the accessibility service while the phone is unlocked.
 * This avoids asking for Usage Access as a fifth permission.
 */
internal object ScreenTimeTally {
  private var countingSince: Long? = null

  @Synchronized
  fun setCounting(context: Context, counting: Boolean) {
    val now = System.currentTimeMillis()
    flush(context, now)
    countingSince = if (counting) now else null
  }

  @Synchronized
  fun todayMs(context: Context): Long {
    val now = System.currentTimeMillis()
    flush(context, now)
    val prefs = prefs(context)
    return if (prefs.getString("day", null) == day(now).toString()) prefs.getLong("ms", 0) else 0
  }

  private fun flush(context: Context, now: Long) {
    val since = countingSince ?: return
    countingSince = now
    val today = day(now)
    val midnight = today.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
    val added = (now - maxOf(since, midnight)).coerceAtLeast(0)
    val prefs = prefs(context)
    val stored = if (prefs.getString("day", null) == today.toString()) prefs.getLong("ms", 0) else 0
    prefs.edit().putString("day", today.toString()).putLong("ms", stored + added).apply()
  }

  private fun day(ms: Long): LocalDate =
    Instant.ofEpochMilli(ms).atZone(ZoneId.systemDefault()).toLocalDate()

  private fun prefs(context: Context) =
    context.applicationContext.getSharedPreferences("screen_time", Context.MODE_PRIVATE)
}
