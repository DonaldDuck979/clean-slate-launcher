package expo.modules.cleanslate

import android.app.Notification
import android.app.PendingIntent
import android.app.RemoteInput
import android.content.Context
import android.content.Intent
import android.os.Bundle
import java.util.concurrent.ConcurrentHashMap

/** The reply action of each notification that is still active, by person and app. */
internal object ReplyActionCache {
  private class Reply(
    val notificationKey: String,
    val intent: PendingIntent,
    val inputs: Array<RemoteInput>,
    val textKey: String
  )

  private val replies = ConcurrentHashMap<String, Reply>()

  private fun id(contactKey: String, app: String) = "$app|$contactKey"

  /**
   * Finds the action that accepts typed text, preferring the one marked as a reply. Some apps
   * offer it only to watches, so those actions count too.
   */
  fun findReplyAction(notification: Notification): Notification.Action? {
    val all = notification.actions.orEmpty().toList() + Notification.WearableExtender(notification).actions
    val typed = all.filter { action ->
      action.actionIntent != null && action.remoteInputs.orEmpty().any { it.allowFreeFormInput }
    }
    return typed.firstOrNull { it.semanticAction == Notification.Action.SEMANTIC_ACTION_REPLY }
      ?: typed.firstOrNull()
  }

  fun put(contactKey: String, app: String, notificationKey: String, action: Notification.Action) {
    val inputs = action.remoteInputs ?: return
    val textKey = inputs.first { it.allowFreeFormInput }.resultKey
    replies[id(contactKey, app)] = Reply(notificationKey, action.actionIntent, inputs, textKey)
  }

  fun removeByNotification(notificationKey: String) {
    replies.entries.removeAll { it.value.notificationKey == notificationKey }
  }

  fun clear() = replies.clear()

  fun appsFor(contactKey: String): List<String> =
    CommApp.entries.map { it.id }.filter { replies.containsKey(id(contactKey, it)) }

  fun send(context: Context, contactKey: String, app: String, text: String): Boolean {
    val reply = replies[id(contactKey, app)] ?: return false
    val fillIn = Intent().addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
    RemoteInput.addResultsToIntent(
      reply.inputs, fillIn, Bundle().apply { putCharSequence(reply.textKey, text) }
    )
    RemoteInput.setResultsSource(fillIn, RemoteInput.SOURCE_FREE_FORM_INPUT)
    val sent = reply.intent.fire(context, fillIn)
    if (!sent) replies.remove(id(contactKey, app), reply)
    return sent
  }
}
