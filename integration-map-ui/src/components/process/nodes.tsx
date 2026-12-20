import type { Node, NodeProps } from '@xyflow/react';
import { memo } from 'react';
import type { OperationNode, Severity } from '../../api/types';
import type { HubChip } from '../../lib/mapModel';
import { cx, KindBadge, SEVERITY_META } from '../common/ui';
import { shortServiceName } from '../../lib/graphIndex';
import { ChannelsCard, displayClass, ExternalCard, GhostCard, Handles, HubChipView, TopicPill, useCompact, type Display } from '../map/nodes';
import { STATUS_META } from '../common/ui';

export type ActivationNodeData = Display & {
  op?: OperationNode;
  service?: string;
  color: string;
  chips: HubChip[];
  worst?: Severity;
  issueCount: number;
  sensitiveOverlay?: boolean;
  current?: boolean;
  onChipClick?: (chip: HubChip) => void;
};
export type ActivationFlowNode = Node<ActivationNodeData, 'activation'>;

export type StepHeaderData = { step: number; label: string; active: boolean; done: boolean; onClick: (step: number) => void };
export type StepHeaderFlowNode = Node<StepHeaderData, 'stepHeader'>;

export const ActivationCard = memo(function ActivationCard({ data }: NodeProps<ActivationFlowNode>) {
  const { op } = data;
  const meta = data.worst ? SEVERITY_META[data.worst] : undefined;
  const Icon = meta?.icon;
  const compact = useCompact();
  if (compact) {
    const service = data.service ?? op?.service ?? '';
    return (
      <div
        className={cx(
          'relative flex h-full w-full overflow-hidden rounded-2xl border-2 bg-white dark:bg-[#131a26]',
          data.current ? 'border-blue-500 dark:border-blue-400' : 'border-slate-200 dark:border-slate-700/80',
          displayClass(data),
        )}
      >
        <Handles />
        <div className="w-2.5 shrink-0" style={{ background: data.color }} aria-hidden />
        <div className="flex min-w-0 flex-1 flex-col justify-center gap-1 px-4">
          <div className="flex items-center justify-between gap-2">
            <span className="truncate text-[22px] leading-tight font-semibold text-slate-900 dark:text-slate-50">{shortServiceName(service)}</span>
            {Icon && meta ? <Icon className={cx('size-5 shrink-0', meta.text)} aria-hidden /> : null}
          </div>
          <span className="truncate font-mono text-[15px] text-slate-600 dark:text-slate-300">{op ? (op.kind === 'REST_IN' ? `${op.http?.method} ${op.http?.path}` : op.label) : ''}</span>
          {data.chips.map((chip) => {
            const chipMeta = STATUS_META[chip.status];
            const ChipIcon = chipMeta.icon;
            return (
              <span key={chip.hub} className={cx('flex items-center gap-1.5 truncate text-[15px]', chip.status === 'OK' ? 'text-slate-500 dark:text-slate-400' : chipMeta.text)}>
                {chip.status === 'OK' ? <span className="size-2 shrink-0 rounded-full bg-slate-400" /> : <ChipIcon className="size-4 shrink-0" />}
                {chip.label}
              </span>
            );
          })}
        </div>
      </div>
    );
  }
  return (
    <div
      className={cx(
        'relative flex h-full w-full overflow-hidden rounded-xl border bg-white shadow-sm dark:bg-[#131a26]',
        data.current ? 'border-blue-400 dark:border-blue-400/70' : 'border-slate-200 dark:border-slate-700/80',
        data.current && 'shadow-[0_0_0_4px_rgb(37_99_235_/_0.12)]',
        displayClass(data),
      )}
    >
      <Handles />
      <div className="w-1 shrink-0" style={{ background: data.color }} aria-hidden />
      <div className="flex min-w-0 flex-1 flex-col gap-1 px-3 py-2.5">
        <div className="flex items-center justify-between gap-2">
          <span className="truncate text-[11.5px] font-semibold text-slate-500 dark:text-slate-400">{data.service ?? op?.service}</span>
          {Icon && meta ? (
            <span className={cx('inline-flex items-center gap-0.5 text-[11px] font-semibold', meta.text)} title={`Проблем у операции: ${data.issueCount}`}>
              <Icon className="size-3" aria-hidden />
              {data.issueCount}
            </span>
          ) : null}
        </div>
        <div className="flex min-w-0 items-center gap-1.5">
          {op ? <KindBadge kind={op.kind} method={op.http?.method} /> : null}
          <span className="truncate font-mono text-[11.5px] font-medium text-slate-900 dark:text-slate-100" title={op?.label}>
            {op ? (op.kind === 'REST_IN' ? op.http?.path : op.label) : 'дескриптора пока нет'}
          </span>
        </div>
        {op?.description ? (
          <div className="truncate text-[12px] text-slate-600 dark:text-slate-300" title={op.description}>
            {op.description}
          </div>
        ) : null}
        {data.chips.length ? (
          <div className="mt-1 flex flex-col gap-1">
            {data.chips.map((chip) => (
              <HubChipView key={chip.hub} chip={chip} sensitiveOverlay={data.sensitiveOverlay} onClick={() => data.onChipClick?.(chip)} />
            ))}
          </div>
        ) : null}
      </div>
    </div>
  );
});

export const StepHeader = memo(function StepHeader({ data }: NodeProps<StepHeaderFlowNode>) {
  const compact = useCompact();
  return (
    <button
      type="button"
      onClick={() => data.onClick(data.step)}
      className={cx(
        'nodrag flex h-full w-full items-center justify-center rounded-full border font-semibold tracking-wide uppercase transition-colors duration-200',
        compact ? 'text-[17px]' : 'text-[11px]',
        data.active
          ? 'border-blue-500 bg-blue-600 text-white shadow-sm dark:border-blue-400 dark:bg-blue-500 dark:text-slate-950'
          : data.done
            ? 'border-slate-300 bg-white text-slate-600 hover:bg-slate-50 dark:border-slate-600 dark:bg-slate-800 dark:text-slate-300'
            : 'border-dashed border-slate-300 bg-white/70 text-slate-500 hover:bg-white dark:border-slate-700 dark:bg-slate-900/60 dark:text-slate-400',
      )}
      aria-current={data.active ? 'step' : undefined}
      aria-label={`Перейти к шагу ${data.step}`}
    >
      {data.label}
    </button>
  );
});

export const processNodeTypes = {
  activation: ActivationCard,
  stepHeader: StepHeader,
  topic: TopicPill,
  external: ExternalCard,
  ghost: GhostCard,
  channels: ChannelsCard,
};
