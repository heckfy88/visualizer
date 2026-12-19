/** Formatting helpers. */

export function timeAgo(iso: string | number | Date | undefined | null, now: number = Date.now()): string {
  if (iso === undefined || iso === null) return 'never';
  const t = typeof iso === 'number' ? iso : new Date(iso).getTime();
  if (!Number.isFinite(t)) return 'unknown';
  const seconds = Math.max(0, Math.round((now - t) / 1000));
  if (seconds < 5) return 'just now';
  if (seconds < 60) return `${seconds} s ago`;
  const minutes = Math.round(seconds / 60);
  if (minutes < 60) return `${minutes} min ago`;
  const hours = Math.round(minutes / 60);
  if (hours < 48) return `${hours} h ago`;
  return `${Math.round(hours / 24)} d ago`;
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

export function plural(count: number, one: string, many?: string): string {
  return `${count} ${count === 1 ? one : many ?? `${one}s`}`;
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
  // keep acronyms ("UI", "PAN") as they are
  if (text.length > 1 && text.charAt(1) === text.charAt(1).toUpperCase() && /[A-Z]/.test(text.charAt(1))) return text;
  return text.charAt(0).toLowerCase() + text.slice(1);
}

export function trimDot(text: string): string {
  return text.replace(/[.\s]+$/, '');
}

export function scheduleLabel(schedule?: { cron?: string; fixedDelay?: string; fixedRate?: string } | null): string {
  if (!schedule) return '';
  if (schedule.cron) return `cron ${schedule.cron}`;
  if (schedule.fixedDelay) return `every ${humanDuration(schedule.fixedDelay)}`;
  if (schedule.fixedRate) return `every ${humanDuration(schedule.fixedRate)}`;
  return 'scheduled';
}

/** "PT5M" -> "5 min", "300000" -> "5 min" */
export function humanDuration(value: string): string {
  const iso = /^P(?:T(?:(\d+)H)?(?:(\d+)M)?(?:(\d+(?:\.\d+)?)S)?)$/i.exec(value);
  let seconds: number | undefined;
  if (iso) seconds = Number(iso[1] ?? 0) * 3600 + Number(iso[2] ?? 0) * 60 + Number(iso[3] ?? 0);
  else if (/^\d+$/.test(value)) seconds = Number(value) / 1000;
  if (seconds === undefined) return value;
  if (seconds % 3600 === 0 && seconds >= 3600) return `${seconds / 3600} h`;
  if (seconds % 60 === 0 && seconds >= 60) return `${seconds / 60} min`;
  return `${seconds} s`;
}
