package expo.modules.cleanslate

object Bedtime {
  /** All values are minutes after midnight. Handles ranges that cross midnight. */
  fun contains(nowMinute: Int, startMinute: Int, endMinute: Int): Boolean = when {
    startMinute == endMinute -> false
    startMinute < endMinute -> nowMinute in startMinute until endMinute
    else -> nowMinute >= startMinute || nowMinute < endMinute
  }
}
