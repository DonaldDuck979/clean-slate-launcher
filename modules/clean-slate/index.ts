import { NativeModule, requireNativeModule } from 'expo';

export type AppId = 'phone' | 'sms' | 'whatsapp' | 'discord' | 'snapchat' | 'messenger' | 'instagram';
export type PermissionName = 'launcher' | 'accessibility' | 'notifications' | 'overlay';

export type InstalledApp = { packageName: string; label: string };

export type Status = {
  /** `percent` is -1 when the phone does not report it. */
  battery: { percent: number; charging: boolean };
  screenTimeMinutes: number;
};

export type Settings = {
  budgetMinutes: number;
  bedtimeEnabled: boolean;
  /** Minutes after midnight. */
  bedtimeStart: number;
  bedtimeEnd: number;
  scrollLimitMinutes: number;
  blockYouTubeShorts: boolean;
  blockInstagram: boolean;
  blockFacebookReels: boolean;
  holdDigest: boolean;
  onboardingDone: boolean;
  pinned: string[];
};

export type Thread = {
  key: string;
  name: string;
  lastBody: string | null;
  lastOutgoing: boolean;
  timestamp: number | null;
  apps: AppId[];
  unread: boolean;
};

export type Message = {
  id: number;
  app: AppId;
  sender: string;
  body: string;
  outgoing: boolean;
  timestamp: number;
};

export type ThreadDetail = {
  messages: Message[];
  handles: Partial<Record<AppId, string>>;
  /** Apps with an active notification that can be replied to directly. */
  replyApps: AppId[];
};

export type DigestItem = { id: number; app: string; title: string; body: string; timestamp: number };

export type Outcome = {
  /** `manual` means the other app is open and the user has to finish there. */
  outcome: 'done' | 'manual' | 'failed';
  detail: string | null;
};

export type Call = {
  status: 'idle' | 'dialing' | 'incoming' | 'ongoing';
  app: AppId | null;
  caller: string;
  startedAt: number | null;
  muted: boolean;
  speaker: boolean;
};

declare class CleanSlateModule extends NativeModule<{
  onInboxChanged: () => void;
  onHomePressed: () => void;
}> {
  getApps(): Promise<InstalledApp[]>;
  launchApp(packageName: string): Promise<boolean>;
  getStatus(): Status;
  getSettings(): Settings;
  updateSettings(changes: Partial<Settings>): Settings;
  getPermissions(): Record<PermissionName | 'phone', boolean>;
  openSettings(name: PermissionName | 'appInfo'): boolean;
  requestPhonePermission(): Promise<unknown>;
  getThreads(): Promise<Thread[]>;
  getThread(key: string): Promise<ThreadDetail>;
  markRead(key: string): Promise<void>;
  addPerson(name: string): Promise<string>;
  deletePerson(key: string): Promise<void>;
  setHandle(key: string, app: AppId, handle: string): Promise<void>;
  getDigest(): Promise<DigestItem[]>;
  clearDigest(): Promise<void>;
  sendMessage(key: string, name: string, app: AppId, text: string): Promise<Outcome>;
}

declare class CallControlModule extends NativeModule<{ onCallChanged: (call: Call) => void }> {
  getCall(): Call;
  answer(): Promise<boolean>;
  decline(): Promise<boolean>;
  hangUp(): Promise<boolean>;
  setMuted(muted: boolean): Promise<boolean>;
  setSpeaker(on: boolean): Promise<boolean>;
  startCall(key: string, name: string, app: AppId): Promise<Outcome>;
}

export const CleanSlate = requireNativeModule<CleanSlateModule>('CleanSlate');
export const Calls = requireNativeModule<CallControlModule>('CleanSlateCalls');
