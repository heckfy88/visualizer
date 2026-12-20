import {
  CircleCheck,
  CircleDashed,
  CircleSlash,
  Clock,
  Globe,
  Info,
  OctagonAlert,
  Radio,
  ShieldAlert,
  TriangleAlert,
  type LucideIcon,
} from 'lucide-react';
import type { ButtonHTMLAttributes, ReactNode } from 'react';
import type { AriaLabelConfig } from '@xyflow/react';
import type { ContractFinding, IssueCode, LinkStatus, OperationKind, Part, ResolvedBy, Severity } from '../../api/types';

export function cx(...classes: (string | false | null | undefined)[]): string {
  return classes.filter(Boolean).join(' ');
}

// ------------------------------------------------------------------ statuses

/** label: short badge text; title: the full name (tooltips, screen readers). */
export const STATUS_META: Record<LinkStatus, { label: string; title: string; icon: LucideIcon; text: string; bg: string; ring: string }> = {
  OK: {
    label: 'OK',
    title: 'Связь в порядке',
    icon: CircleCheck,
    text: 'text-slate-600 dark:text-slate-300',
    bg: 'bg-slate-100 dark:bg-slate-800',
    ring: 'ring-slate-200 dark:ring-slate-700',
  },
  MISMATCH: {
    label: 'Расхождение',
    title: 'Расхождение контракта',
    icon: TriangleAlert,
    text: 'text-amber-700 dark:text-amber-300',
    bg: 'bg-amber-50 dark:bg-amber-400/10',
    ring: 'ring-amber-200 dark:ring-amber-400/30',
  },
  BROKEN: {
    label: 'Нет эндпоинта',
    title: 'Нет такого эндпоинта',
    icon: CircleSlash,
    text: 'text-red-700 dark:text-red-300',
    bg: 'bg-red-50 dark:bg-red-400/10',
    ring: 'ring-red-200 dark:ring-red-400/30',
  },
  UNRESOLVED: {
    label: 'Не определено',
    title: 'URL или топик не определён',
    icon: CircleDashed,
    text: 'text-red-700 dark:text-red-300',
    bg: 'bg-red-50 dark:bg-red-400/10',
    ring: 'ring-red-200 dark:ring-red-400/30',
  },
  EXTERNAL: {
    label: 'Внешняя',
    title: 'Вызов внешней системы',
    icon: Globe,
    text: 'text-zinc-600 dark:text-zinc-300',
    bg: 'bg-zinc-100 dark:bg-zinc-800',
    ring: 'ring-zinc-200 dark:ring-zinc-700',
  },
};

export const STATUS_STROKE: Record<LinkStatus, string> = {
  OK: 'var(--edge-ok)',
  MISMATCH: 'var(--edge-mismatch)',
  BROKEN: 'var(--edge-broken)',
  UNRESOLVED: 'var(--edge-broken)',
  EXTERNAL: 'var(--edge-external)',
};

export function StatusBadge({ status, compact = false, label }: { status: LinkStatus; compact?: boolean; label?: string }) {
  const meta = STATUS_META[status];
  const Icon = meta.icon;
  return (
    <span
      className={cx(
        'inline-flex items-center gap-1 rounded-md px-1.5 py-0.5 text-[11px] font-medium ring-1 ring-inset whitespace-nowrap',
        meta.text,
        meta.bg,
        meta.ring,
      )}
      title={meta.title}
    >
      <Icon className="size-3 shrink-0" aria-hidden />
      {compact ? <span className="sr-only">{meta.title}</span> : label ?? meta.label}
    </span>
  );
}

export const SEVERITY_META: Record<Severity, { label: string; icon: LucideIcon; text: string; bg: string; ring: string; dot: string }> = {
  ERROR: {
    label: 'Ошибка',
    icon: OctagonAlert,
    text: 'text-red-700 dark:text-red-300',
    bg: 'bg-red-50 dark:bg-red-400/10',
    ring: 'ring-red-200 dark:ring-red-400/30',
    dot: 'bg-red-600 dark:bg-red-400',
  },
  WARN: {
    label: 'Предупреждение',
    icon: TriangleAlert,
    text: 'text-amber-700 dark:text-amber-300',
    bg: 'bg-amber-50 dark:bg-amber-400/10',
    ring: 'ring-amber-200 dark:ring-amber-400/30',
    dot: 'bg-amber-500 dark:bg-amber-400',
  },
  INFO: {
    label: 'Инфо',
    icon: Info,
    text: 'text-slate-600 dark:text-slate-300',
    bg: 'bg-slate-100 dark:bg-slate-800',
    ring: 'ring-slate-200 dark:ring-slate-700',
    dot: 'bg-slate-400 dark:bg-slate-500',
  },
};

export function SeverityIcon({ severity, className = 'size-3.5' }: { severity: Severity; className?: string }) {
  const meta = SEVERITY_META[severity];
  const Icon = meta.icon;
  return <Icon className={cx(className, meta.text, 'shrink-0')} aria-label={meta.label} />;
}

export function SeverityBadge({ severity, count, label }: { severity: Severity; count?: number; label?: string }) {
  const meta = SEVERITY_META[severity];
  const Icon = meta.icon;
  return (
    <span
      className={cx(
        'inline-flex items-center gap-1 rounded-md px-1.5 py-0.5 text-[11px] font-medium ring-1 ring-inset whitespace-nowrap',
        meta.text,
        meta.bg,
        meta.ring,
      )}
    >
      <Icon className="size-3" aria-hidden />
      {count !== undefined ? count : null}
      {label ? <span>{label}</span> : count === undefined ? <span>{meta.label}</span> : null}
    </span>
  );
}

export function SensitiveBadge({ label = 'Чувствительные данные' }: { label?: string }) {
  return (
    <span className="inline-flex items-center gap-1 rounded-md bg-violet-50 px-1.5 py-0.5 text-[11px] font-medium whitespace-nowrap text-violet-700 ring-1 ring-violet-200 ring-inset dark:bg-violet-400/10 dark:text-violet-300 dark:ring-violet-400/30">
      <ShieldAlert className="size-3" aria-hidden />
      {label}
    </span>
  );
}

// ------------------------------------------------------------------ operation kinds

export const KIND_LABEL: Record<OperationKind, string> = {
  REST_IN: 'Эндпоинт',
  REST_OUT: 'Вызов',
  KAFKA_IN: 'Читает топик',
  KAFKA_OUT: 'Пишет в топик',
  SCHEDULED: 'Задача по расписанию',
};

/** Titles of issue codes (the code itself stays in the API and in tooltips). */
export const ISSUE_LABEL: Record<IssueCode, string> = {
  ENDPOINT_NOT_FOUND: 'Эндпоинт не найден',
  CONTRACT_MISMATCH: 'Расхождение контракта',
  NO_PRODUCER: 'Никто не пишет в топик',
  NO_CONSUMER: 'Никто не читает топик',
  SENSITIVE_TO_EXTERNAL: 'Чувствительные данные во внешнюю систему',
  NO_KNOWN_CALLER: 'Никто не вызывает',
  SERVICE_UNREACHABLE: 'Сервис недоступен',
  UNRESOLVED_TOPIC: 'Топик не определён',
  UNRESOLVED_URL: 'URL не определён',
  ANNOTATION_MISMATCH: 'Аннотация расходится с кодом',
  UNKNOWN_PAYLOAD: 'Неизвестный формат сообщения',
  TRIGGERS_INCOMPLETE: 'Неполные данные о вызовах',
  SCAN_FAILED: 'Ошибка сканирования',
};

export function issueLabel(code: string): string {
  return ISSUE_LABEL[code as IssueCode] ?? code.replace(/_/g, ' ');
}

export const PROBLEM_LABEL: Record<ContractFinding['problem'], string> = {
  MISSING_FIELD: 'нет поля',
  TYPE_MISMATCH: 'другой тип',
  UNKNOWN_ENUM_VALUES: 'неизвестные значения',
};

export const PART_LABEL: Record<Part, string> = {
  REQUEST: 'запрос',
  RESPONSE: 'ответ',
  PAYLOAD: 'сообщение',
  PARAM: 'параметр',
};

/** How a send's topic was found. */
export const RESOLVED_BY_LABEL: Record<ResolvedBy, string> = {
  CONSTANT: 'константа в коде',
  BEAN_FIELD: 'поле бина (@Value)',
  CONFIG_PROPERTIES: '@ConfigurationProperties',
  STATIC_FIELD: 'статическое поле',
  ANNOTATION: '@IntegrationInfo',
  UNRESOLVED: 'не определён',
};

/** Where a REST parameter goes. */
export const PARAM_IN_LABEL: Record<string, string> = { path: 'в пути', query: 'query', header: 'заголовок', cookie: 'cookie' };

/** Russian labels for the React Flow controls and minimap. */
export const FLOW_ARIA_LABELS: Partial<AriaLabelConfig> = {
  'node.a11yDescription.default': 'Нажмите Enter или пробел, чтобы открыть подробности.',
  'node.a11yDescription.keyboardDisabled': 'Нажмите Enter или пробел, чтобы открыть подробности.',
  'node.a11yDescription.ariaLiveMessage': ({ direction, x, y }) => `Узел сдвинут: ${direction}. Новая позиция: x ${x}, y ${y}`,
  'edge.a11yDescription.default': 'Нажмите Enter или пробел, чтобы выбрать связь.',
  'controls.ariaLabel': 'Управление',
  'controls.interactive.ariaLabel': 'Переключить интерактивность',
  'handle.ariaLabel': 'Точка соединения',
  'controls.zoomIn.ariaLabel': 'Приблизить',
  'controls.zoomOut.ariaLabel': 'Отдалить',
  'controls.fitView.ariaLabel': 'Показать всё',
  'minimap.ariaLabel': 'Мини-карта',
};

const METHOD_STYLE: Record<string, string> = {
  GET: 'text-sky-700 bg-sky-50 ring-sky-200 dark:text-sky-300 dark:bg-sky-400/10 dark:ring-sky-400/25',
  POST: 'text-emerald-700 bg-emerald-50 ring-emerald-200 dark:text-emerald-300 dark:bg-emerald-400/10 dark:ring-emerald-400/25',
  PUT: 'text-indigo-700 bg-indigo-50 ring-indigo-200 dark:text-indigo-300 dark:bg-indigo-400/10 dark:ring-indigo-400/25',
  PATCH: 'text-indigo-700 bg-indigo-50 ring-indigo-200 dark:text-indigo-300 dark:bg-indigo-400/10 dark:ring-indigo-400/25',
  DELETE: 'text-rose-700 bg-rose-50 ring-rose-200 dark:text-rose-300 dark:bg-rose-400/10 dark:ring-rose-400/25',
};

export function MethodBadge({ method }: { method: string }) {
  return (
    <span
      className={cx(
        'inline-flex min-w-[2.6rem] justify-center rounded px-1 py-px font-mono text-[10px] font-semibold ring-1 ring-inset',
        METHOD_STYLE[method] ?? 'bg-slate-100 text-slate-700 ring-slate-200 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-700',
      )}
    >
      {method}
    </span>
  );
}

export function KindBadge({ kind, method }: { kind: OperationKind; method?: string }) {
  if ((kind === 'REST_IN' || kind === 'REST_OUT') && method) return <MethodBadge method={method} />;
  const Icon = kind === 'SCHEDULED' ? Clock : Radio;
  const label = kind === 'KAFKA_IN' ? 'читает' : kind === 'KAFKA_OUT' ? 'пишет' : 'задача';
  return (
    <span className="inline-flex min-w-[2.6rem] items-center justify-center gap-0.5 rounded bg-slate-100 px-1 py-px font-mono text-[10px] font-semibold text-slate-600 ring-1 ring-slate-200 ring-inset dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-700">
      <Icon className="size-2.5" aria-hidden />
      {label}
    </span>
  );
}

// ------------------------------------------------------------------ primitives

export function Button({
  children,
  variant = 'secondary',
  size = 'sm',
  className,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { variant?: 'primary' | 'secondary' | 'ghost'; size?: 'xs' | 'sm' }) {
  return (
    <button
      type="button"
      className={cx(
        'inline-flex items-center justify-center gap-1.5 rounded-md font-medium transition-colors duration-150 disabled:cursor-not-allowed disabled:opacity-50',
        size === 'xs' ? 'h-6 px-2 text-xs' : 'h-8 px-3 text-[13px]',
        variant === 'primary' && 'bg-blue-600 text-white shadow-sm hover:bg-blue-700 dark:bg-blue-500 dark:hover:bg-blue-400 dark:text-slate-950',
        variant === 'secondary' &&
          'border border-slate-200 bg-white text-slate-700 shadow-xs hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-200 dark:hover:bg-slate-800',
        variant === 'ghost' && 'text-slate-600 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-300 dark:hover:bg-slate-800 dark:hover:text-white',
        className,
      )}
      {...rest}
    >
      {children}
    </button>
  );
}

export function IconButton({
  label,
  children,
  className,
  active,
  ...rest
}: ButtonHTMLAttributes<HTMLButtonElement> & { label: string; active?: boolean }) {
  return (
    <button
      type="button"
      aria-label={label}
      title={label}
      className={cx(
        'inline-flex size-8 items-center justify-center rounded-md text-slate-500 transition-colors duration-150 hover:bg-slate-100 hover:text-slate-900 dark:text-slate-400 dark:hover:bg-slate-800 dark:hover:text-white',
        active && 'bg-slate-100 text-slate-900 dark:bg-slate-800 dark:text-white',
        className,
      )}
      {...rest}
    >
      {children}
    </button>
  );
}

export function Switch({
  checked,
  onChange,
  label,
  hint,
  icon,
}: {
  checked: boolean;
  onChange: (value: boolean) => void;
  label: string;
  hint?: string;
  icon?: ReactNode;
}) {
  return (
    <label className="group flex cursor-pointer items-center justify-between gap-3 rounded-md px-2 py-1.5 hover:bg-slate-100/70 dark:hover:bg-slate-800/60" title={hint}>
      <span className="flex min-w-0 items-center gap-2 text-[13px] text-slate-700 dark:text-slate-200">
        {icon}
        <span className="truncate">{label}</span>
      </span>
      <span className="relative inline-flex shrink-0">
        <input type="checkbox" className="peer sr-only" checked={checked} onChange={(e) => onChange(e.target.checked)} />
        <span className="h-[18px] w-8 rounded-full bg-slate-300 transition-colors duration-200 peer-checked:bg-blue-600 peer-focus-visible:outline-2 peer-focus-visible:outline-offset-2 peer-focus-visible:outline-blue-600 dark:bg-slate-700 dark:peer-checked:bg-blue-500" />
        <span className="absolute top-[2px] left-[2px] size-[14px] rounded-full bg-white shadow transition-transform duration-200 peer-checked:translate-x-[14px]" />
      </span>
    </label>
  );
}

export function Kbd({ children }: { children: ReactNode }) {
  return (
    <kbd className="inline-flex h-5 min-w-5 items-center justify-center rounded border border-slate-200 bg-slate-50 px-1 font-sans text-[10px] font-medium text-slate-500 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-400">
      {children}
    </kbd>
  );
}

export function Chip({ children, title, className }: { children: ReactNode; title?: string; className?: string }) {
  return (
    <span
      title={title}
      className={cx(
        'inline-flex items-center gap-1 rounded bg-slate-100 px-1.5 py-px text-[11px] whitespace-nowrap text-slate-600 dark:bg-slate-800 dark:text-slate-300',
        className,
      )}
    >
      {children}
    </span>
  );
}

export function TeamDot({ color, className }: { color: string; className?: string }) {
  return <span className={cx('inline-block size-2.5 shrink-0 rounded-full ring-1 ring-black/10 dark:ring-white/10', className)} style={{ background: color }} />;
}

export function Mono({ children, className, title }: { children: ReactNode; className?: string; title?: string }) {
  return (
    <span title={title} className={cx('font-mono text-[12px]', className)}>
      {children}
    </span>
  );
}

export function Skeleton({ className }: { className?: string }) {
  return <div className={cx('im-skeleton rounded-md', className)} />;
}

export function EmptyState({ icon, title, children, action }: { icon?: ReactNode; title: string; children?: ReactNode; action?: ReactNode }) {
  return (
    <div className="flex h-full w-full items-center justify-center p-8">
      <div className="max-w-md text-center">
        {icon ? <div className="mx-auto mb-4 flex size-12 items-center justify-center rounded-xl bg-slate-100 text-slate-500 dark:bg-slate-800 dark:text-slate-400">{icon}</div> : null}
        <h2 className="text-base font-semibold text-slate-900 dark:text-slate-100">{title}</h2>
        {children ? <div className="mt-2 text-sm leading-relaxed text-slate-600 dark:text-slate-400">{children}</div> : null}
        {action ? <div className="mt-5 flex justify-center gap-2">{action}</div> : null}
      </div>
    </div>
  );
}

export function SectionTitle({ children, right }: { children: ReactNode; right?: ReactNode }) {
  return (
    <div className="mb-2 flex items-center justify-between gap-2">
      <h3 className="text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">{children}</h3>
      {right}
    </div>
  );
}
