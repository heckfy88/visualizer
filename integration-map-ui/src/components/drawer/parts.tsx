import { ChevronRight, Code2, FileCode2, LoaderCircle } from 'lucide-react';
import { useState, type ReactNode } from 'react';
import { fetchDescriptor } from '../../api/client';
import type { ContractFinding, Issue, Link, OperationNode } from '../../api/types';
import { shortLocation } from '../../lib/format';
import type { GraphIndex } from '../../lib/graphIndex';
import { useSelect } from '../../state/selection';
import { describeEnd } from '../table/TableView';
import { cx, issueLabel, KindBadge, PART_LABEL, PROBLEM_LABEL, SEVERITY_META, SectionTitle, SeverityIcon, StatusBadge } from '../common/ui';

export function Section({ title, right, children, className }: { title: string; right?: ReactNode; children: ReactNode; className?: string }) {
  return (
    <section className={cx('border-t border-slate-100 px-5 py-4 dark:border-slate-800', className)}>
      <SectionTitle right={right}>{title}</SectionTitle>
      {children}
    </section>
  );
}

export function KV({ label, children }: { label: string; children: ReactNode }) {
  return (
    <div className="grid grid-cols-[96px_1fr] gap-3 py-1 text-[12.5px]">
      <dt className="text-slate-500 dark:text-slate-400">{label}</dt>
      <dd className="min-w-0 break-words text-slate-800 dark:text-slate-200">{children}</dd>
    </div>
  );
}

export function OpRow({ index, op, showService = false }: { index: GraphIndex; op: OperationNode; showService?: boolean }) {
  const select = useSelect();
  const issues = op.issues.map((id) => index.issues.get(id)).filter((i): i is Issue => !!i && i.severity !== 'INFO');
  return (
    <button
      type="button"
      onClick={() => select(op.id)}
      className="group flex w-full items-start gap-2 rounded-md px-2 py-1.5 text-left hover:bg-slate-50 dark:hover:bg-slate-800/50"
    >
      <span className="mt-px">
        <KindBadge kind={op.kind} method={op.http?.method} />
      </span>
      <span className="min-w-0 flex-1">
        <span className="flex items-center gap-1.5">
          <span className="truncate font-mono text-[12px] text-slate-800 dark:text-slate-200">
            {showService ? <span className="font-sans font-medium">{op.service} · </span> : null}
            {op.kind === 'REST_IN' ? op.http?.path : op.kind === 'REST_OUT' ? op.callPath ?? op.label : op.label}
          </span>
          {op.technical ? <span className="shrink-0 rounded bg-slate-100 px-1 text-[10px] text-slate-500 dark:bg-slate-800 dark:text-slate-400">служебная</span> : null}
          {issues.length ? <SeverityIcon severity={issues.some((i) => i.severity === 'ERROR') ? 'ERROR' : 'WARN'} className="size-3.5 shrink-0" /> : null}
        </span>
        {op.description ? (
          <span className="block truncate text-[11.5px] text-slate-500 dark:text-slate-400">{op.description}</span>
        ) : (
          <span className="block text-[11.5px] text-slate-500 italic dark:text-slate-400">нет описания</span>
        )}
      </span>
    </button>
  );
}

export function LinkRow({ index, link, perspective }: { index: GraphIndex; link: Link; perspective?: string }) {
  const select = useSelect();
  const otherId = perspective && link.to === perspective ? link.from : link.to;
  const other = describeEnd(index, perspective ? otherId : link.to);
  const from = describeEnd(index, link.from);
  return (
    <button type="button" onClick={() => select(link.id)} className="flex w-full items-start gap-2 rounded-md px-2 py-1.5 text-left hover:bg-slate-50 dark:hover:bg-slate-800/50">
      <span className="min-w-0 flex-1">
        <span className="block truncate text-[12.5px] text-slate-800 dark:text-slate-200">
          {perspective ? (
            <>
              {link.to === perspective ? '← ' : '→ '}
              <span className="font-medium">{other.title}</span>
            </>
          ) : (
            <>
              <span className="font-medium">{from.title}</span> → <span className="font-medium">{other.title}</span>
            </>
          )}
        </span>
        <span className="block truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">{link.label}</span>
      </span>
      <StatusBadge status={link.status} compact={link.status === 'OK'} />
    </button>
  );
}

export function IssueList({ issues, compact = false }: { issues: Issue[]; compact?: boolean }) {
  const select = useSelect();
  if (!issues.length) return <div className="text-[12px] text-slate-500 dark:text-slate-400">Проблем нет.</div>;
  const sorted = [...issues].sort((a, b) => ['ERROR', 'WARN', 'INFO'].indexOf(a.severity) - ['ERROR', 'WARN', 'INFO'].indexOf(b.severity));
  return (
    <ul className="space-y-1.5">
      {sorted.map((issue) => {
        const meta = SEVERITY_META[issue.severity];
        return (
          <li key={issue.id}>
            <button
              type="button"
              onClick={() => issue.subjects[0] && select(issue.subjects[0])}
              className={cx('flex w-full items-start gap-2 rounded-md px-2 py-1.5 text-left ring-1 ring-inset', meta.bg, meta.ring, 'hover:brightness-[0.98]')}
            >
              <SeverityIcon severity={issue.severity} className="mt-0.5 size-3.5" />
              <span className="min-w-0 flex-1">
                <span className={cx('block text-[10.5px] font-semibold tracking-wide uppercase', meta.text)} title={issue.code}>{issueLabel(issue.code)}</span>
                <span className="block text-[12.5px] text-slate-800 dark:text-slate-200">{issue.message}</span>
                {!compact && issue.hint ? <span className="mt-0.5 block text-[11.5px] text-slate-600 dark:text-slate-400">{issue.hint}</span> : null}
                {!compact && issue.location ? <span className="mt-0.5 block truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">{shortLocation(issue.location)}</span> : null}
              </span>
            </button>
          </li>
        );
      })}
    </ul>
  );
}

export function RawJson({ value, label = 'Сырой JSON' }: { value: unknown; label?: string }) {
  const [open, setOpen] = useState(false);
  return (
    <div>
      <button type="button" onClick={() => setOpen((o) => !o)} className="flex items-center gap-1.5 text-[12px] font-medium text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white" aria-expanded={open}>
        <ChevronRight className={cx('size-3.5 transition-transform', open && 'rotate-90')} />
        <Code2 className="size-3.5" /> {label}
      </button>
      {open ? (
        <pre className="mt-2 max-h-[420px] overflow-auto rounded-md bg-slate-50 p-3 font-mono text-[11px] leading-relaxed text-slate-700 dark:bg-[#0b0f17] dark:text-slate-300">
          {JSON.stringify(value, null, 2)}
        </pre>
      ) : null}
    </div>
  );
}

export function RawDescriptor({ service }: { service: string }) {
  const [open, setOpen] = useState(false);
  const [state, setState] = useState<{ loading: boolean; value?: unknown; error?: string }>({ loading: false });
  const toggle = () => {
    const next = !open;
    setOpen(next);
    if (next && state.value === undefined && !state.loading) {
      setState({ loading: true });
      fetchDescriptor(service)
        .then((value) => setState({ loading: false, value }))
        .catch((e: unknown) => setState({ loading: false, error: e instanceof Error ? e.message : String(e) }));
    }
  };
  return (
    <div>
      <button type="button" onClick={toggle} className="flex items-center gap-1.5 text-[12px] font-medium text-slate-600 hover:text-slate-900 dark:text-slate-300 dark:hover:text-white" aria-expanded={open}>
        <ChevronRight className={cx('size-3.5 transition-transform', open && 'rotate-90')} />
        <FileCode2 className="size-3.5" /> Исходный дескриптор
      </button>
      {open ? (
        state.loading ? (
          <div className="mt-2 flex items-center gap-1.5 text-[12px] text-slate-500">
            <LoaderCircle className="size-3.5 animate-spin" /> Загрузка…
          </div>
        ) : state.error ? (
          <div className="mt-2 text-[12px] text-red-700 dark:text-red-300">{state.error}</div>
        ) : (
          <pre className="mt-2 max-h-[480px] overflow-auto rounded-md bg-slate-50 p-3 font-mono text-[11px] leading-relaxed text-slate-700 dark:bg-[#0b0f17] dark:text-slate-300">
            {JSON.stringify(state.value, null, 2)}
          </pre>
        )
      ) : null}
    </div>
  );
}

export function ContractDiff({ findings }: { findings: ContractFinding[] }) {
  if (!findings.length) return null;
  return (
    <div className="overflow-hidden rounded-lg border border-slate-200 dark:border-slate-700">
      <div className="grid grid-cols-2 border-b border-slate-200 bg-slate-50 text-[11px] font-semibold tracking-wide text-slate-500 uppercase dark:border-slate-700 dark:bg-slate-800/60 dark:text-slate-400">
        <div className="px-3 py-1.5">Отправитель передаёт</div>
        <div className="border-l border-slate-200 px-3 py-1.5 dark:border-slate-700">Получатель ожидает</div>
      </div>
      {findings.map((f, i) => {
        const meta = SEVERITY_META[f.severity];
        return (
          <div key={`${f.part}-${f.path}-${i}`} className="border-b border-slate-100 last:border-b-0 dark:border-slate-800">
            <div className={cx('flex items-center gap-1.5 px-3 pt-2 text-[11px]', meta.text)}>
              <SeverityIcon severity={f.severity} className="size-3" />
              <span className="font-semibold" title={f.problem}>{PROBLEM_LABEL[f.problem] ?? f.problem.replace(/_/g, ' ').toLowerCase()}</span>
              <span className="text-slate-400">·</span>
              <span className="text-slate-500 dark:text-slate-400">{PART_LABEL[f.part] ?? f.part.toLowerCase()}</span>
              <span className="font-mono font-semibold text-slate-800 dark:text-slate-200">{f.path}</span>
            </div>
            <div className="grid grid-cols-2 text-[12px]">
              <div className="px-3 py-2">
                <div className="text-[11px] text-slate-500 dark:text-slate-400">
                  {f.writer.service}
                  {f.writer.schema ? <span className="font-mono"> · {f.writer.schema}</span> : null}
                </div>
                {f.problem === 'MISSING_FIELD' ? (
                  <div className="mt-0.5 font-mono text-red-700 line-through decoration-red-400/60 dark:text-red-300">{f.path.split('.').pop()}</div>
                ) : (
                  <div className="mt-0.5 font-mono text-slate-800 dark:text-slate-200">{f.writer.type ?? '—'}</div>
                )}
                {f.problem === 'MISSING_FIELD' ? <div className="text-[11px] text-slate-500 dark:text-slate-400">не передаётся</div> : null}
                {f.writer.values ? <div className="mt-0.5 font-mono text-[11px] break-words text-slate-600 dark:text-slate-400">{f.writer.values.join(' · ')}</div> : null}
              </div>
              <div className="border-l border-slate-100 px-3 py-2 dark:border-slate-800">
                <div className="text-[11px] text-slate-500 dark:text-slate-400">
                  {f.reader.service}
                  {f.reader.schema ? <span className="font-mono"> · {f.reader.schema}</span> : null}
                </div>
                <div className="mt-0.5 font-mono text-slate-800 dark:text-slate-200">
                  {f.path.split('.').pop()}
                  {f.reader.type ? <span className="text-slate-500 dark:text-slate-400">: {f.reader.type}</span> : null}
                </div>
                {f.reader.required !== undefined ? (
                  <div className={cx('text-[11px]', f.reader.required ? 'font-medium text-red-600 dark:text-red-400' : 'text-slate-500 dark:text-slate-400')}>
                    {f.reader.required ? 'обязательное' : 'необязательное'}
                  </div>
                ) : null}
                {f.reader.values ? <div className="mt-0.5 font-mono text-[11px] break-words text-slate-600 dark:text-slate-400">{f.reader.values.join(' · ')}</div> : null}
              </div>
            </div>
            <div className="px-3 pb-2 text-[11.5px] text-slate-600 dark:text-slate-400">{f.message}</div>
          </div>
        );
      })}
    </div>
  );
}
