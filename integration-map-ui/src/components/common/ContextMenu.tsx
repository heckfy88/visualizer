import { Crosshair, Info, Workflow } from 'lucide-react';
import { useEffect, useRef } from 'react';
import type { OperationNode } from '../../api/types';
import type { GraphIndex } from '../../lib/graphIndex';
import { useSelect } from '../../state/selection';
import { useUrlState } from '../../state/url';
import { cx, KindBadge } from './ui';

export interface MenuState {
  x: number;
  y: number;
  nodeId: string;
  /** Operation to trace from (process view activations). */
  operation?: string;
}

const ORDER: Record<string, number> = { REST_IN: 0, KAFKA_IN: 1, SCHEDULED: 2 };

export function entryOperations(index: GraphIndex, service: string, includeTechnical = true): OperationNode[] {
  return (index.services.get(service)?.operations ?? [])
    .map((id) => index.ops.get(id))
    .filter((op): op is OperationNode => !!op && op.entry && (includeTechnical || !op.technical))
    .sort((a, b) => (ORDER[a.kind] ?? 9) - (ORDER[b.kind] ?? 9) || a.label.localeCompare(b.label));
}

export function ContextMenu({ menu, index, onClose }: { menu: MenuState; index: GraphIndex; onClose: () => void }) {
  const ref = useRef<HTMLDivElement>(null);
  const select = useSelect();
  const { update } = useUrlState();

  useEffect(() => {
    const onDown = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as globalThis.Node)) onClose();
    };
    const onKey = (e: KeyboardEvent) => {
      if (e.key === 'Escape') onClose();
    };
    window.addEventListener('mousedown', onDown);
    window.addEventListener('keydown', onKey);
    ref.current?.querySelector<HTMLButtonElement>('button')?.focus();
    return () => {
      window.removeEventListener('mousedown', onDown);
      window.removeEventListener('keydown', onKey);
    };
  }, [onClose]);

  const kind = index.kindOf(menu.nodeId);
  const traceFrom = (from: string) => {
    onClose();
    update({ from, preset: null, step: null, sel: null, focus: null }, { view: 'process' });
  };

  let title = menu.nodeId;
  let entries: OperationNode[] = [];
  if (kind === 'service') {
    const service = index.servicesById.get(menu.nodeId);
    title = service?.name ?? title;
    entries = service ? entryOperations(index, service.name) : [];
  } else if (kind === 'topic') {
    title = index.topics.get(menu.nodeId)?.name ?? title;
  } else if (kind === 'operation') {
    const op = index.ops.get(menu.nodeId);
    title = op ? `${op.service} · ${op.label}` : title;
    if (op?.entry) entries = [op];
  } else if (kind === 'external') {
    title = index.externals.get(menu.nodeId)?.name ?? title;
  } else if (kind === 'ghost') {
    title = index.ghosts.get(menu.nodeId)?.label ?? title;
  }

  const left = Math.min(menu.x, window.innerWidth - 300);
  const top = Math.min(menu.y, window.innerHeight - 60 - Math.min(entries.length, 8) * 30 - 90);
  const item =
    'flex w-full items-center gap-2 rounded-md px-2 py-1.5 text-left text-[13px] text-slate-700 hover:bg-slate-100 focus-visible:bg-slate-100 dark:text-slate-200 dark:hover:bg-slate-800 dark:focus-visible:bg-slate-800';

  return (
    <div
      ref={ref}
      role="menu"
      className="fixed z-50 w-[288px] rounded-lg border border-slate-200 bg-white p-1 shadow-lg dark:border-slate-700 dark:bg-slate-900"
      style={{ left, top }}
    >
      <div className="truncate px-2 pt-1 pb-1.5 text-[11px] font-semibold text-slate-500 dark:text-slate-400">{title}</div>
      <button
        type="button"
        role="menuitem"
        className={item}
        onClick={() => {
          onClose();
          select(menu.nodeId, { camera: false });
        }}
      >
        <Info className="size-4 text-slate-400" /> Подробности
      </button>
      {kind === 'service' || kind === 'topic' || kind === 'external' || kind === 'ghost' ? (
        <button
          type="button"
          role="menuitem"
          className={item}
          onClick={() => {
            onClose();
            select(menu.nodeId, { focus: true });
          }}
        >
          <Crosshair className="size-4 text-slate-400" /> Показать окружение
        </button>
      ) : null}
      {kind === 'topic' ? (
        <button type="button" role="menuitem" className={item} onClick={() => traceFrom(menu.nodeId)}>
          <Workflow className="size-4 text-slate-400" /> Проследить от этого топика
        </button>
      ) : null}
      {entries.length ? (
        <>
          <div className="mx-2 my-1 border-t border-slate-100 dark:border-slate-800" />
          <div className="px-2 pt-0.5 pb-1 text-[11px] text-slate-500 dark:text-slate-400">Проследить отсюда</div>
          <div className="max-h-[240px] overflow-y-auto">
            {entries.slice(0, 12).map((op) => (
              <button key={op.id} type="button" role="menuitem" className={cx(item, 'py-1')} onClick={() => traceFrom(op.id)} title={op.description}>
                <KindBadge kind={op.kind} method={op.http?.method} />
                <span className="min-w-0 truncate font-mono text-[11.5px]">{op.kind === 'REST_IN' ? op.http?.path : op.label}</span>
              </button>
            ))}
          </div>
        </>
      ) : null}
    </div>
  );
}
