import { ChevronLeft, ChevronRight, Clock, Pause, Play, Radio } from 'lucide-react';
import type { ReactNode } from 'react';
import type { Preset, TraceResponse } from '../../api/types';
import { lowerFirst, plural, trimDot } from '../../lib/format';
import type { GraphIndex } from '../../lib/graphIndex';
import { narrate, type Note } from '../../lib/narrative';
import { useSelect } from '../../state/selection';
import { useUrlState } from '../../state/url';
import { cx, IconButton, Kbd } from '../common/ui';

function joinList(parts: ReactNode[]): ReactNode[] {
  const out: ReactNode[] = [];
  parts.forEach((part, i) => {
    if (i > 0) out.push(i === parts.length - 1 ? ' и ' : ', ');
    out.push(part);
  });
  return out;
}

function NoteText({ notes }: { notes: Note[] }) {
  if (!notes.length) return null;
  return (
    <span className="text-slate-500 dark:text-slate-400">
      {' ('}
      {notes.map((n, i) => (
        <span key={n.text}>
          {i > 0 ? '; ' : ''}
          <span
            className={cx(
              n.tone === 'warn' && 'font-medium text-amber-700 dark:text-amber-300',
              n.tone === 'error' && 'font-medium text-red-700 dark:text-red-300',
              n.tone === 'sensitive' && 'font-medium text-violet-700 dark:text-violet-300',
            )}
          >
            {n.text}
          </span>
        </span>
      ))}
      {')'}
    </span>
  );
}

export function StepBar({
  index,
  trace,
  preset,
  step,
  maxStep,
  playing,
  onStep,
  onTogglePlay,
}: {
  index: GraphIndex;
  trace: TraceResponse;
  preset?: Preset;
  step: number;
  maxStep: number;
  playing: boolean;
  onStep: (step: number) => void;
  onTogglePlay: () => void;
}) {
  const select = useSelect();
  const { filters } = useUrlState();
  const items = step > 0 ? narrate(trace, index, step, filters.fold) : [];
  const counts = {
    activations: trace.nodes.filter((n) => n.type === 'ACTIVATION').length,
    externals: trace.nodes.filter((n) => n.type === 'EXTERNAL').length,
    ghosts: trace.nodes.filter((n) => n.type === 'GHOST').length,
    services: new Set(trace.nodes.map((n) => n.service).filter(Boolean)).size,
  };
  const link = (id: string, text: ReactNode, mono = false) => (
    <button
      type="button"
      className={cx('rounded font-semibold text-slate-900 underline decoration-slate-300 underline-offset-2 hover:decoration-slate-500 dark:text-slate-100 dark:decoration-slate-600', mono && 'font-mono text-[12px] font-medium')}
      onClick={() => select(id)}
    >
      {text}
    </button>
  );

  return (
    <div className="flex shrink-0 border-t border-slate-200 bg-white dark:border-slate-800 dark:bg-[#0f141d]">
      <div className="flex w-[232px] shrink-0 flex-col justify-center gap-2 border-r border-slate-200 px-3 py-3 dark:border-slate-800">
        <div className="flex items-center gap-1">
          <IconButton label="Предыдущий шаг (←)" onClick={() => onStep(step - 1)} disabled={step <= 0} className="disabled:opacity-30">
            <ChevronLeft className="size-4" />
          </IconButton>
          <button
            type="button"
            onClick={onTogglePlay}
            className="inline-flex h-8 items-center gap-1.5 rounded-md bg-blue-600 px-3 text-[13px] font-medium text-white shadow-sm hover:bg-blue-700 dark:bg-blue-500 dark:text-slate-950 dark:hover:bg-blue-400"
            aria-label={playing ? 'Пауза (пробел)' : 'Старт (пробел)'}
            title={playing ? 'Пауза (пробел)' : 'Старт (пробел)'}
          >
            {playing ? <Pause className="size-3.5" /> : <Play className="size-3.5" />}
            {playing ? 'Пауза' : 'Старт'}
          </button>
          <IconButton label="Следующий шаг (→)" onClick={() => onStep(step + 1)} disabled={step >= maxStep} className="disabled:opacity-30">
            <ChevronRight className="size-4" />
          </IconButton>
        </div>
        <div className="flex items-center justify-between text-[12px] text-slate-500 dark:text-slate-400">
          <span className="font-medium text-slate-700 dark:text-slate-200">{step === 0 ? 'Обзор' : `Шаг ${step} из ${maxStep}`}</span>
          <span className="flex items-center gap-1">
            <Kbd>←</Kbd>
            <Kbd>→</Kbd>
          </span>
        </div>
        <div className="flex gap-[3px]" role="group" aria-label="Шаги">
          {Array.from({ length: maxStep + 1 }, (_, s) => (
            <button
              key={s}
              type="button"
              onClick={() => onStep(s)}
              className={cx(
                'h-1.5 flex-1 rounded-full transition-colors duration-200',
                s === step ? 'bg-blue-600 dark:bg-blue-400' : s < step ? 'bg-blue-300 dark:bg-blue-400/40' : 'bg-slate-200 dark:bg-slate-700',
              )}
              aria-label={s === 0 ? 'Обзор' : `Шаг ${s}`}
              aria-current={s === step ? 'step' : undefined}
            />
          ))}
        </div>
      </div>
      <div className="max-h-[168px] min-h-[104px] flex-1 overflow-y-auto px-5 py-3 text-[13px] leading-relaxed text-slate-700 dark:text-slate-300" aria-live="polite">
        {step === 0 ? (
          <div>
            <div className="font-semibold text-slate-900 dark:text-slate-100">
              {preset?.name ?? (trace.entryService ? `${trace.entryService} · ${trace.title}` : trace.title)}
            </div>
            {preset?.description ? <p className="mt-0.5">{preset.description}</p> : null}
            <p className="mt-1 text-slate-500 dark:text-slate-400">
              {plural(maxStep, 'шаг', 'шага', 'шагов')} · {plural(counts.services, 'сервис', 'сервиса', 'сервисов')} ·{' '}
              {plural(counts.activations, 'активация', 'активации', 'активаций')}
              {counts.externals ? ` · ${plural(counts.externals, 'внешняя система', 'внешние системы', 'внешних систем')}` : ''}
              {counts.ghosts ? ` · не найдено или не определено: ${counts.ghosts}` : ''}. Нажмите <Kbd>→</Kbd> или «Старт», чтобы пройти по шагам.
            </p>
          </div>
        ) : items.length === 0 ? (
          <p className="text-slate-500 dark:text-slate-400">На этом шаге сообщения попадают в топики; читающие их сервисы сработают на следующем шаге.</p>
        ) : (
          <div className="space-y-1.5">
            {items.map((item) => (
              <p key={item.nodeId}>
                <span className="mr-1 inline-flex items-center rounded bg-slate-100 px-1.5 py-px text-[11px] font-semibold text-slate-600 dark:bg-slate-800 dark:text-slate-300">Шаг {step}</span>
                {link(`svc:${item.service}`, item.service)}
                <span className="text-slate-400"> · </span>
                {item.kind === 'KAFKA_IN' ? <Radio className="mr-0.5 inline size-3 text-slate-400" aria-hidden /> : null}
                {item.kind === 'SCHEDULED' ? <Clock className="mr-0.5 inline size-3 text-slate-400" aria-hidden /> : null}
                {link(item.nodeId, item.label, true)}
                {item.description ? <> — {lowerFirst(trimDot(item.description))}.</> : '.'}
                {item.cause ? <> {item.cause}</> : null}
                {item.calls.length ? (
                  <>
                    {' '}Вызывает{' '}
                    {joinList(
                      item.calls.map((c) => (
                        <span key={c.name}>
                          {link(c.target, c.name)}
                          <NoteText notes={c.notes} />
                        </span>
                      )),
                    )}
                    .
                  </>
                ) : null}
                {item.publishes.length ? (
                  <>
                    {' '}Пишет в{' '}
                    {joinList(
                      item.publishes.map((p) => (
                        <span key={p.target}>
                          {link(p.target, p.topic, true)}
                          <NoteText notes={p.notes} />
                        </span>
                      )),
                    )}
                    .
                  </>
                ) : null}
                {item.continues.length ? (
                  <>
                    {' '}Продолжение по расписанию:{' '}
                    {joinList(item.continues.map((c) => <span key={c.target}>{link(c.target, c.label, true)}</span>))}.
                  </>
                ) : null}
                {!item.calls.length && !item.publishes.length && !item.continues.length && item.kind !== 'REST_IN' ? (
                  <span className="text-slate-500 dark:text-slate-400"> Дальше ничего не происходит.</span>
                ) : null}
              </p>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}
