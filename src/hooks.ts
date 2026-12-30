import { useCallback, useEffect, useState } from 'react';
import { AppState } from 'react-native';

import { Calls, CleanSlate, type Call } from '../modules/clean-slate';

/** Runs `refresh` now and whenever the user comes back to Clean Slate. */
export function useOnForeground(refresh: () => void) {
  useEffect(() => {
    refresh();
    const subscription = AppState.addEventListener('change', (state) => {
      if (state === 'active') refresh();
    });
    return () => subscription.remove();
  }, [refresh]);
}

/** Loads something from the inbox and reloads it when a notification changes the inbox. */
export function useInbox<T>(load: () => Promise<T>, initial: T): [T, () => void] {
  const [value, setValue] = useState(initial);
  const reload = useCallback(() => {
    load().then(setValue, (error) => console.warn('Inbox could not be read', error));
  }, [load]);
  useOnForeground(reload);
  useEffect(() => {
    const subscription = CleanSlate.addListener('onInboxChanged', reload);
    return () => subscription.remove();
  }, [reload]);
  return [value, reload];
}

export function useCall(): Call {
  const [call, setCall] = useState(() => Calls.getCall());
  useOnForeground(useCallback(() => setCall(Calls.getCall()), []));
  useEffect(() => {
    const subscription = Calls.addListener('onCallChanged', setCall);
    return () => subscription.remove();
  }, []);
  return call;
}
