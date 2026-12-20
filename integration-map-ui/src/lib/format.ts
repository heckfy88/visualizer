/** Formatting helpers. */

export function timeAgo(iso: string | number | Date | undefined | null, now: number = Date.now()): string {
  if (iso === undefined || iso === null) return 'никогда';
  const t = typeof iso === 'number' ? iso : new Date(iso).getTime();
  if (!Number.isFinite(t)) return 'неизвестно';
  const seconds = Math.max(0, Math.round((now - t) / 1000));
  if (seconds < 5) return 'только что';
  if (seconds < 60) return `${seconds} с назад`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} мин назад`;
  const hours = Math.round(minutes / 60);
  if (hours < 48) return `${hours} ч назад`;
  return `${Math.round(hours / 24)} дн. назад`;
}

/** 3000000 -> "3 000 000" (spec style), keeps decimals. */
export function groupNumber(value: unknown): string {
  if (typeof value !== 'number' && typeof value !== 'string') return String(value);
  const n = typeof value === 'number' ? value : Number(value);
  if (!Number.isFinite(n)) return String(value);
  const [int, frac] = String(Math.abs(n) >= 1e21 ? n.toExponential() : n).split('.');
  const sign = int.startsWith('-') ? '-' : '';
  const digits = sign ? int.slice(1) : int;
  const grouped = digits.length > 4 ? digits.replace(/\B(?=(\d{3})+(?!\d))/g, '\u2009') : digits;
  return `${sign}${grouped}${frac ? `.${frac}` : ''}`;
}

/** Russian plural form for a count: pluralWord(5, 'сервис', 'сервиса', 'сервисов') -> "сервисов". */
export function pluralWord(count: number, one: string, few: string, many: string): string {
  const n = Math.abs(Math.trunc(count)) % 100;
  const last = n % 10;
  if (n >= 11 && n <= 14) return many;
  if (last === 1) return one;
  if (last >= 2 && last <= 4) return few;
  return many;
}

/** plural(5, 'сервис', 'сервиса', 'сервисов') -> "5 сервисов". */
export function plural(count: number, one: string, few: string, many: string): string {
  return `${count} ${pluralWord(count, one, few, many)}`;
}

/** "20.12.2026, 14:05" */
export function formatDateTime(value: string | number | Date): string {
  const date = new Date(value);
  if (Number.isNaN(date.getTime())) return String(value);
  return date.toLocaleString('ru-RU', { day: '2-digit', month: '2-digit', year: 'numeric', hour: '2-digit', minute: '2-digit' });
}

export function simpleClassName(fqcn?: string | null): string {
  if (!fqcn) return '';
  const generic = fqcn.indexOf('<');
  const base = generic >= 0 ? fqcn.slice(0, generic) : fqcn;
  const simple = base.slice(base.lastIndexOf('.') + 1);
  if (generic >= 0) {
    const inner = fqcn
      .slice(generic + 1, fqcn.lastIndexOf('>'))
      .split(',')
      .map((part) => simpleClassName(part.trim()))
      .join(', ');
    return `${simple}<${inner}>`;
  }
  return simple;
}

/** "com.x.Foo#bar:41" -> "Foo#bar:41" */
export function shortLocation(location?: string | null): string {
  if (!location) return '';
  const hash = location.indexOf('#');
  if (hash < 0) return simpleClassName(location);
  return simpleClassName(location.slice(0, hash)) + location.slice(hash);
}

export function capitalizeFirst(text: string): string {
  return text ? text.charAt(0).toUpperCase() + text.slice(1) : text;
}

export function lowerFirst(text: string): string {
  if (!text) return text;
  // keep acronyms ("UI", "PAN", "СМС") as they are
  if (text.length > 1 && /\p{Lu}/u.test(text.charAt(1))) return text;
  return text.charAt(0).toLowerCase() + text.slice(1);
}

export function trimDot(text: string): string {
  return text.replace(/[.\s]+$/, '');
}

export function scheduleLabel(schedule?: { cron?: string; fixedDelay?: string; fixedRate?: string } | null): string {
  if (!schedule) return '';
  if (schedule.cron) return `cron ${schedule.cron}`;
  if (schedule.fixedDelay) return `раз в ${humanDuration(schedule.fixedDelay)}`;
  if (schedule.fixedRate) return `раз в ${humanDuration(schedule.fixedRate)}`;
  return 'по расписанию';
}

/** "PT5M" -> "5 мин", "300000" -> "5 мин" */
export function humanDuration(value: string): string {
  const iso = /^P(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)$/i.exec(value);
  let seconds: number | undefined;
  if (iso) seconds = Number(iso[1] ?? 0) * 3600 + Number(iso[2] ?? 0) * 60 + Number(iso[3] ?? 0);
  else if (/^\d+$/.test(value)) seconds = Number(value) / 1000;
  if (seconds === undefined) return value;
  if (seconds % 3600 === 0 && seconds >= 3600) return `${seconds / 3600} ч`;
  if (seconds % 60 === 0 && seconds >= 60) return `${seconds / 60} мин`;
  return `${seconds} с`;
}
