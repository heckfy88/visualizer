import {
  CircleDashed,
  CircleSlash,
  Eye,
  EyeOff,
  Globe,
  Layers,
  ListFilter,
  MonitorSmartphone,
  PanelLeftClose,
  PanelLeftOpen,
  Radio,
  ShieldAlert,
  TriangleAlert,
  Wrench,
} from 'lucide-react';
import { useState, type ReactNode } from 'react';
import type { GraphIndex } from '../lib/graphIndex';
import { DEFAULT_FILTERS, filtersAreDefault, useUrlState, type Filters } from '../state/url';
import { cx, IconButton, Skeleton, Switch, TeamDot } from './common/ui';

function Group({ title, children, right }: { title: string; children: ReactNode; right?: ReactNode }) {
  return (
    <div className="px-3 py-3">
      <div className="mb-1.5 flex items-center justify-between px-2">
        <h3 className="text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">{title}</h3>
        {right}
      </div>
      {children}
    </div>
  );
}

function Check({ checked, onChange, children, onOnly }: { checked: boolean; onChange: (v: boolean) => void; children: ReactNode; onOnly?: () => void }) {
  return (
    <div className="group flex items-center rounded-md hover:bg-slate-100/70 dark:hover:bg-slate-800/60">
      <label className="flex min-w-0 flex-1 cursor-pointer items-center gap-2 px-2 py-1.5 text-[13px] text-slate-700 dark:text-slate-200">
        <input
          type="checkbox"
          checked={checked}
          onChange={(e) => onChange(e.target.checked)}
          className="size-3.5 shrink-0 rounded border-slate-300 accent-blue-600 dark:border-slate-600"
        />
        <span className={cx('flex min-w-0 items-center gap-2 truncate', !checked && 'opacity-50')}>{children}</span>
      </label>
      {onOnly ? (
        <button
          type="button"
          onClick={onOnly}
          className="mr-1 hidden rounded px-1.5 py-0.5 text-[11px] text-slate-500 group-hover:block hover:bg-slate-200 hover:text-slate-800 focus-visible:block dark:hover:bg-slate-700 dark:hover:text-white"
        >
          только
        </button>
      ) : null}
    </div>
  );
}

function LegendLine({ dash, color, label, width = 1.6, children }: { dash?: string; color: string; label: string; width?: number; children?: ReactNode }) {
  return (
    <div className="flex items-center gap-2 py-0.5 text-[12px] text-slate-600 dark:text-slate-300">
      <svg width="34" height="10" aria-hidden className="shrink-0">
        <line x1="1" y1="5" x2="27" y2="5" stroke={color} strokeWidth={width} strokeDasharray={dash} strokeLinecap="round" />
        <path d="M27 1.5 L33 5 L27 8.5 Z" fill={color} />
      </svg>
      <span className="flex items-center gap-1">
        {children}
        {label}
      </span>
    </div>
  );
}

function Legend() {
  return (
    <div className="space-y-2.5 px-5 py-4 text-[12px]">
      <div>
        <div className="mb-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">Линии</div>
        <LegendLine color="var(--edge-rest)" label="REST-вызов" />
        <LegendLine color="var(--edge-kafka)" dash="6 5" label="сообщение Kafka" />
        <LegendLine color="var(--edge-schedule)" dash="1.5 5" label="продолжение по расписанию" />
        <LegendLine color="var(--edge-channel)" dash="2 4" label="из каналов (веб, приложение)" />
        <LegendLine color="var(--edge-possible)" width={1} label="возможный вызов" />
      </div>
      <div>
        <div className="mb-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">Статус</div>
        <LegendLine color="var(--edge-broken)" label="не найден / не определён">
          <CircleSlash className="size-3 text-red-600 dark:text-red-400" />
        </LegendLine>
        <LegendLine color="var(--edge-mismatch)" label="расхождение контракта">
          <TriangleAlert className="size-3 text-amber-600 dark:text-amber-400" />
        </LegendLine>
        <LegendLine color="var(--edge-sensitive)" width={2.4} label="чувствительные данные">
          <ShieldAlert className="size-3 text-violet-600 dark:text-violet-400" />
        </LegendLine>
      </div>
      <div>
        <div className="mb-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">Узлы</div>
        <div className="grid grid-cols-2 gap-x-2 gap-y-1 text-slate-600 dark:text-slate-300">
          <span className="flex items-center gap-1.5">
            <span className="h-3 w-4 rounded-sm border border-slate-300 bg-white dark:border-slate-600 dark:bg-slate-800" /> сервис
          </span>
          <span className="flex items-center gap-1.5">
            <Radio className="size-3 text-slate-400" /> топик
          </span>
          <span className="flex items-center gap-1.5">
            <Globe className="size-3 text-slate-400" /> внешняя
          </span>
          <span className="flex items-center gap-1.5">
            <CircleDashed className="size-3 text-red-500" /> не найдено
          </span>
          <span className="flex items-center gap-1.5">
            <MonitorSmartphone className="size-3 text-blue-500" /> каналы
          </span>
          <span className="flex items-center gap-1.5">
            <span className="h-3 w-4 rounded-sm border border-dashed border-slate-400" /> нет данных
          </span>
        </div>
      </div>
    </div>
  );
}

const COLLAPSE_KEY = 'im-left-collapsed';

export function LeftPanel({ index }: { index?: GraphIndex }) {
  const url = useUrlState();
  const f = url.filters;
  const [collapsed, setCollapsed] = useState(() => {
    try {
      return localStorage.getItem(COLLAPSE_KEY) === '1';
    } catch {
      return false;
    }
  });
  const toggle = () => {
    setCollapsed((c) => {
      try {
        localStorage.setItem(COLLAPSE_KEY, c ? '0' : '1');
      } catch {
        // ignore
      }
      return !c;
    });
  };
  const set = (patch: Partial<Filters>) => url.setFilters({ ...f, ...patch });

  if (collapsed) {
    return (
      <aside className="flex w-12 shrink-0 flex-col items-center gap-1 border-r border-slate-200 bg-white py-2 dark:border-slate-800 dark:bg-[#0f141d]" aria-label="Фильтры (свёрнуты)">
        <IconButton label="Показать фильтры" onClick={toggle}>
          <PanelLeftOpen className="size-4" />
        </IconButton>
        {!filtersAreDefault(f) ? <span className="mt-1 size-2 rounded-full bg-blue-600 dark:bg-blue-400" title="Фильтры включены" /> : null}
      </aside>
    );
  }

  const teamCounts = new Map<string, number>();
  for (const s of index?.graph.services ?? []) if (s.team) teamCounts.set(s.team, (teamCounts.get(s.team) ?? 0) + 1);

  return (
    <aside className="flex w-[264px] shrink-0 flex-col border-r border-slate-200 bg-white dark:border-slate-800 dark:bg-[#0f141d]" aria-label="Фильтры">
      <div className="flex h-11 shrink-0 items-center justify-between border-b border-slate-200 pr-2 pl-5 dark:border-slate-800">
        <span className="flex items-center gap-1.5 text-[13px] font-semibold text-slate-800 dark:text-slate-100">
          <ListFilter className="size-4 text-slate-400" /> Фильтры
        </span>
        <div className="flex items-center gap-1">
          {!filtersAreDefault(f) ? (
            <button type="button" onClick={() => url.setFilters(DEFAULT_FILTERS)} className="rounded px-1.5 py-0.5 text-[12px] font-medium text-blue-600 hover:bg-blue-50 dark:text-blue-400 dark:hover:bg-blue-500/10">
              Сбросить
            </button>
          ) : null}
          <IconButton label="Скрыть фильтры" onClick={toggle} className="size-7">
            <PanelLeftClose className="size-4" />
          </IconButton>
        </div>
      </div>
      <div className="min-h-0 flex-1 overflow-y-auto">
        <Group
          title="Команды"
          right={
            f.hiddenTeams.size ? (
              <button type="button" className="text-[11px] font-medium text-blue-600 hover:underline dark:text-blue-400" onClick={() => set({ hiddenTeams: new Set() })}>
                все
              </button>
            ) : undefined
          }
        >
          {index ? (
            index.teams.map((team) => (
              <Check
                key={team}
                checked={!f.hiddenTeams.has(team)}
                onChange={(v) => {
                  const next = new Set(f.hiddenTeams);
                  if (v) next.delete(team);
                  else next.add(team);
                  set({ hiddenTeams: next });
                }}
                onOnly={() => set({ hiddenTeams: new Set(index.teams.filter((t) => t !== team)) })}
              >
                <TeamDot color={index.teamColor(team)} />
                <span className="truncate">{team}</span>
                <span className="ml-auto text-[11px] text-slate-500 tabular-nums dark:text-slate-400">{teamCounts.get(team)}</span>
              </Check>
            ))
          ) : (
            <div className="space-y-2 px-2 py-1">
              {[1, 2, 3, 4, 5].map((i) => (
                <Skeleton key={i} className="h-3.5 w-32" />
              ))}
            </div>
          )}
        </Group>
        <Group title="Связи">
          <Check checked={f.rest} onChange={(v) => set({ rest: v })}>
            REST
          </Check>
          <Check checked={f.kafka} onChange={(v) => set({ kafka: v })}>
            Kafka
          </Check>
        </Group>
        <Group title="Аудитория">
          <Check checked={f.ui} onChange={(v) => set({ ui: v })}>
            <MonitorSmartphone className="size-3.5 text-slate-400" /> Для UI
          </Check>
          <Check checked={f.internal} onChange={(v) => set({ internal: v })}>
            <Layers className="size-3.5 text-slate-400" /> Внутренние
          </Check>
          <Check checked={f.external} onChange={(v) => set({ external: v })}>
            <Globe className="size-3.5 text-slate-400" /> Внешние
          </Check>
        </Group>
        <Group title="Вид">
          <Switch checked={f.technical} onChange={(v) => set({ technical: v })} label="Служебные операции" hint="Админ-эндпоинты, сброс кэша, повторная отправка сообщений" icon={<Wrench className="size-3.5 text-slate-400" />} />
          <Switch checked={f.fold} onChange={(v) => set({ fold: v })} label="Сворачивать хабы" hint="Показывать хабы (например, product-catalog) плашками на вызывающих сервисах" icon={<Layers className="size-3.5 text-slate-400" />} />
          <Switch checked={f.issuesOnly} onChange={(v) => set({ issuesOnly: v })} label="Только проблемы" icon={f.issuesOnly ? <EyeOff className="size-3.5 text-slate-400" /> : <Eye className="size-3.5 text-slate-400" />} />
          <Switch checked={f.sensitive} onChange={(v) => set({ sensitive: v })} label="Чувствительные данные" icon={<ShieldAlert className="size-3.5 text-violet-500" />} />
        </Group>
        <div className="border-t border-slate-100 dark:border-slate-800">
          <Legend />
        </div>
      </div>
    </aside>
  );
}
