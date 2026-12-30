import { StatusBar } from 'expo-status-bar';
import { useCallback, useEffect, useState } from 'react';
import { BackHandler } from 'react-native';
import { SafeAreaProvider } from 'react-native-safe-area-context';

import { CleanSlate } from './modules/clean-slate';
import { useCall } from './src/hooks';
import { AppDrawerScreen } from './src/screens/AppDrawerScreen';
import { CallScreen } from './src/screens/CallScreen';
import { HomeScreen } from './src/screens/HomeScreen';
import { OnboardingScreen } from './src/screens/OnboardingScreen';
import { PeopleScreen } from './src/screens/PeopleScreen';
import { SettingsScreen } from './src/screens/SettingsScreen';
import { ThreadScreen } from './src/screens/ThreadScreen';

export type Route =
  | { name: 'apps' }
  | { name: 'people' }
  | { name: 'thread'; key: string; person: string }
  | { name: 'settings' }
  | { name: 'setup' };

export default function App() {
  // Screens stacked on top of Home. A launcher has one root that Back can never leave, so a
  // plain list is all the navigation it needs.
  const [stack, setStack] = useState<Route[]>(() =>
    CleanSlate.getSettings().onboardingDone ? [] : [{ name: 'setup' }]
  );
  const call = useCall();
  const [callHidden, setCallHidden] = useState(false);
  const showCall = call.status !== 'idle' && !callHidden;

  const push = useCallback((route: Route) => setStack((s) => [...s, route]), []);
  const pop = useCallback(() => setStack((s) => s.slice(0, -1)), []);

  // Each new call, and a ringing one in particular, opens the call screen again.
  useEffect(() => {
    if (call.status === 'idle' || call.status === 'incoming') setCallHidden(false);
  }, [call.status]);

  useEffect(() => {
    const home = CleanSlate.addListener('onHomePressed', () => {
      setStack([]);
      setCallHidden(true);
    });
    return () => home.remove();
  }, []);

  useEffect(() => {
    const back = BackHandler.addEventListener('hardwareBackPress', () => {
      if (showCall) setCallHidden(true);
      else pop();
      return true;
    });
    return () => back.remove();
  }, [showCall, pop]);

  const route = stack.at(-1);
  let screen;
  if (showCall) {
    screen = <CallScreen call={call} onHide={() => setCallHidden(true)} />;
  } else if (route?.name === 'apps') {
    screen = <AppDrawerScreen onBack={pop} />;
  } else if (route?.name === 'people') {
    screen = <PeopleScreen onBack={pop} onOpen={(key, person) => push({ name: 'thread', key, person })} />;
  } else if (route?.name === 'thread') {
    screen = <ThreadScreen key={route.key} contactKey={route.key} person={route.person} onBack={pop} />;
  } else if (route?.name === 'settings') {
    screen = <SettingsScreen onBack={pop} onSetup={() => push({ name: 'setup' })} />;
  } else if (route?.name === 'setup') {
    screen = <OnboardingScreen onDone={pop} />;
  } else {
    screen = <HomeScreen call={call} onShowCall={() => setCallHidden(false)} onOpen={push} />;
  }

  return (
    <SafeAreaProvider>
      <StatusBar style="light" />
      {screen}
    </SafeAreaProvider>
  );
}
