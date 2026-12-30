package expo.modules.cleanslate

/** The apps Clean Slate can collect messages and calls from. */
enum class CommApp(
  val id: String,
  val label: String,
  val packages: List<String>,
  val canMessage: Boolean = true,
  val canCall: Boolean = true
) {
  PHONE(
    "phone", "Phone",
    listOf(
      "com.google.android.dialer", "com.samsung.android.dialer", "com.samsung.android.incallui",
      "com.android.dialer", "com.android.incallui", "com.android.server.telecom"
    ),
    canMessage = false
  ),
  SMS(
    "sms", "Messages",
    listOf("com.google.android.apps.messaging", "com.samsung.android.messaging", "com.android.mms"),
    canCall = false
  ),
  WHATSAPP("whatsapp", "WhatsApp", listOf("com.whatsapp", "com.whatsapp.w4b")),
  DISCORD("discord", "Discord", listOf("com.discord")),
  SNAPCHAT("snapchat", "Snapchat", listOf("com.snapchat.android")),
  MESSENGER("messenger", "Messenger", listOf("com.facebook.orca")),
  INSTAGRAM("instagram", "Instagram", listOf("com.instagram.android"), canCall = false);

  companion object {
    fun byId(id: String): CommApp? = entries.firstOrNull { it.id == id }
  }
}

object ContactNames {
  private val COUNT_SUFFIX = Regex("\\s*\\(\\d+\\s+(new\\s+)?messages?\\)\\s*:?$", RegexOption.IGNORE_CASE)

  /** Removes the "(3 messages)" some apps add to the sender's name. */
  fun clean(raw: String): String = raw.trim().replace(COUNT_SUFFIX, "").trim()

  /** The same person in two apps shares a key when their display names match. */
  fun key(name: String): String = clean(name).lowercase().replace(Regex("\\s+"), " ")
}
