import type { ReactNode } from 'react';
import {
  Pressable,
  StyleSheet,
  Switch,
  Text,
  TextInput,
  View,
  type TextInputProps,
} from 'react-native';
import { useSafeAreaInsets } from 'react-native-safe-area-context';

import { colors } from './theme';

export function Screen({ children }: { children: ReactNode }) {
  const insets = useSafeAreaInsets();
  return (
    <View style={[styles.screen, { paddingTop: insets.top + 12, paddingBottom: insets.bottom + 12 }]}>
      {children}
    </View>
  );
}

export function Header({ title, onBack, right }: { title: string; onBack: () => void; right?: ReactNode }) {
  return (
    <View style={styles.header}>
      <TextButton label="Back" onPress={onBack} quiet />
      <Text style={styles.headerTitle} numberOfLines={1}>
        {title}
      </Text>
      <View style={styles.headerRight}>{right}</View>
    </View>
  );
}

export function TextButton(props: {
  label: string;
  onPress: () => void;
  quiet?: boolean;
  disabled?: boolean;
  selected?: boolean;
}) {
  const { label, onPress, quiet, disabled, selected } = props;
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled, selected }}
      disabled={disabled}
      hitSlop={6}
      onPress={onPress}
      style={({ pressed }) => [styles.textButton, (pressed || disabled) && styles.dim]}>
      <Text style={[styles.buttonText, quiet && !selected && { color: colors.muted }]}>{label}</Text>
    </Pressable>
  );
}

export function Field(props: TextInputProps) {
  return (
    <TextInput
      placeholderTextColor={colors.muted}
      selectionColor={colors.accent}
      cursorColor={colors.accent}
      {...props}
      style={[styles.field, props.style]}
    />
  );
}

export function Badge({ label }: { label: string }) {
  return (
    <View style={styles.badge}>
      <Text style={styles.badgeText}>{label}</Text>
    </View>
  );
}

export function ToggleRow(props: {
  label: string;
  detail?: string;
  value: boolean;
  onChange: (value: boolean) => void;
}) {
  return (
    <View style={styles.row}>
      <View style={styles.flex}>
        <Text style={styles.body}>{props.label}</Text>
        {props.detail ? <Text style={styles.detail}>{props.detail}</Text> : null}
      </View>
      <Switch
        accessibilityLabel={props.label}
        value={props.value}
        onValueChange={props.onChange}
        trackColor={{ true: colors.accent, false: colors.line }}
        thumbColor={colors.text}
      />
    </View>
  );
}

export function StepperRow(props: {
  label: string;
  value: string;
  onLess: () => void;
  onMore: () => void;
}) {
  return (
    <View style={styles.row}>
      <Text style={[styles.body, styles.flex]}>{props.label}</Text>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${props.label}: less`}
        onPress={props.onLess}
        style={styles.step}>
        <Text style={styles.stepText}>−</Text>
      </Pressable>
      <Text style={styles.stepValue}>{props.value}</Text>
      <Pressable
        accessibilityRole="button"
        accessibilityLabel={`${props.label}: more`}
        onPress={props.onMore}
        style={styles.step}>
        <Text style={styles.stepText}>+</Text>
      </Pressable>
    </View>
  );
}

export const styles = StyleSheet.create({
  screen: { flex: 1, backgroundColor: colors.background, paddingHorizontal: 24 },
  flex: { flex: 1 },
  header: { flexDirection: 'row', alignItems: 'center', minHeight: 48, marginBottom: 12 },
  headerTitle: { flex: 1, color: colors.text, fontSize: 20, textAlign: 'center' },
  headerRight: { minWidth: 56, alignItems: 'flex-end' },
  textButton: { minHeight: 48, minWidth: 48, justifyContent: 'center' },
  dim: { opacity: 0.4 },
  buttonText: { color: colors.text, fontSize: 17 },
  field: {
    backgroundColor: colors.surface,
    borderRadius: 12,
    color: colors.text,
    fontSize: 17,
    minHeight: 48,
    paddingHorizontal: 16,
    paddingVertical: 12,
  },
  badge: { borderColor: colors.line, borderRadius: 6, borderWidth: 1, paddingHorizontal: 6, paddingVertical: 2 },
  badgeText: { color: colors.muted, fontSize: 12 },
  row: { flexDirection: 'row', alignItems: 'center', gap: 8, minHeight: 60, paddingVertical: 8 },
  body: { color: colors.text, fontSize: 17 },
  detail: { color: colors.muted, fontSize: 14, lineHeight: 20, marginTop: 2 },
  empty: { color: colors.muted, fontSize: 16, lineHeight: 24, paddingVertical: 32 },
  step: { width: 48, height: 48, alignItems: 'center', justifyContent: 'center' },
  stepText: { color: colors.text, fontSize: 24 },
  stepValue: { color: colors.text, fontSize: 17, minWidth: 80, textAlign: 'center', fontVariant: ['tabular-nums'] },
});
