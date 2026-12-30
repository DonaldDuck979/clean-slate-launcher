import { useState } from 'react';
import { ScrollView, StyleSheet, Text } from 'react-native';

import { CleanSlate, type Settings } from '../../modules/clean-slate';
import { duration, timeOfDay } from '../format';
import { Header, Screen, StepperRow, TextButton, ToggleRow, styles as shared } from '../ui/components';
import { colors } from '../ui/theme';

const DAY = 24 * 60;

export function SettingsScreen({ onBack, onSetup }: { onBack: () => void; onSetup: () => void }) {
  const [settings, setSettings] = useState(() => CleanSlate.getSettings());
  const save = (changes: Partial<Settings>) => setSettings(CleanSlate.updateSettings(changes));

  const amount = (label: string, name: 'budgetMinutes' | 'scrollLimitMinutes', by: number) => (
    <StepperRow
      label={label}
      value={duration(settings[name])}
      onLess={() => save({ [name]: Math.max(by, settings[name] - by) })}
      onMore={() => save({ [name]: settings[name] + by })}
    />
  );
  const time = (label: string, name: 'bedtimeStart' | 'bedtimeEnd') => (
    <StepperRow
      label={label}
      value={timeOfDay(settings[name])}
      onLess={() => save({ [name]: (settings[name] + DAY - 30) % DAY })}
      onMore={() => save({ [name]: (settings[name] + 30) % DAY })}
    />
  );

  return (
    <Screen>
      <Header title="Settings" onBack={onBack} />
      <ScrollView>
        <Text style={styles.section}>Screen time</Text>
        {amount('Daily budget', 'budgetMinutes', 15)}
        {amount('Pause after scrolling for', 'scrollLimitMinutes', 5)}

        <Text style={styles.section}>Bedtime</Text>
        <ToggleRow
          label="Pause apps at bedtime"
          detail="Calls, texts and alarms always open."
          value={settings.bedtimeEnabled}
          onChange={(bedtimeEnabled) => save({ bedtimeEnabled })}
        />
        {settings.bedtimeEnabled ? time('From', 'bedtimeStart') : null}
        {settings.bedtimeEnabled ? time('Until', 'bedtimeEnd') : null}

        <Text style={styles.section}>Infinite feeds</Text>
        <ToggleRow
          label="Block YouTube Shorts"
          value={settings.blockYouTubeShorts}
          onChange={(blockYouTubeShorts) => save({ blockYouTubeShorts })}
        />
        <ToggleRow
          label="Block Instagram Reels and Explore"
          detail="Search and direct messages keep working."
          value={settings.blockInstagram}
          onChange={(blockInstagram) => save({ blockInstagram })}
        />
        <ToggleRow
          label="Block Facebook Reels"
          value={settings.blockFacebookReels}
          onChange={(blockFacebookReels) => save({ blockFacebookReels })}
        />

        <Text style={styles.section}>Notifications</Text>
        <ToggleRow
          label="Hold promotions in Quiet Digest"
          detail="Removes them from the notification shade. Codes and security alerts are left alone."
          value={settings.holdDigest}
          onChange={(holdDigest) => save({ holdDigest })}
        />
        <TextButton label="Permissions" onPress={onSetup} />
        <Text style={shared.detail}>Messages are stored only on this phone.</Text>
      </ScrollView>
    </Screen>
  );
}

const styles = StyleSheet.create({
  section: { color: colors.muted, fontSize: 14, marginTop: 24 },
});
