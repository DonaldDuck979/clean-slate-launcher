package expo.modules.cleanslate

/** Sorts notifications into people, promo/algorithm noise, and things to leave alone. */
object NotificationClassifier {
  enum class Kind {
    /** A person wrote this: goes to the People inbox. */
    HUMAN,

    /** Promotional or algorithmic: held in the Quiet Digest. */
    DIGEST,

    /** Left in the notification shade, untouched and not stored. */
    LEAVE
  }

  data class Signals(
    /** [CommApp.id], or null when the sender is not a communication app. */
    val app: String?,
    val isFeedApp: Boolean,
    val category: String?,
    val hasReply: Boolean,
    val isMessagingStyle: Boolean,
    val title: String,
    val body: String
  )

  private val ONE_TIME_CODE = Regex(
    "\\b(code|otp|passcode|pin|2fa|verification|verify)\\b.*\\b\\d{4,8}\\b|\\b\\d{4,8}\\b.*\\b(code|otp|passcode|verification)\\b",
    setOf(RegexOption.IGNORE_CASE, RegexOption.DOT_MATCHES_ALL)
  )
  private val ACCOUNT_SECURITY = Regex(
    "\\b(log ?in|sign(ed)?[- ]?in|password|suspicious|security alert|new device)\\b",
    RegexOption.IGNORE_CASE
  )
  private val PROMO_TEXT = Regex(
    "\\b(unsubscribe|(reply|text|txt) stop|stop to (end|opt|cancel|quit)|promo code|\\d+% off|limited time|sale ends)\\b",
    RegexOption.IGNORE_CASE
  )
  private val APP_ITSELF = setOf(
    "snapchat", "team snapchat", "my ai", "instagram", "discord", "messenger", "facebook", "whatsapp"
  )
  private val SNAP_FROM_PERSON = Regex(
    "sent (you )?a (chat|snap|message|video|photo)|new (chat|snap|message)|replied to your",
    RegexOption.IGNORE_CASE
  )

  fun classify(s: Signals): Kind {
    val promoCategory = s.category == "promo" || s.category == "recommendation"
    if (s.app == null && !s.isFeedApp && !promoCategory) return Kind.LEAVE

    val fromPerson = s.hasReply || s.isMessagingStyle || s.category == "msg"

    // Codes and security warnings are time-critical, and codes should not be stored.
    val fromService = s.app == CommApp.SMS.id || !fromPerson
    if (fromService && ONE_TIME_CODE.containsMatchIn(s.body)) return Kind.LEAVE
    if (!fromPerson && ACCOUNT_SECURITY.containsMatchIn("${s.title} ${s.body}")) return Kind.LEAVE
    if (s.category == "missed_call") return Kind.LEAVE

    if (promoCategory || s.isFeedApp) return Kind.DIGEST
    if (s.title.trim().lowercase() in APP_ITSELF) return Kind.DIGEST
    if (s.app == CommApp.SMS.id) {
      return when {
        PROMO_TEXT.containsMatchIn(s.body) -> Kind.DIGEST
        fromPerson -> Kind.HUMAN
        // For example "Message not sent".
        else -> Kind.LEAVE
      }
    }
    if (fromPerson) return Kind.HUMAN
    if (s.app == CommApp.SNAPCHAT.id && SNAP_FROM_PERSON.containsMatchIn("${s.title} ${s.body}")) {
      return Kind.HUMAN
    }
    return Kind.DIGEST
  }
}
