package expo.modules.cleanslate

import android.view.accessibility.AccessibilityNodeInfo

/**
 * Recognises full-screen short-video feeds.
 *
 * These apps publish no stable way to do this. The view names below come from their current
 * layouts and are the first thing to check if a feed stops being blocked after an app update.
 */
internal class FeedDetector {
  private var lastDirectMessageAt = 0L
  private var reelOpenedFromChat = false

  /** [scrolled] is true when this look was caused by a vertical list moving. */
  fun isInfiniteFeed(packageName: String, screen: ScreenReader, scrolled: Boolean, settings: SettingsStore, now: Long): Boolean =
    when (packageName) {
      YOUTUBE -> settings.blockYouTubeShorts && screen.hasLargeView(YOUTUBE_SHORTS)
      INSTAGRAM -> settings.blockInstagram && isInstagramFeed(screen, scrolled, now)
      FACEBOOK -> settings.blockFacebookReels && isFacebookReels(screen)
      else -> false
    }

  private fun isInstagramFeed(screen: ScreenReader, scrolled: Boolean, now: Long): Boolean {
    if (screen.byId("$INSTAGRAM:id/row_thread_composer_edittext") != null) {
      lastDirectMessageAt = now
      reelOpenedFromChat = false
      return false
    }
    if (screen.hasLargeView(INSTAGRAM_REELS)) {
      if (now - lastDirectMessageAt < 3_000) reelOpenedFromChat = true
      // A reel a friend sent may play. Swiping on to the next one is the feed again.
      return !reelOpenedFromChat || scrolled
    }
    reelOpenedFromChat = false

    // Explore shares a tab with Search, so the tab stays usable and only browsing the grid is
    // blocked: the search box is showing, empty and untouched while the list moves.
    if (!scrolled || screen.byId("$INSTAGRAM:id/search_tab")?.isSelected != true) return false
    val search = screen.byId("$INSTAGRAM:id/action_bar_search_edit_text") ?: return false
    return !search.isFocused && (search.text.isNullOrBlank() || search.isShowingHintText)
  }

  private fun isFacebookReels(screen: ScreenReader): Boolean =
    screen.containingText("Reel").any { node ->
      val label = (node.contentDescription ?: node.text)?.toString().orEmpty()
      val onReelsTab = isSelected(node) && REELS_TAB.containsMatchIn(label)
      val watchingReel = REEL_VIEWER.containsMatchIn(label) && screen.isLarge(node)
      onReelsTab || watchingReel
    }

  private fun isSelected(node: AccessibilityNodeInfo) = node.isSelected || node.parent?.isSelected == true

  companion object {
    private const val YOUTUBE = "com.google.android.youtube"
    private const val INSTAGRAM = "com.instagram.android"
    private const val FACEBOOK = "com.facebook.katana"
    val PACKAGES = setOf(YOUTUBE, INSTAGRAM, FACEBOOK)

    private val YOUTUBE_SHORTS = listOf(
      "$YOUTUBE:id/reel_recycler", "$YOUTUBE:id/reel_player_page_container",
      "$YOUTUBE:id/reel_watch_player", "$YOUTUBE:id/reel_watch_fragment_root"
    )
    private val INSTAGRAM_REELS = listOf(
      "$INSTAGRAM:id/clips_viewer_view_pager", "$INSTAGRAM:id/root_clips_layout"
    )
    private val REELS_TAB = Regex("^reels\\b.*(tab|$)", RegexOption.IGNORE_CASE)
    private val REEL_VIEWER = Regex("^reels? (by|video|from)\\b", RegexOption.IGNORE_CASE)
  }
}
