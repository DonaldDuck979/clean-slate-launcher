# Clean Slate

A calm Android home screen and message hub. It replaces the launcher, steps out of endless
short-video feeds, gathers messages from people into one inbox, and puts calls on one plain screen.

Android 9 or later. Built with Expo SDK 58, React Native and Kotlin.

## Build the APK

You need an Expo account. Nothing has to be installed or compiled locally.

```sh
npm install
npx eas-cli@latest login
npx eas-cli@latest init                                       # once: links the project to your account
npx eas-cli@latest build --platform android --profile preview
```

The first build offers to create a signing key; accept it. The build ends with a link to an
installable `.apk`.

Expo Go can't run this app, because it contains its own native code.

## Set up the phone

The app opens on a checklist that links to each Android setting. Because the APK doesn't come from
a store, Android 13+ may call Accessibility and Notification Access "restricted". Open **App info**
from the checklist, tap the three dots, choose **Allow restricted settings**, then try again.

## Where things are

| Path | What it does |
| --- | --- |
| `plugins/withCleanSlate.js` | Adds the HOME intent filter, services, permissions and package queries to the manifest |
| `modules/clean-slate/android` | All Kotlin: accessibility service, notification listener, call control, curtain, database |
| `modules/clean-slate/index.ts` | Typed bridge between the two |
| `src/screens` | Home, Apps, People, Thread, Call, Settings and Setup |

`android/` is generated on every build. Change the plugin or the module, not that folder.

## How it behaves

- **Replies** use the reply action on an active notification. When there is none, Clean Slate opens
  the app behind a black curtain and presses send. This needs the person's number or username, which
  you add under **Reach** in their conversation.
- **The curtain checks before it acts.** It types, sends or calls only after it sees the right
  person's name or number, or your exact draft, on screen. Otherwise it lifts and leaves the app open
  for you. Tap it to cancel. Emergency numbers go straight to the dialer with nothing on top.
- **People are matched by display name**, so two people with the same name share a conversation.
- **Quiet Digest** removes promotions from the notification shade after storing them. One-time codes
  and account security alerts are left alone and are not stored.
- **Screen time** is counted by the accessibility service from when you turn it on. It is time spent
  unlocked in other apps, and can differ from Digital Wellbeing.
- **Messages stay on the phone**, in an unencrypted SQLite database private to the app and excluded
  from backups.

## Known limits

- Feed blocking and the curtain look for view names and English button labels inside other apps.
  Those apps can change them in any update, and other phone languages need their own labels. See
  `FeedDetector.kt` and `OutboundEngine.kt`.
- Instagram shares one tab between Search and Explore, so the tab opens and Explore is blocked once
  you scroll it. A reel sent in a direct message plays; swiping to the next one is blocked.
- Android 12+ may ignore audio requests from an app that doesn't own the call. Mute and Speaker then
  press the matching button in the calling app instead.
- On the lock screen, the calling app's own ringing screen is used.
- Google Play restricts apps that use accessibility services this way. This build is for direct
  installation.

## Checks

```sh
npm run typecheck
npm run prebuild:check                                             # generates android/
cd android && ./gradlew :clean-slate-native:testDebugUnitTest      # needs the Android SDK
```
