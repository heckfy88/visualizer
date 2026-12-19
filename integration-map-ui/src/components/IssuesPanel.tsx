import { CircleCheck, X } from 'lucide-react';
import { useMemo, useState } from 'react';
import type { Issue, Severity } from '../api/types';
import { shortLocation } from '../lib/format';
import type { GraphIndex } from '../lib/graphIndex';
import { useSelect } from '../state/selection';
import { cx, IconButton, SEVERITY_META, SeverityIcon } from './common/ui';

const ORDER: Severity[] = ['ERROR', 'WARN', 'INFO'];
const GROUP_TITLE: Record<Severity, string> = { ERROR: 'Errors', WARN: 'Warnings', INFO: 'Info' };

export function IssuesPanel({ index, onClose }: { index: GraphIndex; onClose: () => void }) {
  const select = useSelect();
  const [only, setOnly] = useState<Severity | null>(null);
  const grouped = useMemo(() => {
    const map = new Map<Severity, Issue[]>(ORDER.map((s) => [s, []]));
    for (const issue of index.graph.issues) map.get(issue.severity)?.push(issue);
    for (const list of map.values()) list.sort((a, b) => a.code.localeCompare(b.code) || (a.service ?? '').localeCompare(b.service ?? ''));
    return map;
  }, [index]);
  const total = index.graph.issues.length;
  return (
    <div className="flex h-full flex-col">
      <div className="flex items-center justify-between px-5 pt-4 pb-3">
        <div>
          <h2 className="text-[15px] font-semibold text-slate-900 dark:text-white">Issues</h2>
          <p className="text-[12px] text-slate-500 dark:text-slate-400">Found in the code of every service. Click one to see it on the map.</p>
        </div>
        <IconButton label="Close issues" onClick={onClose} className="-mr-2 size-7">
          <X className="size-4" />
        </IconButton>
      </div>
      <div className="flex gap-1.5 px-5 pb-3" role="group" aria-label="Filter by severity">
        <button
          type="button"
          onClick={() => setOnly(null)}
          className={cx(
            'rounded-full px-2.5 py-1 text-[12px] font-medium ring-1 ring-inset',
            only === null
              ? 'bg-slate-900 text-white ring-slate-900 dark:bg-white dark:text-slate-900 dark:ring-white'
              : 'text-slate-600 ring-slate-200 hover:bg-slate-50 dark:text-slate-300 dark:ring-slate-700 dark:hover:bg-slate-800',
          )}
          aria-pressed={only === null}
        >
          All {total}
        </button>
        {ORDER.map((s) => {
          const meta = SEVERITY_META[s];
          const count = grouped.get(s)?.length ?? 0;
          return (
            <button
              key={s}
              type="button"
              onClick={() => setOnly(only === s ? null : s)}
              className={cx(
                'inline-flex items-center gap-1 rounded-full px-2.5 py-1 text-[12px] font-medium ring-1 ring-inset',
                only === s ? cx(meta.bg, meta.text, meta.ring) : 'text-slate-600 ring-slate-200 hover:bg-slate-50 dark:text-slate-300 dark:ring-slate-700 dark:hover:bg-slate-800',
              )}
              aria-pressed={only === s}
              aria-label={`${GROUP_TITLE[s]}: ${count}`}
            >
              <SeverityIcon severity={s} className="size-3" /> {count}
            </button>
          );
        })}
      </div>
      <div className="min-h-0 flex-1 overflow-y-auto border-t border-slate-100 dark:border-slate-800">
        {total === 0 ? (
          <div className="flex flex-col items-center px-6 py-10 text-center">
            <CircleCheck className="size-8 text-slate-400" />
            <div className="mt-2 text-[13px] font-medium text-slate-700 dark:text-slate-200">No issues</div>
            <div className="text-[12px] text-slate-500">Every link matches and every topic has both ends.</div>
          </div>
        ) : (
          ORDER.filter((s) => !only || only === s).map((severity) => {
            const list = grouped.get(severity) ?? [];
            if (!list.length) return null;
            const meta = SEVERITY_META[severity];
            return (
              <section key={severity} className="px-3 py-3">
                <h3 className={cx('mb-1.5 flex items-center gap-1.5 px-2 text-[11px] font-semibold tracking-wider uppercase', meta.text)}>
                  <SeverityIcon severity={severity} className="size-3.5" />
                  {GROUP_TITLE[severity]} · {list.length}
                </h3>
                <ul className="space-y-0.5">
                  {list.map((issue) => (
                    <li key={issue.id}>
                      <button
                        type="button"
                        onClick={() => issue.subjects[0] && select(issue.subjects[0])}
                        className="w-full rounded-md px-2 py-2 text-left hover:bg-slate-50 dark:hover:bg-slate-800/50"
                      >
                        <div className="flex items-center gap-2">
                          <span className="text-[10.5px] font-semibold tracking-wide text-slate-500 uppercase dark:text-slate-400">{issue.code.replace(/_/g, ' ')}</span>
                          {issue.source === 'LIBRARY' ? (
                            <span className="rounded bg-slate-100 px-1 text-[10px] text-slate-500 dark:bg-slate-800 dark:text-slate-400">from code scan</span>
                          ) : null}
                          {issue.service ? <span className="ml-auto truncate text-[11px] text-slate-500 dark:text-slate-400">{issue.service}</span> : null}
                        </div>
                        <div className="mt-0.5 text-[12.5px] leading-snug text-slate-800 dark:text-slate-200">{issue.message}</div>
                        {issue.location ? <div className="mt-0.5 truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">{shortLocation(issue.location)}</div> : null}
                        {issue.hint ? <div className="mt-0.5 text-[11.5px] text-slate-500 dark:text-slate-400">{issue.hint}</div> : null}
                      </button>
                    </li>
                  ))}
                </ul>
              </section>
            );
          })
        )}
      </div>
    </div>
  );
}
