import { Map as MapIcon, Monitor, Moon, RefreshCw, Search, Sun, Table2, Workflow } from 'lucide-react';
import type { View } from '../lib/router';
import { timeAgo } from '../lib/format';
import { useData, useNow } from '../state/data';
import { useUrlState } from '../state/url';
import type { ThemePreference } from '../state/theme';
import { cx, IconButton, Kbd, SEVERITY_META, Skeleton } from './common/ui';

const VIEWS: { id: View; label: string; icon: typeof MapIcon; key: string }[] = [
  { id: 'map', label: 'Map', icon: MapIcon, key: '1' },
  { id: 'process', label: 'Process', icon: Workflow, key: '2' },
  { id: 'table', label: 'Table', icon: Table2, key: '3' },
];

export function Logo() {
  return (
    <svg viewBox="0 0 32 32" className="size-7 shrink-0" aria-hidden>
      <rect width="32" height="32" rx="8" className="fill-blue-600 dark:fill-blue-500" />
      <path d="M10 11 L22 9 M10 11 L16 22 M22 9 L16 22" stroke="white" strokeWidth="1.6" fill="none" opacity="0.85" />
      <circle cx="10" cy="11" r="3.2" fill="white" />
      <circle cx="22" cy="9" r="3.2" fill="white" />
      <circle cx="16" cy="22" r="3.2" fill="white" />
    </svg>
  );
}

export function TopBar({
  onSearch,
  theme,
  onTheme,
}: {
  onSearch: () => void;
  theme: { preference: ThemePreference; resolved: 'light' | 'dark' };
  onTheme: () => void;
}) {
  const { graph, refresh, refreshing, fetchedAt, error } = useData();
  const url = useUrlState();
  const now = useNow(1000);
  const stats = graph?.stats;
  const issueTotal = stats ? stats.issuesBySeverity.ERROR + stats.issuesBySeverity.WARN + stats.issuesBySeverity.INFO : 0;
  const ThemeIcon = theme.preference === 'system' ? Monitor : theme.preference === 'dark' ? Moon : Sun;
  const switchView = (view: View) => url.update({}, { view });

  return (
    <header className="flex h-14 shrink-0 items-center gap-4 border-b border-slate-200 bg-white px-4 dark:border-slate-800 dark:bg-[#0f141d]">
      <div className="flex items-center gap-2.5">
        <Logo />
        <div className="leading-tight whitespace-nowrap">
          <div className="text-[14px] font-semibold tracking-tight text-slate-900 dark:text-white">Integration Map</div>
          <div className="text-[11px] text-slate-500 dark:text-slate-400">Card process</div>
        </div>
      </div>

      <nav className="flex items-center rounded-lg bg-slate-100 p-0.5 dark:bg-slate-800/80" aria-label="Views">
        {VIEWS.map((v) => {
          const Icon = v.icon;
          const active = url.view === v.id;
          return (
            <button
              key={v.id}
              type="button"
              onClick={() => switchView(v.id)}
              className={cx(
                'flex h-8 items-center gap-1.5 rounded-md px-3 text-[13px] font-medium transition-all duration-150',
                active ? 'bg-white text-slate-900 shadow-sm dark:bg-slate-700 dark:text-white' : 'text-slate-600 hover:text-slate-900 dark:text-slate-400 dark:hover:text-white',
              )}
              aria-current={active ? 'page' : undefined}
              title={`${v.label} (${v.key})`}
            >
              <Icon className="size-4" aria-hidden />
              {v.label}
            </button>
          );
        })}
      </nav>

      <button
        type="button"
        onClick={onSearch}
        className="flex h-9 w-full max-w-[380px] min-w-[180px] items-center gap-2 rounded-lg border border-slate-200 bg-slate-50 px-3 text-left text-[13px] text-slate-500 transition-colors hover:border-slate-300 hover:bg-white dark:border-slate-700 dark:bg-slate-900 dark:text-slate-400 dark:hover:border-slate-600"
        aria-label="Search (Ctrl K or /)"
      >
        <Search className="size-4 shrink-0" aria-hidden />
        <span className="flex-1 truncate">Search services, endpoints, topics, fields…</span>
        <span className="hidden items-center gap-0.5 sm:flex">
          <Kbd>⌘</Kbd>
          <Kbd>K</Kbd>
        </span>
      </button>

      <div className="ml-auto flex items-center gap-2">
        {stats ? (
          <div className="hidden items-center gap-2 text-[12px] whitespace-nowrap text-slate-600 lg:flex dark:text-slate-300" aria-live="polite">
            <span className={cx('size-2 rounded-full', error ? 'bg-red-500' : stats.servicesUp === stats.servicesConfigured ? 'bg-emerald-500' : 'bg-amber-500')} aria-hidden />
            <span className="tabular-nums">
              <span className="font-medium text-slate-900 dark:text-white">
                {stats.servicesUp}/{stats.servicesConfigured}
              </span>{' '}
              services · <span className="font-medium text-slate-900 dark:text-white">{stats.links}</span> links ·{' '}
            </span>
            <button
              type="button"
              onClick={() => url.update({ issues: url.issuesOpen && !url.sel ? null : '1', sel: null })}
              className={cx(
                'inline-flex items-center gap-1.5 rounded-md px-1.5 py-1 font-medium hover:bg-slate-100 dark:hover:bg-slate-800',
                url.issuesOpen && 'bg-slate-100 dark:bg-slate-800',
              )}
              aria-pressed={url.issuesOpen}
              title="Show issues"
            >
              {(['ERROR', 'WARN', 'INFO'] as const).map((s) => {
                const count = stats.issuesBySeverity[s];
                if (!count) return null;
                const Icon = SEVERITY_META[s].icon;
                return (
                  <span key={s} className={cx('inline-flex items-center gap-0.5 tabular-nums', SEVERITY_META[s].text)}>
                    <Icon className="size-3.5" aria-hidden />
                    {count}
                  </span>
                );
              })}
              <span className="hidden text-slate-600 2xl:inline dark:text-slate-300">{issueTotal} issues</span>
            </button>
            <span className="hidden text-slate-400 xl:inline">·</span>
            <span className="hidden text-slate-500 tabular-nums xl:inline dark:text-slate-400" title={graph ? `Graph built ${new Date(graph.generatedAt).toLocaleString()}` : undefined}>
              updated {timeAgo(fetchedAt, now)}
            </span>
          </div>
        ) : (
          <Skeleton className="h-4 w-72" />
        )}
        <IconButton label="Poll every service now" onClick={() => void refresh()} disabled={refreshing}>
          <RefreshCw className={cx('size-4', refreshing && 'animate-spin')} />
        </IconButton>
        <IconButton label={`Theme: ${theme.preference} (click to change)`} onClick={onTheme}>
          <ThemeIcon className="size-4" />
        </IconButton>
      </div>
    </header>
  );
}
