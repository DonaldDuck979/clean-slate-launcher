import { useCallback, useMemo, useState } from 'react';
import { FlatList, Pressable, StyleSheet, Text } from 'react-native';

import { CleanSlate, type InstalledApp } from '../../modules/clean-slate';
import { useOnForeground } from '../hooks';
import { Field, Header, Screen, styles as shared } from '../ui/components';
import { colors } from '../ui/theme';

const MAX_PINNED = 6;

export function AppDrawerScreen({ onBack }: { onBack: () => void }) {
  const [apps, setApps] = useState<InstalledApp[]>([]);
  const [query, setQuery] = useState('');
  const [pinned, setPinned] = useState(() => CleanSlate.getSettings().pinned);
  const [notice, setNotice] = useState('Hold an app to pin it to Home.');

  useOnForeground(
    useCallback(() => {
      CleanSlate.getApps().then(setApps, () => setNotice("Your apps couldn't be listed."));
    }, [])
  );

  const matches = useMemo(() => {
    const wanted = query.trim().toLowerCase();
    if (!wanted) return apps;
    const starts = (app: InstalledApp) => app.label.toLowerCase().startsWith(wanted);
    const found = apps.filter((app) => app.label.toLowerCase().includes(wanted));
    return [...found.filter(starts), ...found.filter((app) => !starts(app))];
  }, [apps, query]);

  const open = async (app: InstalledApp) => {
    if (await CleanSlate.launchApp(app.packageName)) onBack();
    else setNotice(`${app.label} couldn't be opened.`);
  };

  const togglePin = (app: InstalledApp) => {
    // Forget pins for apps that have since been uninstalled, so they don't use up a place.
    const current = pinned.filter((name) => apps.some((other) => other.packageName === name));
    if (current.includes(app.packageName)) {
      setPinned(CleanSlate.updateSettings({ pinned: current.filter((name) => name !== app.packageName) }).pinned);
      setNotice(`${app.label} is no longer on Home.`);
    } else if (current.length >= MAX_PINNED) {
      setNotice(`Home holds ${MAX_PINNED} apps. Unpin one first.`);
    } else {
      setPinned(CleanSlate.updateSettings({ pinned: [...current, app.packageName] }).pinned);
      setNotice(`${app.label} is on Home.`);
    }
  };

  return (
    <Screen>
      <Header title="Apps" onBack={onBack} />
      <Field
        autoFocus
        autoCorrect={false}
        placeholder="Search"
        returnKeyType="go"
        value={query}
        onChangeText={setQuery}
        onSubmitEditing={() => matches[0] && open(matches[0])}
      />
      <Text accessibilityLiveRegion="polite" style={styles.notice}>
        {notice}
      </Text>
      <FlatList
        data={matches}
        keyExtractor={(app) => app.packageName}
        keyboardShouldPersistTaps="handled"
        ListEmptyComponent={query ? <Text style={shared.empty}>No app matches “{query}”.</Text> : undefined}
        renderItem={({ item }) => {
          const isPinned = pinned.includes(item.packageName);
          return (
            <Pressable
              accessibilityRole="button"
              accessibilityActions={[{ name: 'longpress', label: isPinned ? 'Unpin from Home' : 'Pin to Home' }]}
              onAccessibilityAction={() => togglePin(item)}
              onPress={() => open(item)}
              onLongPress={() => togglePin(item)}
              style={({ pressed }) => [styles.app, pressed && { opacity: 0.4 }]}>
              <Text style={[shared.body, shared.flex]} numberOfLines={1}>
                {item.label}
              </Text>
              {isPinned ? <Text style={styles.pin}>On Home</Text> : null}
            </Pressable>
          );
        }}
      />
    </Screen>
  );
}

const styles = StyleSheet.create({
  notice: { color: colors.muted, fontSize: 14, marginVertical: 12 },
  app: { flexDirection: 'row', alignItems: 'center', minHeight: 52 },
  pin: { color: colors.accent, fontSize: 14 },
});
