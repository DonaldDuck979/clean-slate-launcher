package expo.modules.cleanslate

import android.content.Context
import org.json.JSONArray

/** Settings shared by the JS screens and the Android services. */
internal class SettingsStore(context: Context) {
  private val prefs = context.applicationContext.getSharedPreferences("settings", Context.MODE_PRIVATE)

  val budgetMinutes get() = prefs.getInt("budgetMinutes", 120)
  val bedtimeEnabled get() = prefs.getBoolean("bedtimeEnabled", true)
  val bedtimeStart get() = prefs.getInt("bedtimeStart", 23 * 60)
  val bedtimeEnd get() = prefs.getInt("bedtimeEnd", 7 * 60)
  val scrollLimitMinutes get() = prefs.getInt("scrollLimitMinutes", 15)
  val blockYouTubeShorts get() = prefs.getBoolean("blockYouTubeShorts", true)
  val blockInstagram get() = prefs.getBoolean("blockInstagram", true)
  val blockFacebookReels get() = prefs.getBoolean("blockFacebookReels", true)
  val holdDigest get() = prefs.getBoolean("holdDigest", true)
  val onboardingDone get() = prefs.getBoolean("onboardingDone", false)
  val pinned: List<String>
    get() {
      val array = JSONArray(prefs.getString("pinned", "[]"))
      return List(array.length()) { array.getString(it) }
    }

  fun toMap(): Map<String, Any> = mapOf(
    "budgetMinutes" to budgetMinutes,
    "bedtimeEnabled" to bedtimeEnabled,
    "bedtimeStart" to bedtimeStart,
    "bedtimeEnd" to bedtimeEnd,
    "scrollLimitMinutes" to scrollLimitMinutes,
    "blockYouTubeShorts" to blockYouTubeShorts,
    "blockInstagram" to blockInstagram,
    "blockFacebookReels" to blockFacebookReels,
    "holdDigest" to holdDigest,
    "onboardingDone" to onboardingDone,
    "pinned" to pinned
  )

  fun update(changes: Map<String, Any?>) {
    val editor = prefs.edit()
    for ((key, value) in changes) {
      when (key) {
        "budgetMinutes" -> editor.putInt(key, value.asInt(15, 24 * 60))
        "bedtimeStart", "bedtimeEnd" -> editor.putInt(key, value.asInt(0, 24 * 60 - 1))
        "scrollLimitMinutes" -> editor.putInt(key, value.asInt(1, 240))
        "bedtimeEnabled", "blockYouTubeShorts", "blockInstagram", "blockFacebookReels",
        "holdDigest", "onboardingDone" -> editor.putBoolean(key, value as Boolean)
        "pinned" -> {
          val names = (value as List<*>).filterIsInstance<String>().distinct().take(MAX_PINNED)
          editor.putString(key, JSONArray(names).toString())
        }
        else -> throw IllegalArgumentException("Unknown setting: $key")
      }
    }
    editor.apply()
  }

  private fun Any?.asInt(min: Int, max: Int) = (this as Number).toInt().coerceIn(min, max)

  companion object {
    const val MAX_PINNED = 6
  }
}
