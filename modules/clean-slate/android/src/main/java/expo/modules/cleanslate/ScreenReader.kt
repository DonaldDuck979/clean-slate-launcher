package expo.modules.cleanslate

import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Finds and presses things in one app's window. Holds nodes only for a single look.
 *
 * [underCurtain] says the curtain covers the app. Android then reports everything below as not
 * visible, because it subtracts touchable windows on top, so being laid out on screen has to do.
 * Views the app hides itself are not in the tree either way.
 */
internal class ScreenReader(
  private val root: AccessibilityNodeInfo,
  private val screen: Rect,
  private val underCurtain: Boolean
) {
  private val screenHeight = screen.height()

  private val nodes: List<AccessibilityNodeInfo> by lazy {
    val found = ArrayList<AccessibilityNodeInfo>()
    val queue = ArrayDeque(listOf(root))
    while (queue.isNotEmpty() && found.size < MAX_NODES) {
      val node = queue.removeFirst()
      found += node
      for (i in 0 until node.childCount) node.getChild(i)?.let(queue::addLast)
    }
    found.filter(::isShown)
  }

  fun hasLargeView(ids: List<String>): Boolean = ids.any { id ->
    root.findAccessibilityNodeInfosByViewId(id).any { isShown(it) && isLarge(it) }
  }

  fun byId(id: String): AccessibilityNodeInfo? =
    root.findAccessibilityNodeInfosByViewId(id).firstOrNull(::isShown)

  fun containingText(text: String): List<AccessibilityNodeInfo> =
    root.findAccessibilityNodeInfosByText(text).filter(::isShown)

  fun isLarge(node: AccessibilityNodeInfo) = bounds(node).height() >= screenHeight * 0.6

  fun showsPerson(name: String, handle: String, area: Float): Boolean {
    val wantedName = ContactNames.key(name)
    val wantedDigits = handle.filter(Char::isDigit).takeLast(9).takeIf { it.length >= 7 }
    return nodes.any { node ->
      if (node.isEditable && area < 1f) return@any false
      val bounds = bounds(node)
      if (bounds.top > screenHeight * area) return@any false
      labels(node).any { label ->
        ContactNames.key(label) == wantedName ||
          // Headers read out as "Maya Chen, active now".
          ContactNames.key(label).startsWith("$wantedName,") ||
          (wantedDigits != null && label.filter(Char::isDigit).endsWith(wantedDigits))
      }
    }
  }

  /** The lowest text box on screen, which in a chat is the message box. */
  fun messageBox(): AccessibilityNodeInfo? =
    nodes.filter { it.isEditable && !it.isPassword }.maxByOrNull { bounds(it).bottom }

  fun type(box: AccessibilityNodeInfo, text: String): Boolean {
    if (!box.isFocused) box.performAction(AccessibilityNodeInfo.ACTION_FOCUS)
    val arguments = Bundle().apply {
      putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
    }
    return box.performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments)
  }

  /** Labels must match exactly, so that "Send" never presses "Send money". */
  fun tap(labels: List<String>, ids: List<String>): Boolean {
    val target = ids.firstNotNullOfOrNull(::byId)
      ?: labels.firstNotNullOfOrNull { label ->
        nodes.lastOrNull { node -> labels(node).any { it.equals(label, ignoreCase = true) } }
      }
      ?: return false
    var node: AccessibilityNodeInfo? = target
    while (node != null && !node.isClickable) node = node.parent
    return node != null && node.isEnabled && node.performAction(AccessibilityNodeInfo.ACTION_CLICK)
  }

  /** For chats that send from the keyboard and have no send button. */
  fun pressEnter(box: AccessibilityNodeInfo?): Boolean =
    box != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R &&
      box.performAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_IME_ENTER.id)

  private fun isShown(node: AccessibilityNodeInfo) =
    node.isVisibleToUser || (underCurtain && Rect.intersects(bounds(node), screen))

  private fun labels(node: AccessibilityNodeInfo) =
    listOfNotNull(node.text?.toString()?.trim(), node.contentDescription?.toString()?.trim())

  private fun bounds(node: AccessibilityNodeInfo) = Rect().also(node::getBoundsInScreen)

  private companion object {
    const val MAX_NODES = 900
  }
}
