import { useState } from 'react';
import { FlatList, Pressable, StyleSheet, Text, View } from 'react-native';

import { CleanSlate, type DigestItem, type Thread } from '../../modules/clean-slate';
import { COMM_APPS } from '../apps';
import { when } from '../format';
import { useInbox } from '../hooks';
import { Badge, Field, Header, Screen, TextButton, styles as shared } from '../ui/components';
import { colors } from '../ui/theme';

const loadThreads = () => CleanSlate.getThreads();
const loadDigest = () => CleanSlate.getDigest();

type Props = { onBack: () => void; onOpen: (key: string, person: string) => void };

export function PeopleScreen({ onBack, onOpen }: Props) {
  const [tab, setTab] = useState<'people' | 'digest'>('people');
  return (
    <Screen>
      <Header title={tab === 'people' ? 'People' : 'Quiet Digest'} onBack={onBack} />
      <View accessibilityRole="tablist" style={styles.tabs}>
        <TextButton label="People" quiet selected={tab === 'people'} onPress={() => setTab('people')} />
        <TextButton label="Quiet Digest" quiet selected={tab === 'digest'} onPress={() => setTab('digest')} />
      </View>
      {tab === 'people' ? <People onOpen={onOpen} /> : <Digest />}
    </Screen>
  );
}

function People({ onOpen }: Pick<Props, 'onOpen'>) {
  const [threads] = useInbox<Thread[]>(loadThreads, []);
  const [name, setName] = useState('');

  const add = async () => {
    const person = name.trim();
    if (!person) return;
    const key = await CleanSlate.addPerson(person);
    setName('');
    onOpen(key, person);
  };

  return (
    <>
      <FlatList
        style={shared.flex}
        data={threads}
        keyExtractor={(thread) => thread.key}
        keyboardShouldPersistTaps="handled"
        ListEmptyComponent={
          <Text style={shared.empty}>
            Messages from people will gather here as they arrive. You can also add someone below.
          </Text>
        }
        renderItem={({ item }) => (
          <Pressable
            accessibilityRole="button"
            onPress={() => onOpen(item.key, item.name)}
            style={({ pressed }) => [styles.item, pressed && { opacity: 0.4 }]}>
            <View style={styles.line}>
              <Text
                style={[shared.body, shared.flex, !item.unread && { color: colors.muted }]}
                numberOfLines={1}>
                {item.name}
              </Text>
              {item.timestamp !== null ? <Text style={styles.time}>{when(item.timestamp)}</Text> : null}
            </View>
            {item.lastBody !== null ? (
              <Text style={shared.detail} numberOfLines={1}>
                {item.lastOutgoing ? `You: ${item.lastBody}` : item.lastBody}
              </Text>
            ) : null}
            <View style={styles.badges}>
              {item.apps.map((app) => (
                <Badge key={app} label={COMM_APPS[app].label} />
              ))}
            </View>
          </Pressable>
        )}
      />
      <View style={styles.add}>
        <Field
          style={shared.flex}
          placeholder="Add a person"
          autoCapitalize="words"
          value={name}
          onChangeText={setName}
          onSubmitEditing={add}
        />
        <TextButton label="Add" disabled={!name.trim()} onPress={add} />
      </View>
    </>
  );
}

function Digest() {
  const [items, reload] = useInbox<DigestItem[]>(loadDigest, []);
  return (
    <FlatList
      data={items}
      keyExtractor={(item) => String(item.id)}
      ListEmptyComponent={
        <Text style={shared.empty}>Promotions and suggested posts wait here instead of interrupting you.</Text>
      }
      ListFooterComponent={
        items.length > 0 ? (
          <TextButton label="Clear digest" quiet onPress={() => CleanSlate.clearDigest().then(reload)} />
        ) : undefined
      }
      renderItem={({ item }) => (
        <View style={styles.item}>
          <View style={styles.line}>
            <Text style={[styles.time, shared.flex]}>{item.app}</Text>
            <Text style={styles.time}>{when(item.timestamp)}</Text>
          </View>
          {item.title ? <Text style={shared.body}>{item.title}</Text> : null}
          {item.body ? <Text style={shared.detail}>{item.body}</Text> : null}
        </View>
      )}
    />
  );
}

const styles = StyleSheet.create({
  tabs: { flexDirection: 'row', gap: 24, borderBottomColor: colors.line, borderBottomWidth: 1 },
  item: { paddingVertical: 14, borderBottomColor: colors.line, borderBottomWidth: StyleSheet.hairlineWidth },
  line: { flexDirection: 'row', alignItems: 'center', gap: 12 },
  time: { color: colors.muted, fontSize: 14 },
  badges: { flexDirection: 'row', flexWrap: 'wrap', gap: 6, marginTop: 8 },
  add: { flexDirection: 'row', alignItems: 'center', gap: 16, paddingTop: 12 },
});
