import { useCallback, useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import type { Route } from '../../App';
import { CleanSlate, type Call, type InstalledApp } from '../../modules/clean-slate';
import { clock, duration } from '../format';
import { useOnForeground } from '../hooks';
import { Screen, TextButton } from '../ui/components';
import { colors } from '../ui/theme';

type Props = { call: Call; onShowCall: () => void; onOpen: (route: Route) => void };

export function HomeScreen({ call, onShowCall, onOpen }: Props) {
  const [now, setNow] = useState(() => new Date());
  const [status, setStatus] = useState(() => CleanSlate.getStatus());
  const [settings, setSettings] = useState(() => CleanSlate.getSettings());
  const [apps, setApps] = useState<InstalledApp[]>([]);

  const refresh = useCallback(() => {
    setNow(new Date());
    setStatus(CleanSlate.getStatus());
    setSettings(CleanSlate.getSettings());
    CleanSlate.getApps().then(setApps, (error) => console.warn('Apps could not be listed', error));
  }, []);
  useOnForeground(refresh);

  // Tick on the minute, so the clock never lags behind the real one.
  useEffect(() => {
    const timer = setTimeout(() => {
      setNow(new Date());
      setStatus(CleanSlate.getStatus());
    }, 60_000 - (Date.now() % 60_000) + 50);
    return () => clearTimeout(timer);
  }, [now]);

  const pinned = settings.pinned.flatMap((name) => apps.find((app) => app.packageName === name) ?? []);
  const { battery, screenTimeMinutes: used } = status;
  const budget = settings.budgetMinutes;

  return (
    <Screen>
      <View style={styles.top}>
        <Text style={styles.time} adjustsFontSizeToFit numberOfLines={1}>
          {clock(now)}
        </Text>
        <Text style={styles.quiet}>
          {now.toLocaleDateString([], { weekday: 'long', month: 'long', day: 'numeric' })}
          {battery.percent >= 0 ? `  ·  ${battery.percent}%${battery.charging ? ' charging' : ''}` : ''}
        </Text>
        <View
          accessible
          accessibilityLabel={`Screen time today: ${duration(used)} of ${duration(budget)}`}
          style={styles.budget}>
          <View style={styles.track}>
            <View style={[styles.fill, { width: `${Math.min(100, (used / budget) * 100)}%` }]} />
          </View>
          <Text style={styles.quiet}>
            {used <= budget
              ? `${duration(budget - used)} left of ${duration(budget)} today`
              : `${duration(used - budget)} over today's ${duration(budget)}`}
          </Text>
        </View>
        {call.status !== 'idle' ? (
          <TextButton label={`Call with ${call.caller}`} onPress={onShowCall} />
        ) : null}
      </View>

      <View style={styles.pinned}>
        {pinned.map((app) => (
          <Pressable
            key={app.packageName}
            accessibilityRole="button"
            onPress={() => CleanSlate.launchApp(app.packageName)}
            style={({ pressed }) => [styles.app, pressed && { opacity: 0.4 }]}>
            <Text style={styles.appText} numberOfLines={1}>
              {app.label}
            </Text>
          </Pressable>
        ))}
        {settings.pinned.length === 0 ? (
          <Text style={styles.quiet}>Hold an app in Apps to pin it here.</Text>
        ) : null}
      </View>

      <View style={styles.bottom}>
        <TextButton label="People" onPress={() => onOpen({ name: 'people' })} />
        <TextButton label="Apps" onPress={() => onOpen({ name: 'apps' })} />
        <TextButton label="Settings" quiet onPress={() => onOpen({ name: 'settings' })} />
      </View>
    </Screen>
  );
}

const styles = StyleSheet.create({
  top: { paddingTop: 32, gap: 8 },
  time: { color: colors.text, fontSize: 72, fontWeight: '200', fontVariant: ['tabular-nums'] },
  quiet: { color: colors.muted, fontSize: 16 },
  budget: { gap: 10, marginTop: 20 },
  track: { height: 2, backgroundColor: colors.line },
  fill: { height: 2, backgroundColor: colors.accent },
  pinned: { flex: 1, justifyContent: 'center' },
  app: { minHeight: 52, justifyContent: 'center' },
  appText: { color: colors.text, fontSize: 24, fontWeight: '300' },
  bottom: { flexDirection: 'row', justifyContent: 'space-between' },
});
