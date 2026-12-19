import { Braces, CornerDownLeft, Fingerprint, Globe, Radio, Search, Server, X } from 'lucide-react';
import { useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { emitFocus } from '../lib/events';
import type { GraphIndex } from '../lib/graphIndex';
import { useSelect } from '../state/selection';
import { useUrlState } from '../state/url';
import { cx, KindBadge, Kbd, TeamDot } from './common/ui';

type Group = 'Services' | 'Endpoints & operations' | 'Topics' | 'External systems' | 'Schemas' | 'Fields';

interface Entry {
  id: string;
  group: Group;
  title: string;
  subtitle?: string;
  haystack: string;
  icon: ReactNode;
  mono?: boolean;
  field?: string;
}

const GROUP_ORDER: Group[] = ['Services', 'Endpoints & operations', 'Topics', 'Fields', 'Schemas', 'External systems'];

function buildEntries(index: GraphIndex): Entry[] {
  const entries: Entry[] = [];
  for (const s of index.graph.services) {
    entries.push({
      id: s.id,
      group: 'Services',
      title: s.name,
      subtitle: [s.team, s.description].filter(Boolean).join(' · '),
      haystack: `${s.name} ${s.team ?? ''} ${s.description ?? ''}`.toLowerCase(),
      icon: <TeamDot color={index.teamColor(s.team)} />,
    });
  }
  for (const op of index.graph.operations) {
    entries.push({
      id: op.id,
      group: 'Endpoints & operations',
      title: op.kind === 'REST_IN' ? op.http?.path ?? op.label : op.kind === 'REST_OUT' ? op.callPath ?? op.label : op.label,
      subtitle: `${op.service}${op.description ? ` · ${op.description}` : ''}`,
      haystack: `${op.label} ${op.operationId} ${op.service} ${op.description ?? ''} ${op.callPath ?? ''}`.toLowerCase(),
      icon: <KindBadge kind={op.kind} method={op.http?.method} />,
      mono: true,
    });
  }
  for (const t of index.graph.topics) {
    entries.push({
      id: t.id,
      group: 'Topics',
      title: t.name,
      subtitle: `${t.producers.length} producer${t.producers.length === 1 ? '' : 's'} · ${t.consumers.length} consumer${t.consumers.length === 1 ? '' : 's'}`,
      haystack: t.name.toLowerCase(),
      icon: <Radio className="size-4 text-slate-400" />,
      mono: true,
    });
  }
  for (const e of index.graph.externals) {
    entries.push({ id: e.id, group: 'External systems', title: e.name, subtitle: e.host, haystack: `${e.name} ${e.host ?? ''}`.toLowerCase(), icon: <Globe className="size-4 text-slate-400" /> });
  }
  for (const [service, schemas] of Object.entries(index.graph.schemas)) {
    for (const name of Object.keys(schemas)) {
      entries.push({
        id: `schema:${service}:${name}`,
        group: 'Schemas',
        title: name,
        subtitle: service,
        haystack: `${name} ${service}`.toLowerCase(),
        icon: <Braces className="size-4 text-slate-400" />,
        mono: true,
      });
    }
  }
  const fields = new Set<string>(index.fieldLinks.keys());
  for (const schemas of Object.values(index.graph.schemas)) {
    for (const schema of Object.values(schemas)) {
      const props = schema['properties'];
      if (props && typeof props === 'object') for (const name of Object.keys(props as object)) fields.add(name);
    }
  }
  for (const name of fields) {
    const count = index.fieldLinks.get(name)?.length ?? 0;
    entries.push({
      id: `field:${name}`,
      group: 'Fields',
      title: name,
      subtitle: count ? `carried by ${count} link${count === 1 ? '' : 's'} — show its lineage` : 'in schemas, carried by no link',
      haystack: name.toLowerCase(),
      icon: <Fingerprint className="size-4 text-slate-400" />,
      mono: true,
      field: name,
    });
  }
  return entries;
}

function score(entry: Entry, q: string): number {
  const title = entry.title.toLowerCase();
  if (title === q) return 100;
  if (title.startsWith(q)) return 80;
  if (new RegExp(`(^|[^a-z0-9])${q.replace(/[.*+?^${}()|[\]\\]/g, '\\$&')}`).test(title)) return 65;
  if (title.includes(q)) return 50;
  if (entry.haystack.includes(q)) return 30;
  // subsequence on the title
  let i = 0;
  for (const ch of title) if (ch === q[i]) i++;
  return i === q.length ? 10 : 0;
}

export function SearchPalette({ index, open, onClose }: { index: GraphIndex; open: boolean; onClose: () => void }) {
  const [query, setQuery] = useState('');
  const [active, setActive] = useState(0);
  const inputRef = useRef<HTMLInputElement>(null);
  const listRef = useRef<HTMLDivElement>(null);
  const openedAt = useRef(0);
  const select = useSelect();
  const { update } = useUrlState();
  const entries = useMemo(() => buildEntries(index), [index]);

  useEffect(() => {
    if (open) {
      setQuery('');
      setActive(0);
      openedAt.current = Date.now();
      window.setTimeout(() => inputRef.current?.focus(), 0);
    }
  }, [open]);

  const results = useMemo(() => {
    const q = query.trim().toLowerCase();
    if (!q) {
      return entries.filter((e) => e.group === 'Services').slice(0, 12);
    }
    const scored = entries.map((e) => ({ e, s: score(e, q) })).filter((x) => x.s > 0);
    const byGroup = new Map<Group, { e: Entry; s: number }[]>();
    for (const x of scored) byGroup.set(x.e.group, [...(byGroup.get(x.e.group) ?? []), x]);
    const out: Entry[] = [];
    for (const g of GROUP_ORDER) {
      const list = (byGroup.get(g) ?? []).sort((a, b) => b.s - a.s || a.e.title.localeCompare(b.e.title)).slice(0, g === 'Endpoints & operations' ? 8 : 6);
      out.push(...list.map((x) => x.e));
    }
    return out;
  }, [entries, query]);

  useEffect(() => {
    setActive(0);
  }, [query]);

  useEffect(() => {
    listRef.current?.querySelector(`[data-index="${active}"]`)?.scrollIntoView({ block: 'nearest' });
  }, [active]);

  if (!open) return null;

  const choose = (entry: Entry) => {
    onClose();
    if (entry.field) {
      update({ field: entry.field, sel: `field:${entry.field}`, focus: null });
      window.setTimeout(() => emitFocus([`field:${entry.field}`]), 30);
      return;
    }
    select(entry.id);
  };

  let lastGroup: Group | undefined;
  return (
    <div className="fixed inset-0 z-50 flex items-start justify-center bg-slate-900/30 px-4 pt-[12vh] backdrop-blur-[2px] dark:bg-black/50" onMouseDown={onClose}>
      <div
        role="dialog"
        aria-modal="true"
        aria-label="Search"
        className="w-full max-w-[640px] overflow-hidden rounded-xl border border-slate-200 bg-white shadow-2xl dark:border-slate-700 dark:bg-slate-900"
        onMouseDown={(e) => e.stopPropagation()}
        onKeyDown={(e) => {
          if (e.key === 'Escape') {
            e.preventDefault();
            onClose();
          } else if (e.key === 'ArrowDown') {
            e.preventDefault();
            setActive((a) => Math.min(results.length - 1, a + 1));
          } else if (e.key === 'ArrowUp') {
            e.preventDefault();
            setActive((a) => Math.max(0, a - 1));
          } else if (e.key === 'Enter') {
            e.preventDefault();
            const entry = results[active];
            if (entry) choose(entry);
          }
        }}
      >
        <div className="flex items-center gap-2 border-b border-slate-200 px-4 dark:border-slate-700">
          <Search className="size-4 shrink-0 text-slate-400" aria-hidden />
          <input
            ref={inputRef}
            value={query}
            onChange={(e) => {
              // the "/" that opened the palette must not end up in the box
              const value = e.target.value;
              setQuery(Date.now() - openedAt.current < 400 && value.startsWith('/') && query === '' ? value.slice(1) : value);
            }}
            placeholder="Search services, endpoints, topics, schemas, fields…"
            className="h-12 flex-1 bg-transparent text-[14px] text-slate-900 placeholder:text-slate-400 focus:outline-none focus-visible:outline-none dark:text-slate-100"
            aria-label="Search"
            aria-controls="search-results"
            aria-activedescendant={results[active] ? `search-${active}` : undefined}
          />
          <button type="button" onClick={onClose} className="rounded p-1 text-slate-400 hover:text-slate-700 dark:hover:text-slate-200" aria-label="Close search">
            <X className="size-4" />
          </button>
        </div>
        <div ref={listRef} id="search-results" role="listbox" className="max-h-[56vh] overflow-y-auto p-2">
          {results.length === 0 ? (
            <div className="px-3 py-8 text-center text-[13px] text-slate-500 dark:text-slate-400">Nothing matches “{query}”.</div>
          ) : (
            results.map((entry, i) => {
              const header = entry.group !== lastGroup ? entry.group : undefined;
              lastGroup = entry.group;
              return (
                <div key={entry.id}>
                  {header ? <div className="px-2 pt-2 pb-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">{header}</div> : null}
                  <button
                    id={`search-${i}`}
                    type="button"
                    role="option"
                    aria-selected={i === active}
                    data-index={i}
                    onMouseMove={() => setActive(i)}
                    onClick={() => choose(entry)}
                    className={cx('flex w-full items-center gap-3 rounded-md px-2.5 py-2 text-left', i === active ? 'bg-slate-100 dark:bg-slate-800' : '')}
                  >
                    <span className="flex w-12 shrink-0 justify-center">{entry.icon}</span>
                    <span className="min-w-0 flex-1">
                      <span className={cx('block truncate text-[13px] text-slate-900 dark:text-slate-100', entry.mono && 'font-mono text-[12.5px]')}>{entry.title}</span>
                      {entry.subtitle ? <span className="block truncate text-[12px] text-slate-500 dark:text-slate-400">{entry.subtitle}</span> : null}
                    </span>
                    {i === active ? <CornerDownLeft className="size-3.5 shrink-0 text-slate-400" aria-hidden /> : null}
                  </button>
                </div>
              );
            })
          )}
        </div>
        <div className="flex items-center gap-3 border-t border-slate-200 px-4 py-2 text-[11px] text-slate-500 dark:border-slate-700 dark:text-slate-400">
          <span className="flex items-center gap-1">
            <Kbd>↑</Kbd>
            <Kbd>↓</Kbd> move
          </span>
          <span className="flex items-center gap-1">
            <Kbd>↵</Kbd> open
          </span>
          <span className="flex items-center gap-1">
            <Kbd>esc</Kbd> close
          </span>
          <span className="ml-auto flex items-center gap-1">
            <Server className="size-3" /> Picking a field lights up every link that carries it
          </span>
        </div>
      </div>
    </div>
  );
}
