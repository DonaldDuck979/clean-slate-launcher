import { useEffect, useState } from 'react';
import { Pressable, StyleSheet, Text, View } from 'react-native';

import { Calls, type Call } from '../../modules/clean-slate';
import { COMM_APPS } from '../apps';
import { Screen, TextButton } from '../ui/components';
import { colors } from '../ui/theme';

export function CallScreen({ call, onHide }: { call: Call; onHide: () => void }) {
  const [notice, setNotice] = useState('');
  const app = call.app ? COMM_APPS[call.app].label : '';

  const run = async (action: () => Promise<boolean>, failure: string) => {
    setNotice('');
    const ok = await action().catch(() => false);
    if (!ok) setNotice(`${failure} Use ${app || 'the calling app'} instead.`);
  };
  const hangUp = () => run(() => Calls.hangUp(), "Couldn't end the call.");

  return (
    <Screen>
      <TextButton label="Home" quiet onPress={onHide} />
      <View style={styles.who}>
        <Text style={styles.name} numberOfLines={2}>
          {call.caller}
        </Text>
        <Text style={styles.quiet}>{app}</Text>
        <Text style={styles.quiet}>
          {call.status === 'incoming' ? 'Incoming call' : null}
          {call.status === 'dialing' ? 'Connecting…' : null}
          {call.status === 'ongoing' ? <Elapsed since={call.startedAt} /> : null}
        </Text>
      </View>
      <Text accessibilityLiveRegion="polite" style={styles.notice}>
        {notice}
      </Text>
      {call.status === 'incoming' ? (
        <View style={styles.controls}>
          <Control label="Decline" onPress={() => run(() => Calls.decline(), "Couldn't decline.")} />
          <Control label="Answer" filled onPress={() => run(() => Calls.answer(), "Couldn't answer.")} />
        </View>
      ) : (
        <>
          {call.status === 'ongoing' ? (
            <View style={styles.controls}>
              <Control
                label="Mute"
                on={call.muted}
                onPress={() => run(() => Calls.setMuted(!call.muted), "Couldn't change mute.")}
              />
              <Control
                label="Speaker"
                on={call.speaker}
                onPress={() => run(() => Calls.setSpeaker(!call.speaker), "Couldn't change the speaker.")}
              />
            </View>
          ) : null}
          <View style={styles.controls}>
            <Control label="End call" filled onPress={hangUp} />
          </View>
        </>
      )}
    </Screen>
  );
}

function Elapsed({ since }: { since: number | null }) {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    const timer = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(timer);
  }, []);
  const seconds = Math.max(0, Math.floor((now - (since ?? now)) / 1000));
  return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}`;
}

function Control(props: { label: string; onPress: () => void; filled?: boolean; on?: boolean }) {
  const bright = props.filled || props.on;
  return (
    <Pressable
      accessibilityRole={props.on === undefined ? 'button' : 'switch'}
      accessibilityState={props.on === undefined ? undefined : { checked: props.on }}
      onPress={props.onPress}
      style={({ pressed }) => [styles.control, bright && styles.bright, pressed && { opacity: 0.5 }]}>
      <Text style={[styles.controlText, bright && { color: colors.background }]}>{props.label}</Text>
    </Pressable>
  );
}

const styles = StyleSheet.create({
  who: { flex: 1, alignItems: 'center', justifyContent: 'center', gap: 10 },
  name: { color: colors.text, fontSize: 40, fontWeight: '200', textAlign: 'center' },
  quiet: { color: colors.muted, fontSize: 17, fontVariant: ['tabular-nums'] },
  notice: { color: colors.accent, fontSize: 15, minHeight: 44, textAlign: 'center' },
  controls: { flexDirection: 'row', gap: 16, marginBottom: 16 },
  control: {
    alignItems: 'center',
    borderColor: colors.line,
    borderRadius: 36,
    borderWidth: 1,
    flex: 1,
    height: 72,
    justifyContent: 'center',
  },
  bright: { backgroundColor: colors.text, borderColor: colors.text },
  controlText: { color: colors.text, fontSize: 19 },
});
