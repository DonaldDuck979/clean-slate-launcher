const { AndroidConfig, withAndroidManifest, withGradleProperties } = require('expo/config-plugins');

const NATIVE_PACKAGE = 'expo.modules.cleanslate';
const MIN_SDK = '28';

const PERMISSIONS = [
  'android.permission.SYSTEM_ALERT_WINDOW',
  'android.permission.MODIFY_AUDIO_SETTINGS',
  // Asked for at runtime, and optional: without them calls go through notification
  // actions and the dialer instead.
  'android.permission.CALL_PHONE',
  'android.permission.ANSWER_PHONE_CALLS',
];

// Schemes the outbound engine opens. Android 11+ hides other apps unless they are declared here.
const DEEP_LINK_SCHEMES = ['discord', 'snapchat', 'whatsapp', 'fb-messenger'];

const named = (name) => ({ $: { 'android:name': name } });

/** Makes MainActivity selectable as the phone's Home app. */
function addHomeIntentFilter(mainActivity) {
  const filters = (mainActivity['intent-filter'] ??= []);
  const isHome = (filter) =>
    filter.category?.some((c) => c.$['android:name'] === 'android.intent.category.HOME');
  if (filters.some(isHome)) return;
  filters.push({
    action: [named('android.intent.action.MAIN')],
    category: [
      named('android.intent.category.HOME'),
      named('android.intent.category.DEFAULT'),
    ],
  });
}

function upsertService(application, service) {
  const name = service.$['android:name'];
  application.service = [
    ...(application.service ?? []).filter((s) => s.$['android:name'] !== name),
    service,
  ];
}

function addQueries(manifest) {
  const intents = [
    { action: [named('android.intent.action.MAIN')], category: [named('android.intent.category.LAUNCHER')] },
    { action: [named('android.intent.action.MAIN')], category: [named('android.intent.category.HOME')] },
    { action: [named('android.intent.action.DIAL')] },
    { action: [named('android.intent.action.SENDTO')], data: [{ $: { 'android:scheme': 'smsto' } }] },
    ...DEEP_LINK_SCHEMES.map((scheme) => ({
      action: [named('android.intent.action.VIEW')],
      data: [{ $: { 'android:scheme': scheme } }],
    })),
  ];
  const queries = (manifest.queries ??= []);
  const known = new Set(queries.flatMap((q) => q.intent ?? []).map((i) => JSON.stringify(i)));
  const missing = intents.filter((i) => !known.has(JSON.stringify(i)));
  if (missing.length) queries.push({ intent: missing });
}

function withCleanSlateManifest(config) {
  return withAndroidManifest(config, (cfg) => {
    const { manifest } = cfg.modResults;
    const application = AndroidConfig.Manifest.getMainApplicationOrThrow(cfg.modResults);
    const mainActivity = AndroidConfig.Manifest.getMainActivityOrThrow(cfg.modResults);

    addHomeIntentFilter(mainActivity);
    addQueries(manifest);

    upsertService(application, {
      $: {
        'android:name': `${NATIVE_PACKAGE}.CleanSlateAccessibilityService`,
        'android:label': '@string/clean_slate_accessibility_label',
        'android:permission': 'android.permission.BIND_ACCESSIBILITY_SERVICE',
        'android:exported': 'true',
      },
      'intent-filter': [
        { action: [named('android.accessibilityservice.AccessibilityService')] },
      ],
      'meta-data': [
        {
          $: {
            'android:name': 'android.accessibilityservice',
            'android:resource': '@xml/clean_slate_accessibility',
          },
        },
      ],
    });

    upsertService(application, {
      $: {
        'android:name': `${NATIVE_PACKAGE}.CleanSlateNotificationListener`,
        'android:label': '@string/clean_slate_listener_label',
        'android:permission': 'android.permission.BIND_NOTIFICATION_LISTENER_SERVICE',
        'android:exported': 'true',
      },
      'intent-filter': [
        { action: [named('android.service.notification.NotificationListenerService')] },
      ],
    });

    return cfg;
  });
}

function withMinSdk(config) {
  return withGradleProperties(config, (cfg) => {
    cfg.modResults = cfg.modResults.filter(
      (item) => !(item.type === 'property' && item.key === 'android.minSdkVersion')
    );
    cfg.modResults.push({ type: 'property', key: 'android.minSdkVersion', value: MIN_SDK });
    return cfg;
  });
}

module.exports = function withCleanSlate(config) {
  config = AndroidConfig.Permissions.withPermissions(config, PERMISSIONS);
  config = withCleanSlateManifest(config);
  return withMinSdk(config);
};
