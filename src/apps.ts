import type { AppId } from '../modules/clean-slate';

type CommApp = {
  label: string;
  canMessage: boolean;
  canCall: boolean;
  /** What to enter so Clean Slate can open this person's chat. */
  handleHint: string;
};

export const COMM_APPS: Record<AppId, CommApp> = {
  phone: { label: 'Phone', canMessage: false, canCall: true, handleHint: 'Phone number' },
  sms: { label: 'Messages', canMessage: true, canCall: false, handleHint: 'Phone number' },
  whatsapp: { label: 'WhatsApp', canMessage: true, canCall: true, handleHint: 'Number with country code' },
  discord: { label: 'Discord', canMessage: true, canCall: true, handleHint: 'Link to your direct message' },
  snapchat: { label: 'Snapchat', canMessage: true, canCall: true, handleHint: 'Username' },
  messenger: { label: 'Messenger', canMessage: true, canCall: true, handleHint: 'Username or m.me link' },
  instagram: { label: 'Instagram', canMessage: true, canCall: false, handleHint: 'Username' },
};

export const APP_IDS = Object.keys(COMM_APPS) as AppId[];
