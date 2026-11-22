export function nowUtcIso(): string {
  return new Date().toISOString();
}

export function formatJalaliDate(isoDate: string): string {
  const date = new Date(isoDate);
  return new Intl.DateTimeFormat('fa-IR-u-ca-persian', {
    weekday: 'long',
    day: 'numeric',
    month: 'long',
    year: 'numeric',
  }).format(date);
}

export function formatLocalTime(isoDate: string): string {
  const date = new Date(isoDate);
  return new Intl.DateTimeFormat('fa-IR', {
    hour: '2-digit',
    minute: '2-digit',
    hour12: false,
  }).format(date);
}