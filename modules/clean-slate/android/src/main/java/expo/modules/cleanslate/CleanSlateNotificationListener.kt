package expo.modules.cleanslate

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import android.util.Log
import androidx.core.app.NotificationCompat

/** Collects messages, replies, calls and promotional noise from other apps' notifications. */
class CleanSlateNotificationListener : NotificationListenerService() {

  override fun onListenerConnected() {
    ReplyActionCache.clear()
    activeNotifications.orEmpty().forEach(::handle)
  }

  override fun onListenerDisconnected() {
    ReplyActionCache.clear()
    requestRebind(component(this))
  }

  override fun onNotificationPosted(sbn: StatusBarNotification) = handle(sbn)

  override fun onNotificationRemoved(sbn: StatusBarNotification) {
    CallSession.onNotificationRemoved(this, sbn.key)
    ReplyActionCache.removeByNotification(sbn.key)
    Bus.emit(Bus.Topic.INBOX)
  }

  private fun handle(sbn: StatusBarNotification) {
    if (sbn.packageName == packageName) return
    try {
      if (CallSession.onNotificationPosted(this, sbn)) return
      sort(sbn)
    } catch (e: RuntimeException) {
      // Another app's malformed extras must not take the listener down.
      Log.w(TAG, "Skipped a notification from ${sbn.packageName}", e)
    }
  }

  private fun sort(sbn: StatusBarNotification) {
    val notification = sbn.notification
    val summary = notification.flags and Notification.FLAG_GROUP_SUMMARY != 0
    if (summary || sbn.isOngoing) return

    val app = CommApp.forPackage(this, sbn.packageName)
    if (app == CommApp.PHONE) return

    val extras = notification.extras
    val title = ContactNames.clean(extras.text(Notification.EXTRA_TITLE))
    val body = extras.text(Notification.EXTRA_BIG_TEXT).ifBlank { extras.text(Notification.EXTRA_TEXT) }
    if (title.isBlank() && body.isBlank()) return

    val style = NotificationCompat.MessagingStyle.extractMessagingStyleFromNotification(notification)
    val replyAction = ReplyActionCache.findReplyAction(notification)
    val kind = NotificationClassifier.classify(
      NotificationClassifier.Signals(
        app = app?.id,
        isFeedApp = sbn.packageName in FEED_APPS,
        category = notification.category,
        hasReply = replyAction != null,
        isMessagingStyle = style != null,
        title = title,
        body = body
      )
    )

    when (kind) {
      NotificationClassifier.Kind.LEAVE -> Unit
      NotificationClassifier.Kind.DIGEST -> holdInDigest(sbn, title, body)
      NotificationClassifier.Kind.HUMAN -> {
        if (app == null) return
        saveConversation(sbn, app, style, replyAction, title, body)
      }
    }
  }

  private fun holdInDigest(sbn: StatusBarNotification, title: String, body: String) {
    if (!SettingsStore(this).holdDigest) return
    val label = appLabel(sbn.packageName)
    io.execute {
      InboxDatabase.get(this).addDigest(label, title, body, sbn.postTime)
      // Cleared from the shade only once it is safely stored.
      if (sbn.isClearable) mainHandler.post { runCatching { cancelNotification(sbn.key) } }
      Bus.emit(Bus.Topic.INBOX)
    }
  }

  private fun saveConversation(
    sbn: StatusBarNotification,
    app: CommApp,
    style: NotificationCompat.MessagingStyle?,
    replyAction: Notification.Action?,
    title: String,
    body: String
  ) {
    val group = style?.conversationTitle?.toString()?.takeIf { style.isGroupConversation && it.isNotBlank() }
    val self = style?.user?.name?.toString()
    val styled = style?.messages.orEmpty().filter { !it.text.isNullOrBlank() }
    val firstOther = styled.firstOrNull { it.person?.name != null && it.person?.name?.toString() != self }?.person

    val contact = ContactNames.clean(group ?: firstOther?.name?.toString() ?: title)
    if (contact.isBlank()) return
    val key = ContactNames.key(contact)

    val messages = if (styled.isNotEmpty()) {
      styled.map { message ->
        val sender = message.person?.name?.toString()
        val outgoing = sender == null || sender == self
        InboxDatabase.Message(
          app = app.id,
          sender = if (outgoing) "" else sender!!,
          body = message.text.toString(),
          outgoing = outgoing,
          timestamp = message.timestamp
        )
      }
    } else {
      if (body.isBlank()) return
      val time = sbn.notification.`when`.takeIf { it > 0 } ?: sbn.postTime
      listOf(InboxDatabase.Message(app.id, contact, body, false, time, exactTime = false))
    }

    if (replyAction != null) ReplyActionCache.put(key, app.id, sbn.key, replyAction)

    // The sender's number later lets us start a chat or call. Messages apps attach it, or show it
    // as the name when the sender isn't in the address book.
    val number = when {
      group != null -> null
      firstOther?.uri?.startsWith("tel:") == true -> firstOther.uri?.removePrefix("tel:")
      app == CommApp.SMS && ContactNames.isPhoneNumber(contact) -> contact
      else -> null
    }

    io.execute {
      val db = InboxDatabase.get(this)
      db.addMessages(contact, messages)
      if (number != null) {
        db.setHandle(key, app.id, number, replace = false)
        db.setHandle(key, CommApp.PHONE.id, number, replace = false)
      }
      Bus.emit(Bus.Topic.INBOX)
    }
  }

  private fun appLabel(packageName: String): String = try {
    packageManager.getApplicationLabel(packageManager.getApplicationInfo(packageName, 0)).toString()
  } catch (e: android.content.pm.PackageManager.NameNotFoundException) {
    packageName
  }

  private fun android.os.Bundle.text(key: String) = getCharSequence(key)?.toString()?.trim().orEmpty()

  companion object {
    /** Apps whose notifications are chosen by an algorithm rather than sent by a person. */
    private val FEED_APPS = setOf(
      "com.google.android.youtube", "com.facebook.katana", "com.zhiliaoapp.musically",
      "com.ss.android.ugc.trill", "com.twitter.android", "com.reddit.frontpage",
      "com.pinterest", "com.linkedin.android", "com.instagram.barcelona"
    )

    fun component(context: Context) = ComponentName(context, CleanSlateNotificationListener::class.java)
  }
}
