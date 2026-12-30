import { useCallback, useEffect, useState } from 'react';
import { Alert, FlatList, KeyboardAvoidingView, ScrollView, StyleSheet, Text, View } from 'react-native';

import { Calls, CleanSlate, type AppId, type ThreadDetail } from '../../modules/clean-slate';
import { APP_IDS, COMM_APPS } from '../apps';
import { when } from '../format';
import { useInbox } from '../hooks';
import { Field, Header, Screen, TextButton, styles as shared } from '../ui/components';
import { colors } from '../ui/theme';

const EMPTY: ThreadDetail = { messages: [], handles: {}, replyApps: [] };

type Props = { contactKey: string; person: string; onBack: () => void };

export function ThreadScreen({ contactKey, person, onBack }: Props) {
  const [{ messages, handles, replyApps }, reload] = useInbox(
    useCallback(() => CleanSlate.getThread(contactKey), [contactKey]),
    EMPTY
  );
  const [editing, setEditing] = useState(false);
  const [chosen, setChosen] = useState<AppId | null>(null);
  const [text, setText] = useState('');
  const [busy, setBusy] = useState(false);
  const [notice, setNotice] = useState('');

  useEffect(() => {
    CleanSlate.markRead(contactKey);
  }, [contactKey, messages.length]);

  const sendable = APP_IDS.filter(
    (app) => COMM_APPS[app].canMessage && (replyApps.includes(app) || handles[app])
  );
  const callable = APP_IDS.filter((app) => COMM_APPS[app].canCall && handles[app]);
  // Answer where they last wrote, unless the user picks another app.
  const lastApp = messages.findLast((message) => !message.outgoing)?.app;
  const app =
    chosen && sendable.includes(chosen) ? chosen : lastApp && sendable.includes(lastApp) ? lastApp : sendable[0];

  const send = async () => {
    if (!app || !text.trim()) return;
    setBusy(true);
    setNotice('');
    try {
      const result = await CleanSlate.sendMessage(contactKey, person, app, text);
      if (result.outcome === 'done') setText('');
      else setNotice(result.detail ?? '');
    } catch {
      setNotice("That message couldn't be sent.");
    } finally {
      setBusy(false);
    }
  };

  const call = async (via: AppId) => {
    setNotice('');
    const result = await Calls.startCall(contactKey, person, via);
    if (result.detail) setNotice(result.detail);
  };

  const confirmDelete = () =>
    Alert.alert(`Remove ${person}?`, 'Their messages and contact details will be deleted from Clean Slate.', [
      { text: 'Keep', style: 'cancel' },
      {
        text: 'Remove',
        onPress: () => CleanSlate.deletePerson(contactKey).then(onBack),
      },
    ]);

  if (editing) {
    return (
      <Screen>
        <Header title={`Reach ${person}`} onBack={() => setEditing(false)} />
        <HandleEditor
          handles={handles}
          onSave={async (id, value) => {
            await CleanSlate.setHandle(contactKey, id, value);
            reload();
          }}
        />
        <TextButton label={`Remove ${person}`} quiet onPress={confirmDelete} />
      </Screen>
    );
  }

  return (
    <Screen>
      <Header
        title={person}
        onBack={onBack}
        right={<TextButton label="Reach" quiet onPress={() => setEditing(true)} />}
      />
      <KeyboardAvoidingView behavior="padding" style={shared.flex}>
        {callable.length > 0 ? (
          <View style={styles.choices}>
            {callable.map((id) => (
              <TextButton key={id} label={`Call on ${COMM_APPS[id].label}`} onPress={() => call(id)} />
            ))}
          </View>
        ) : null}

        <FlatList
          inverted={messages.length > 0}
          style={shared.flex}
          data={messages.toReversed()}
          keyExtractor={(message) => String(message.id)}
          ListEmptyComponent={
            <Text style={shared.empty}>
              Nothing here yet. Tap Reach to add {person}’s number or username, then write below.
            </Text>
          }
          renderItem={({ item }) => (
            <View style={[styles.message, item.outgoing && styles.outgoing]}>
              {!item.outgoing && item.sender && item.sender !== person ? (
                <Text style={styles.meta}>{item.sender}</Text>
              ) : null}
              <Text style={styles.body}>{item.body}</Text>
              <Text style={styles.meta}>
                {COMM_APPS[item.app].label} · {when(item.timestamp)}
              </Text>
            </View>
          )}
        />

        {notice ? (
          <Text accessibilityLiveRegion="polite" style={styles.notice}>
            {notice}
          </Text>
        ) : null}
        {sendable.length > 1 ? (
          <View style={styles.choices}>
            {sendable.map((id) => (
              <TextButton
                key={id}
                label={COMM_APPS[id].label}
                quiet
                selected={id === app}
                onPress={() => setChosen(id)}
              />
            ))}
          </View>
        ) : null}
        <View style={styles.composer}>
          <Field
            style={[shared.flex, styles.input]}
            multiline
            editable={!!app && !busy}
            placeholder={app ? `Write on ${COMM_APPS[app].label}` : 'Add how to reach them first'}
            value={text}
            onChangeText={setText}
          />
          <TextButton label={busy ? 'Sending' : 'Send'} disabled={!app || busy || !text.trim()} onPress={send} />
        </View>
      </KeyboardAvoidingView>
    </Screen>
  );
}

function HandleEditor(props: {
  handles: ThreadDetail['handles'];
  onSave: (app: AppId, value: string) => Promise<void>;
}) {
  return (
    <ScrollView style={shared.flex} keyboardShouldPersistTaps="handled">
      <Text style={shared.detail}>
        Used to start a message or call when there’s no notification to reply to. Kept on this phone.
      </Text>
      {APP_IDS.map((app) => (
        <View key={app} style={styles.handle}>
          <Text style={shared.body}>{COMM_APPS[app].label}</Text>
          <Field
            accessibilityLabel={COMM_APPS[app].label}
            autoCapitalize="none"
            autoCorrect={false}
            defaultValue={props.handles[app]}
            keyboardType={app === 'phone' || app === 'sms' || app === 'whatsapp' ? 'phone-pad' : 'default'}
            placeholder={COMM_APPS[app].handleHint}
            onEndEditing={(event) => props.onSave(app, event.nativeEvent.text)}
          />
        </View>
      ))}
    </ScrollView>
  );
}

const styles = StyleSheet.create({
  choices: { flexDirection: 'row', flexWrap: 'wrap', columnGap: 20 },
  message: {
    alignSelf: 'flex-start',
    backgroundColor: colors.surface,
    borderRadius: 14,
    gap: 4,
    marginVertical: 5,
    maxWidth: '84%',
    paddingHorizontal: 14,
    paddingVertical: 10,
  },
  outgoing: { alignSelf: 'flex-end', backgroundColor: colors.background, borderColor: colors.line, borderWidth: 1 },
  body: { color: colors.text, fontSize: 17, lineHeight: 24 },
  meta: { color: colors.muted, fontSize: 12 },
  notice: { color: colors.accent, fontSize: 15, lineHeight: 21, paddingVertical: 8 },
  composer: { flexDirection: 'row', alignItems: 'flex-end', gap: 16, paddingTop: 8 },
  input: { maxHeight: 140 },
  handle: { gap: 8, marginTop: 20 },
});
