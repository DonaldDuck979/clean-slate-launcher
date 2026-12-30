export function clock(date: Date): string {
  return date.toLocaleTimeString([], { hour: 'numeric', minute: '2-digit' });
}

export function duration(minutes: number): string {
  const hours = Math.floor(minutes / 60);
  const rest = minutes % 60;
  if (hours === 0) return `${rest}m`;
  return rest === 0 ? `${hours}h` : `${hours}h ${rest}m`;
}

/** Shows minutes after midnight as a clock time. */
export function timeOfDay(minutes: number): string {
  return clock(new Date(2000, 0, 1, Math.floor(minutes / 60), minutes % 60));
}

/** Today as a time, this week as a weekday, anything older as a date. */
export function when(timestamp: number): string {
  const date = new Date(timestamp);
  const now = new Date();
  if (date.toDateString() === now.toDateString()) return clock(date);
  const days = (now.getTime() - timestamp) / 86_400_000;
  if (days < 6) return date.toLocaleDateString([], { weekday: 'short' });
  return date.toLocaleDateString([], { month: 'short', day: 'numeric' });
}
