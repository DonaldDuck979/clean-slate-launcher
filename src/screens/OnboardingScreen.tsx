import { useCallback, useState } from 'react';
import { Pressable, ScrollView, StyleSheet, Text, View } from 'react-native';

import { CleanSlate, type PermissionName } from '../../modules/clean-slate';
import { useOnForeground } from '../hooks';
import { Screen, TextButton, styles as shared } from '../ui/components';
import { colors } from '../ui/theme';

const STEPS: { name: PermissionName; title: string; why: string }[] = [
  { name: 'launcher', title: 'Default Launcher', why: 'Makes Clean Slate your home screen.' },
  {
    name: 'accessibility',
    title: 'Accessibility Service',
    why: 'Steps out of endless feeds, pauses long scrolling, counts screen time, and presses send or call for you. It reads the screen to do this. Nothing leaves your phone.',
  },
  {
    name: 'notifications',
    title: 'Notification Access',
    why: 'Gathers messages from people, lets you reply here, and shows incoming calls.',
  },
  {
    name: 'overlay',
    title: 'Display Over Other Apps',
    why: 'Draws the pause screen, and covers other apps while a call or message connects.',
  },
];

export function OnboardingScreen({ onDone }: { onDone: () => void }) {
  const [granted, setGranted] = useState(() => CleanSlate.getPermissions());
  const [notice, setNotice] = useState('');
  const refresh = useCallback(() => setGranted(CleanSlate.getPermissions()), []);
  useOnForeground(refresh);

  const open = (name: PermissionName | 'appInfo') => {
    setNotice(CleanSlate.openSettings(name) ? '' : "This phone doesn't have that settings screen.");
  };
  const finish = () => {
    CleanSlate.updateSettings({ onboardingDone: true });
    onDone();
  };
  const remaining = STEPS.filter((step) => !granted[step.name]).length;

  return (
    <Screen>
      <ScrollView style={shared.flex}>
        <Text style={styles.title}>Set up Clean Slate</Text>
        {STEPS.map((step) => (
          <Item
            key={step.name}
            title={step.title}
            why={step.why}
            done={granted[step.name]}
            onPress={() => open(step.name)}
          />
        ))}
        <Item
          title="Phone calls (optional)"
          why="Lets you place and answer phone calls from here without going through the dialer."
          done={granted.phone}
          onPress={() => CleanSlate.requestPhonePermission().then(refresh)}
        />
        {!granted.accessibility || !granted.notifications ? (
          <View style={styles.help}>
            <Text style={shared.detail}>
              If Android says a setting is restricted, open App info, tap the three dots at the top, choose Allow
              restricted settings, then try again. The option appears after your first attempt.
            </Text>
            <TextButton label="Open App info" onPress={() => open('appInfo')} />
          </View>
        ) : null}
        {notice ? <Text style={shared.detail}>{notice}</Text> : null}
      </ScrollView>
      <TextButton label={remaining === 0 ? 'Done' : `Continue with ${remaining} left`} onPress={finish} />
    </Screen>
  );
}

function Item(props: { title: string; why: string; done: boolean; onPress: () => void }) {
  return (
    <Pressable
      accessibilityRole="button"
      onPress={props.onPress}
      style={({ pressed }) => [styles.item, pressed && { opacity: 0.4 }]}>
      <View style={shared.flex}>
        <Text style={shared.body}>{props.title}</Text>
        <Text style={shared.detail}>{props.why}</Text>
      </View>
      <Text style={[styles.state, props.done && { color: colors.accent }]}>{props.done ? 'On' : 'Turn on'}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  title: { color: colors.text, fontSize: 32, fontWeight: '200', marginBottom: 16, marginTop: 24 },
  item: {
    alignItems: 'center',
    borderBottomColor: colors.line,
    borderBottomWidth: 1,
    flexDirection: 'row',
    gap: 20,
    paddingVertical: 18,
  },
  state: { color: colors.text, fontSize: 16 },
  help: { paddingTop: 20 },
});
