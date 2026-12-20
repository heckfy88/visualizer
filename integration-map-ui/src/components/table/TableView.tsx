import { ArrowDown, ArrowUp, ArrowUpDown, Download, FileJson, Search, ShieldAlert } from 'lucide-react';
import { useMemo, useState } from 'react';
import type { Link } from '../../api/types';
import { lastSegment, type GraphIndex } from '../../lib/graphIndex';
import { linkHasIssues } from '../../lib/mapModel';
import { useSelect } from '../../state/selection';
import { DEFAULT_FILTERS, filtersAreDefault, useUrlState, type Filters } from '../../state/url';
import { plural, pluralWord } from '../../lib/format';
import { Button, cx, EmptyState, KindBadge, MethodBadge, StatusBadge } from '../common/ui';

/** One end of a link, in words. */
export function describeEnd(index: GraphIndex, id: string | undefined): { title: string; detail?: string; mono?: boolean } {
  if (!id) return { title: '—' };
  const op = index.ops.get(id);
  if (op) return { title: op.service, detail: op.kind === 'REST_IN' || op.kind === 'REST_OUT' ? op.label : op.label, mono: true };
  if (id.startsWith('svc:')) return { title: id.slice(4), detail: 'дескриптора пока нет' };
  if (id.startsWith('topic:')) return { title: id.slice(6), detail: 'топик Kafka', mono: true };
  const ext = index.externals.get(id);
  if (ext) return { title: ext.name, detail: ext.host ? `внешняя · ${ext.host}` : 'внешняя система' };
  const ghost = index.ghosts.get(id);
  if (ghost) {
    const kind = ghost.type === 'MISSING_ENDPOINT' ? 'нет эндпоинта' : ghost.type === 'UNRESOLVED_TOPIC' ? 'топик не определён' : 'URL не определён';
    return { title: ghost.service ?? kind, detail: `${kind} · ${ghost.label}` };
  }
  return { title: id };
}

interface Row {
  link: Link;
  from: string;
  fromDetail: string;
  to: string;
  toDetail: string;
  type: string;
  operation: string;
  audience: string;
  status: string;
  contract: string;
  sensitive: string;
  description: string;
}

type SortKey = 'from' | 'to' | 'type' | 'operation' | 'audience' | 'status' | 'contract' | 'sensitive' | 'description';

const STATUS_ORDER: Record<string, number> = { BROKEN: 0, UNRESOLVED: 1, MISMATCH: 2, EXTERNAL: 3, OK: 4 };

function contractText(link: Link): string {
  switch (link.contract.status) {
    case 'MISMATCH':
      return `Расхождения: ${link.contract.findings.length}`;
    case 'OK':
      return 'OK';
    case 'UNKNOWN':
      return 'Неизвестно';
    default:
      return 'Не проверен';
  }
}

export function passesFilters(link: Link, index: GraphIndex, filters: Filters): boolean {
  if ((link.type === 'REST' && !filters.rest) || (link.type === 'KAFKA' && !filters.kafka)) return false;
  if (link.technical && !filters.technical) return false;
  if (link.audience === 'EXTERNAL' ? !filters.external : !filters.internal) return false;
  if (filters.issuesOnly && !linkHasIssues(link)) return false;
  const teams = [link.fromService, link.toService].map((s) => (s ? index.services.get(s)?.team : undefined));
  if (teams.some((t) => t && filters.hiddenTeams.has(t))) return false;
  return true;
}

function toRow(index: GraphIndex, link: Link): Row {
  const from = describeEnd(index, link.from);
  const to = describeEnd(index, link.to);
  return {
    link,
    from: from.title,
    fromDetail: from.detail ?? '',
    to: to.title,
    toDetail: to.detail ?? '',
    type: link.type === 'REST' ? 'REST' : 'Kafka',
    operation: link.type === 'KAFKA' ? link.topic ?? link.label : link.label,
    audience: link.audience === 'EXTERNAL' ? 'Внешняя' : 'Внутренняя',
    status: link.status,
    contract: contractText(link),
    sensitive: [...new Set(link.sensitive.map((f) => lastSegment(f.path)))].join(', '),
    description: link.description ?? '',
  };
}

function download(name: string, type: string, content: string) {
  const blob = new Blob([content], { type });
  const href = URL.createObjectURL(blob);
  const a = document.createElement('a');
  a.href = href;
  a.download = name;
  document.body.appendChild(a);
  a.click();
  a.remove();
  window.setTimeout(() => URL.revokeObjectURL(href), 1000);
}

function csvCell(value: string): string {
  return /[",\n;]/.test(value) ? `"${value.replace(/"/g, '""')}"` : value;
}

export function TableView({ index }: { index: GraphIndex }) {
  const url = useUrlState();
  const tab = url.tab === 'undescribed' ? 'undescribed' : 'links';
  return (
    <div className="flex h-full flex-col bg-white dark:bg-[#0b0f17]">
      <div className="flex h-12 shrink-0 items-center gap-1 border-b border-slate-200 px-4 dark:border-slate-800">
        {(
          [
            ['links', 'Связи', index.graph.links.length],
            ['undescribed', 'Операции без описания', index.graph.services.reduce((n, s) => n + s.coverage.undescribed.length, 0)],
          ] as const
        ).map(([id, label, count]) => (
          <button
            key={id}
            type="button"
            onClick={() => url.update({ tab: id === 'links' ? null : id }, { replace: true })}
            className={cx(
              'relative flex h-12 items-center gap-2 px-3 text-[13px] font-medium transition-colors',
              tab === id ? 'text-slate-900 dark:text-white' : 'text-slate-500 hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-200',
            )}
            aria-current={tab === id ? 'page' : undefined}
          >
            {label}
            <span className="rounded-full bg-slate-100 px-1.5 text-[11px] text-slate-600 tabular-nums dark:bg-slate-800 dark:text-slate-300">{count}</span>
            {tab === id ? <span className="absolute inset-x-2 bottom-0 h-0.5 rounded-full bg-blue-600 dark:bg-blue-400" /> : null}
          </button>
        ))}
      </div>
      {tab === 'links' ? <LinksTable index={index} /> : <UndescribedTable index={index} />}
    </div>
  );
}

function LinksTable({ index }: { index: GraphIndex }) {
  const url = useUrlState();
  const select = useSelect();
  const [query, setQuery] = useState(url.params.get('q') ?? '');
  const [sort, setSort] = useState<{ key: SortKey; dir: 1 | -1 }>({ key: 'status', dir: 1 });

  const allRows = useMemo(() => index.graph.links.map((l) => toRow(index, l)), [index]);
  const filtered = useMemo(() => allRows.filter((r) => passesFilters(r.link, index, url.filters)), [allRows, index, url.filters]);
  const rows = useMemo(() => {
    const q = query.trim().toLowerCase();
    const matched = q
      ? filtered.filter((r) =>
          [r.from, r.fromDetail, r.to, r.toDetail, r.type, r.operation, r.audience, r.status, r.contract, r.sensitive, r.description].some((v) => v.toLowerCase().includes(q)),
        )
      : filtered;
    const value = (r: Row): string | number => (sort.key === 'status' ? STATUS_ORDER[r.status] ?? 9 : r[sort.key].toLowerCase());
    return [...matched].sort((a, b) => {
      const va = value(a);
      const vb = value(b);
      if (va < vb) return -sort.dir;
      if (va > vb) return sort.dir;
      return a.from.localeCompare(b.from) || a.operation.localeCompare(b.operation);
    });
  }, [filtered, query, sort]);

  const exportCsv = () => {
    const header = ['Откуда', 'Операция-источник', 'Куда', 'Операция-получатель', 'Тип', 'Операция', 'Аудитория', 'Статус', 'Контракт', 'Чувствительные поля', 'Описание'];
    const lines = [header.join(',')];
    for (const r of rows) {
      lines.push([r.from, r.fromDetail, r.to, r.toDetail, r.type, r.operation, r.audience, r.status, r.contract, r.sensitive, r.description].map(csvCell).join(','));
    }
    download('integration-map-links.csv', 'text/csv;charset=utf-8', lines.join('\n') + '\n');
  };
  const exportJson = () => download('integration-map-links.json', 'application/json', JSON.stringify(rows.map((r) => r.link), null, 2));

  const header = (key: SortKey, label: string, className?: string) => (
    <th scope="col" className={cx('sticky top-0 z-10 bg-slate-50 px-3 py-2 text-left font-medium dark:bg-[#111723]', className)}>
      <button
        type="button"
        className="inline-flex items-center gap-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase hover:text-slate-800 dark:text-slate-400 dark:hover:text-slate-200"
        onClick={() => setSort((s) => ({ key, dir: s.key === key ? (s.dir === 1 ? -1 : 1) : 1 }))}
        aria-sort={sort.key === key ? (sort.dir === 1 ? 'ascending' : 'descending') : undefined}
      >
        {label}
        {sort.key === key ? sort.dir === 1 ? <ArrowUp className="size-3" /> : <ArrowDown className="size-3" /> : <ArrowUpDown className="size-3 opacity-40" />}
      </button>
    </th>
  );

  const hidden = allRows.length - filtered.length;
  return (
    <>
      <div className="flex shrink-0 flex-wrap items-center gap-2 border-b border-slate-200 px-4 py-2.5 dark:border-slate-800">
        <label className="relative flex items-center">
          <Search className="pointer-events-none absolute left-2.5 size-4 text-slate-400" aria-hidden />
          <input
            value={query}
            onChange={(e) => {
              setQuery(e.target.value);
              url.update({ q: e.target.value || null }, { replace: true });
            }}
            placeholder="Фильтр связей: сервис, путь, топик, поле…"
            className="h-8 w-80 rounded-md border border-slate-200 bg-white pr-3 pl-8 text-[13px] text-slate-900 placeholder:text-slate-400 focus:border-blue-500 focus:outline-none dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100"
            aria-label="Фильтр связей"
          />
        </label>
        <span className="text-[12px] text-slate-500 tabular-nums dark:text-slate-400">
          {rows.length} из {plural(allRows.length, 'связи', 'связей', 'связей')}
          {hidden > 0 ? (
            <>
              {' '}· {hidden} {pluralWord(hidden, 'скрыта', 'скрыты', 'скрыто')} фильтрами{' '}
              {!filtersAreDefault(url.filters) ? (
                <button type="button" className="font-medium text-blue-600 hover:underline dark:text-blue-400" onClick={() => url.setFilters(DEFAULT_FILTERS)}>
                  сбросить
                </button>
              ) : null}
            </>
          ) : null}
        </span>
        <div className="ml-auto flex items-center gap-2">
          <Button onClick={exportCsv} disabled={!rows.length}>
            <Download className="size-4" aria-hidden /> CSV
          </Button>
          <Button onClick={exportJson} disabled={!rows.length}>
            <FileJson className="size-4" aria-hidden /> JSON
          </Button>
        </div>
      </div>
      <div className="min-h-0 flex-1 overflow-auto">
        {rows.length === 0 ? (
          <EmptyState title="Подходящих связей нет" icon={<Search className="size-5" />}>
            Измените запрос или ослабьте фильтры слева.
          </EmptyState>
        ) : (
          <table className="w-full border-separate border-spacing-0 text-[12.5px]">
            <thead>
              <tr>
                {header('from', 'Откуда', 'pl-4')}
                {header('to', 'Куда')}
                {header('type', 'Тип')}
                {header('operation', 'Операция')}
                {header('audience', 'Аудитория')}
                {header('status', 'Статус')}
                {header('contract', 'Контракт')}
                {header('sensitive', 'Чувств. данные')}
                {header('description', 'Описание', 'pr-4')}
              </tr>
            </thead>
            <tbody>
              {rows.map((r) => {
                const selected = url.sel === r.link.id;
                const method = r.link.type === 'REST' ? r.operation.split(' ')[0] : undefined;
                return (
                  <tr
                    key={r.link.id}
                    tabIndex={0}
                    onClick={() => select(r.link.id, { camera: false })}
                    onKeyDown={(e) => e.key === 'Enter' && select(r.link.id, { camera: false })}
                    className={cx(
                      'cursor-pointer align-top transition-colors',
                      selected ? 'bg-blue-50 dark:bg-blue-500/10' : 'hover:bg-slate-50 dark:hover:bg-slate-800/40',
                    )}
                    aria-selected={selected}
                  >
                    <td className="border-b border-slate-100 py-2 pr-3 pl-4 dark:border-slate-800">
                      <div className="font-medium text-slate-900 dark:text-slate-100">{r.from}</div>
                      <div className="max-w-[200px] truncate font-mono text-[11px] text-slate-500 dark:text-slate-400" title={r.fromDetail}>
                        {r.fromDetail}
                      </div>
                    </td>
                    <td className="border-b border-slate-100 px-3 py-2 dark:border-slate-800">
                      <div className="font-medium text-slate-900 dark:text-slate-100">{r.to}</div>
                      <div className="max-w-[200px] truncate font-mono text-[11px] text-slate-500 dark:text-slate-400" title={r.toDetail}>
                        {r.toDetail}
                      </div>
                    </td>
                    <td className="border-b border-slate-100 px-3 py-2 text-slate-600 dark:border-slate-800 dark:text-slate-300">{r.type}</td>
                    <td className="border-b border-slate-100 px-3 py-2 dark:border-slate-800">
                      <div className="flex max-w-[270px] items-center gap-1.5">
                        {method ? <MethodBadge method={method} /> : <KindBadge kind="KAFKA_OUT" />}
                        <span className="truncate font-mono text-[11.5px] text-slate-700 dark:text-slate-200" title={r.operation}>
                          {method ? r.operation.slice(method.length + 1) : r.operation}
                        </span>
                      </div>
                    </td>
                    <td className="border-b border-slate-100 px-3 py-2 text-slate-600 dark:border-slate-800 dark:text-slate-300">{r.audience}</td>
                    <td className="border-b border-slate-100 px-3 py-2 dark:border-slate-800">
                      <StatusBadge status={r.link.status} />
                    </td>
                    <td className="border-b border-slate-100 px-3 py-2 whitespace-nowrap dark:border-slate-800">
                      <span
                        className={cx(
                          r.link.contract.status === 'MISMATCH'
                            ? r.link.contract.severity === 'ERROR'
                              ? 'font-medium text-red-700 dark:text-red-300'
                              : 'font-medium text-amber-700 dark:text-amber-300'
                            : 'text-slate-500 dark:text-slate-400',
                        )}
                      >
                        {r.contract}
                      </span>
                    </td>
                    <td className="border-b border-slate-100 px-3 py-2 dark:border-slate-800">
                      {r.sensitive ? (
                        <span className="inline-flex max-w-[220px] items-start gap-1 text-violet-700 dark:text-violet-300" title={r.sensitive}>
                          <ShieldAlert className="mt-px size-3.5 shrink-0" aria-hidden />
                          <span className="truncate font-mono text-[11px]">{r.sensitive}</span>
                        </span>
                      ) : (
                        <span className="text-slate-300 dark:text-slate-600">—</span>
                      )}
                    </td>
                    <td className="border-b border-slate-100 py-2 pr-4 pl-3 text-slate-600 dark:border-slate-800 dark:text-slate-300">
                      <div className="max-w-[320px] truncate" title={r.description}>
                        {r.description || <span className="text-slate-300 dark:text-slate-600">—</span>}
                      </div>
                    </td>
                  </tr>
                );
              })}
            </tbody>
          </table>
        )}
      </div>
    </>
  );
}

function UndescribedTable({ index }: { index: GraphIndex }) {
  const select = useSelect();
  const services = [...index.graph.services].sort((a, b) => b.coverage.undescribed.length - a.coverage.undescribed.length || a.name.localeCompare(b.name));
  const total = services.reduce((n, s) => n + s.coverage.total, 0);
  const described = services.reduce((n, s) => n + s.coverage.described, 0);
  return (
    <div className="min-h-0 flex-1 overflow-auto px-6 py-5">
      <div className="mx-auto max-w-4xl">
        <p className="text-[13px] text-slate-600 dark:text-slate-400">
          Описание есть у {described} из {plural(total, 'операции', 'операций', 'операций')} ({total ? Math.round((described / total) * 100) : 100}%). Описания берутся из{' '}
          <code className="font-mono text-[12px]">@Operation</code> на контроллерах и <code className="font-mono text-[12px]">@IntegrationInfo</code> в остальных местах и
          используются в пошаговом описании процессов.
        </p>
        <div className="mt-5 space-y-4">
          {services.map((s) => {
            const pct = s.coverage.total ? Math.round((s.coverage.described / s.coverage.total) * 100) : 100;
            return (
              <section key={s.id} className="rounded-xl border border-slate-200 dark:border-slate-800">
                <header className="flex items-center gap-3 border-b border-slate-100 px-4 py-2.5 dark:border-slate-800">
                  <span className="size-2.5 rounded-full" style={{ background: index.teamColor(s.team) }} aria-hidden />
                  <button type="button" className="text-[13px] font-semibold text-slate-900 hover:underline dark:text-slate-100" onClick={() => select(s.id)}>
                    {s.name}
                  </button>
                  <span className="text-[12px] text-slate-500 dark:text-slate-400">{s.team}</span>
                  <div className="ml-auto flex items-center gap-2 text-[12px] text-slate-500 tabular-nums dark:text-slate-400">
                    <div className="h-1.5 w-24 overflow-hidden rounded-full bg-slate-100 dark:bg-slate-800">
                      <div className={cx('h-full rounded-full', pct === 100 ? 'bg-slate-400 dark:bg-slate-500' : 'bg-blue-500')} style={{ width: `${pct}%` }} />
                    </div>
                    {s.coverage.described}/{s.coverage.total}
                  </div>
                </header>
                {s.coverage.undescribed.length ? (
                  <ul>
                    {s.coverage.undescribed.map((id) => {
                      const op = index.ops.get(id);
                      if (!op) return null;
                      return (
                        <li key={id}>
                          <button
                            type="button"
                            onClick={() => select(id, { camera: false })}
                            className="flex w-full items-center gap-2 px-4 py-2 text-left hover:bg-slate-50 dark:hover:bg-slate-800/40"
                          >
                            <KindBadge kind={op.kind} method={op.http?.method} />
                            <span className="truncate font-mono text-[12px] text-slate-800 dark:text-slate-200">{op.kind === 'REST_IN' ? op.http?.path : op.label}</span>
                            <span className="ml-auto truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">{op.handler?.split('.').pop()}</span>
                          </button>
                        </li>
                      );
                    })}
                  </ul>
                ) : (
                  <div className="px-4 py-2 text-[12px] text-slate-500 dark:text-slate-400">Все операции описаны.</div>
                )}
              </section>
            );
          })}
        </div>
      </div>
    </div>
  );
}
