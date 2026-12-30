package expo.modules.cleanslate

import android.content.Context
import expo.modules.kotlin.Promise
import expo.modules.kotlin.exception.Exceptions
import expo.modules.kotlin.modules.Module
import expo.modules.kotlin.modules.ModuleDefinition

/** Call state and controls for the call screen. */
class CallControlModule : Module() {
  private val context: Context
    get() = appContext.reactContext?.applicationContext ?: throw Exceptions.ReactContextLost()

  private val onBus = { topic: Bus.Topic ->
    if (topic == Bus.Topic.CALL) sendEvent("onCallChanged", callState())
  }

  override fun definition() = ModuleDefinition {
    Name("CleanSlateCalls")
    Events("onCallChanged")

    OnCreate { Bus.add(onBus) }
    OnDestroy { Bus.remove(onBus) }

    Function("getCall") { callState() }

    AsyncFunction("answer") { promise: Promise -> control(promise) { CallSession.answer(context, it) } }
    AsyncFunction("decline") { promise: Promise -> control(promise) { CallSession.decline(context, it) } }
    AsyncFunction("hangUp") { promise: Promise -> control(promise) { CallSession.hangUp(context, it) } }
    AsyncFunction("setMuted") { muted: Boolean, promise: Promise ->
      control(promise) { CallSession.setMuted(context, muted, it) }
    }
    AsyncFunction("setSpeaker") { on: Boolean, promise: Promise ->
      control(promise) { CallSession.setSpeaker(context, on, it) }
    }

    AsyncFunction("startCall") { key: String, name: String, appId: String, promise: Promise ->
      val app = requireNotNull(CommApp.byId(appId)) { "Unknown app: $appId" }
      val handle = InboxDatabase.get(context).handles(key)[appId]
      if (handle == null) {
        promise.resolve(mapOf("outcome" to "failed", "detail" to "Add how to reach them on ${app.label} first."))
        return@AsyncFunction
      }
      mainHandler.post {
        val request = OutboundEngine.Request(true, app, name, handle, "")
        OutboundEngine.start(context, request) { outcome, detail ->
          promise.resolve(mapOf("outcome" to outcome.name.lowercase(), "detail" to detail))
        }
      }
    }
  }

  private fun control(promise: Promise, action: ((Boolean) -> Unit) -> Unit) {
    mainHandler.post { action { ok -> promise.resolve(ok) } }
  }

  private fun callState(): Map<String, Any?> = CallSession.state.let {
    mapOf(
      "status" to it.status.name.lowercase(),
      "app" to it.app?.id,
      "caller" to it.caller,
      "startedAt" to it.startedAt?.toDouble(),
      "muted" to it.muted,
      "speaker" to it.speaker
    )
  }
}
