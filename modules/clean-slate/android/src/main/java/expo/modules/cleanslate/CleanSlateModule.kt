package expo.modules.cleanslate

import android.content.Context
import android.content.Intent
import expo.modules.interfaces.permissions.Permissions
import expo.modules.kotlin.Promise
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** Launcher, inbox, settings and permissions for the JS screens. */
class CleanSlateModule : Module() {
  private val context: Context
    get() = appContext.reactContext?.applicationContext ?: throw Exceptions.ReactContextLost()
  private val inbox get() = InboxDatabase.get(context)

  private val onBus = { topic: Bus.Topic ->
    if (topic == Bus.Topic.INBOX) sendEvent("onInboxChanged")
  }

  override fun definition() = ModuleDefinition {
    Name("CleanSlate")
    Events("onInboxChanged", "onHomePressed")

    OnCreate { Bus.add(onBus) }
    OnDestroy { Bus.remove(onBus) }
    OnNewIntent { intent ->
      val raised = intent.getBooleanExtra(AppFront.EXTRA_RAISED, false)
      if (!raised && intent.hasCategory(Intent.CATEGORY_HOME)) sendEvent("onHomePressed")
    }

    AsyncFunction("getApps") { LauncherQueries.apps(context) }
    AsyncFunction("launchApp") { packageName: String -> LauncherQueries.launch(context, packageName) }
    Function("getStatus") {
      mapOf(
        "battery" to LauncherQueries.battery(context),
        "screenTimeMinutes" to (ScreenTimeTally.todayMs(context) / 60_000).toInt()
      )
    }

    Function("getSettings") { SettingsStore(context).toMap() }
    Function("updateSettings") { changes: Map<String, Any?> ->
      SettingsStore(context).run {
        update(changes)
        toMap()
      }
    }

    Function("getPermissions") { LauncherQueries.permissions(context) }
    Function("openSettings") { name: String -> LauncherQueries.openSettings(context, name) }
    AsyncFunction("requestPhonePermission") { promise: Promise ->
      Permissions.askForPermissionsWithPermissionsManager(
        appContext.permissions, promise, *LauncherQueries.PHONE_PERMISSIONS
      )
    }

    AsyncFunction("getThreads") { inbox.threads() }
    AsyncFunction("getThread") { key: String ->
      mapOf(
        "messages" to inbox.messages(key),
        "handles" to inbox.handles(key),
        "replyApps" to ReplyActionCache.appsFor(key)
      )
    }
    AsyncFunction("markRead") { key: String -> inbox.markRead(key) }
    AsyncFunction("addPerson") { name: String -> inbox.saveContact(name) }
    AsyncFunction("deletePerson") { key: String -> inbox.deleteContact(key) }
    AsyncFunction("setHandle") { key: String, app: String, handle: String ->
      inbox.setHandle(key, app, handle)
    }
    AsyncFunction("getDigest") { inbox.digest() }
    AsyncFunction("clearDigest") { inbox.clearDigest() }

    AsyncFunction("sendMessage") { key: String, name: String, appId: String, text: String, promise: Promise ->
      val app = requireNotNull(CommApp.byId(appId)) { "Unknown app: $appId" }
      val body = text.trim()
      require(body.isNotEmpty()) { "The message is empty" }

      val report = { outcome: OutboundEngine.Outcome, detail: String? ->
        if (outcome == OutboundEngine.Outcome.DONE) io.execute { saveSent(name, appId, body) }
        promise.resolve(mapOf("outcome" to outcome.name.lowercase(), "detail" to detail))
      }

      if (ReplyActionCache.send(context, key, appId, body)) {
        report(OutboundEngine.Outcome.DONE, null)
        return@AsyncFunction
      }
      val handle = inbox.handles(key)[appId]
      if (handle == null) {
        report(
          OutboundEngine.Outcome.FAILED,
          "There's no active ${app.label} notification to reply to. Add how to reach them on ${app.label} first."
        )
        return@AsyncFunction
      }
      mainHandler.post {
        OutboundEngine.start(context, OutboundEngine.Request(false, app, name, handle, body), report)
      }
    }
  }

  private fun saveSent(name: String, app: String, body: String) {
    val message = InboxDatabase.Message(app, "", body, outgoing = true, System.currentTimeMillis())
    inbox.addMessages(name, listOf(message))
    Bus.emit(Bus.Topic.INBOX)
  }
}
