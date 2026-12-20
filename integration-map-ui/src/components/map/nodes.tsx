import { Handle, Position, useStore, type Node, type NodeProps } from '@xyflow/react';
import {
  ArrowDownLeft,
  ArrowUpRight,
  CircleDashed,
  CircleSlash,
  Clock,
  Globe,
  Link2Off,
  LoaderCircle,
  MonitorSmartphone,
  Radio,
  ShieldAlert,
} from 'lucide-react';
import { memo } from 'react';
import type { ExternalNode, GhostNode, ServiceNode, Severity, TopicNode } from '../../api/types';
import { plural, timeAgo } from '../../lib/format';
import { shortServiceName } from '../../lib/graphIndex';
import type { HubChip } from '../../lib/mapModel';
import { cx, SEVERITY_META, STATUS_META } from '../common/ui';

/** Display state every canvas node shares. */
export type Display = {
  dim?: boolean;
  faint?: boolean;
  selected?: boolean;
  emphasis?: boolean; // highlighted (current step, lineage, hover)
};

export type ServiceNodeData = Display & {
  service: ServiceNode;
  color: string;
  chips: HubChip[];
  chipEmphasis?: string[]; // hub names whose chip is highlighted (lineage)
  sensitiveOverlay?: boolean;
  now: number;
  onChipClick?: (chip: HubChip) => void;
};
export type TopicNodeData = Display & { topic: TopicNode; worst?: Severity };
export type ExternalNodeData = Display & { external: ExternalNode; sensitive?: boolean };
export type GhostNodeData = Display & { ghost: GhostNode };
export type ChannelsNodeData = Display & { name: string; count: number };

export type ServiceFlowNode = Node<ServiceNodeData, 'service'>;
export type TopicFlowNode = Node<TopicNodeData, 'topic'>;
export type ExternalFlowNode = Node<ExternalNodeData, 'external'>;
export type GhostFlowNode = Node<GhostNodeData, 'ghost'>;
export type ChannelsFlowNode = Node<ChannelsNodeData, 'channels'>;

/** Below this zoom, nodes switch to a large-type overview so names stay readable when the whole map is in view. */
export const COMPACT_ZOOM = 0.62;

export function useCompact(): boolean {
  return useStore((state) => state.transform[2] < COMPACT_ZOOM);
}

export function Handles() {
  return (
    <>
      <Handle type="target" position={Position.Left} isConnectable={false} />
      <Handle type="source" position={Position.Right} isConnectable={false} />
    </>
  );
}

export function displayClass(d: Display): string {
  return cx(
    'transition-[opacity,box-shadow,transform] duration-200',
    d.dim && 'opacity-[0.18]',
    d.faint && !d.dim && 'opacity-55',
    d.selected && 'ring-2 ring-blue-500 ring-offset-2 ring-offset-[var(--canvas-bg)] dark:ring-blue-400',
    d.emphasis && !d.selected && 'ring-2 ring-blue-500/60 dark:ring-blue-400/60',
  );
}

function IssueBadge({ counts }: { counts: { ERROR: number; WARN: number; INFO: number } }) {
  const total = counts.ERROR + counts.WARN + counts.INFO;
  if (!total) return null;
  const worst: Severity = counts.ERROR ? 'ERROR' : counts.WARN ? 'WARN' : 'INFO';
  const meta = SEVERITY_META[worst];
  const Icon = meta.icon;
  const parts = [
    counts.ERROR && plural(counts.ERROR, 'ошибка', 'ошибки', 'ошибок'),
    counts.WARN && plural(counts.WARN, 'предупреждение', 'предупреждения', 'предупреждений'),
    counts.INFO && `инфо: ${counts.INFO}`,
  ].filter(Boolean);
  return (
    <span
      className={cx('inline-flex items-center gap-0.5 rounded-full px-1.5 py-px text-[11px] font-semibold ring-1 ring-inset', meta.text, meta.bg, meta.ring)}
      title={parts.join(', ')}
      aria-label={parts.join(', ')}
    >
      <Icon className="size-3" aria-hidden />
      {total}
    </span>
  );
}

function Counter({ label, inbound, outbound, titleIn, titleOut }: { label: string; inbound: number; outbound: number; titleIn: string; titleOut: string }) {
  return (
    <span className="inline-flex items-center gap-1.5">
      <span className="text-[10px] font-semibold tracking-wide text-slate-500 uppercase dark:text-slate-400">{label}</span>
      <span className="inline-flex items-center tabular-nums" title={titleIn}>
        <ArrowDownLeft className="size-3 text-slate-400" aria-hidden />
        {inbound}
      </span>
      <span className="inline-flex items-center tabular-nums" title={titleOut}>
        <ArrowUpRight className="size-3 text-slate-400" aria-hidden />
        {outbound}
      </span>
    </span>
  );
}

const CHIP_WORD: Record<string, string> = { MISMATCH: 'расхождение', BROKEN: 'нет эндпоинта', UNRESOLVED: 'не определён', EXTERNAL: 'внешняя', OK: '' };

export function HubChipView({
  chip,
  emphasis,
  sensitiveOverlay,
  onClick,
}: {
  chip: HubChip;
  emphasis?: boolean;
  sensitiveOverlay?: boolean;
  onClick?: () => void;
}) {
  const meta = STATUS_META[chip.status];
  const Icon = chip.status === 'OK' ? Link2Off : meta.icon;
  const showSensitive = sensitiveOverlay && chip.sensitive;
  return (
    <button
      type="button"
      onClick={(e) => {
        e.stopPropagation();
        onClick?.();
      }}
      className={cx(
        'nodrag flex w-full min-w-0 items-center gap-1.5 rounded-md px-2 py-1 text-left text-[11px] ring-1 ring-inset transition-colors',
        chip.status === 'OK'
          ? 'bg-slate-50 text-slate-600 ring-slate-200 hover:bg-slate-100 dark:bg-slate-800/60 dark:text-slate-300 dark:ring-slate-700 dark:hover:bg-slate-800'
          : cx(meta.bg, meta.text, meta.ring),
        showSensitive && 'ring-violet-400 dark:ring-violet-400/60',
        emphasis && 'ring-2 ring-blue-500 dark:ring-blue-400',
      )}
      title={`${plural(chip.links.length, 'вызов', 'вызова', 'вызовов')} в ${chip.hub} — ${meta.title}`}
    >
      {chip.status === 'OK' ? (
        <span className="size-1.5 shrink-0 rounded-full bg-slate-400 dark:bg-slate-500" aria-hidden />
      ) : (
        <Icon className="size-3 shrink-0" aria-hidden />
      )}
      <span className="truncate">
        → <span className="font-medium">{chip.label}</span>
      </span>
      {chip.status !== 'OK' ? <span className="ml-auto shrink-0 text-[10px] font-semibold">{CHIP_WORD[chip.status]}</span> : null}
      {showSensitive ? <ShieldAlert className="ml-auto size-3 shrink-0 text-violet-600 dark:text-violet-300" aria-label="передаёт чувствительные данные" /> : null}
    </button>
  );
}

export const ServiceCard = memo(function ServiceCard({ data }: NodeProps<ServiceFlowNode>) {
  const { service, color, chips } = data;
  const stale = service.status === 'STALE';
  const noData = service.status === 'NO_DATA';
  const compact = useCompact();
  if (compact) {
    const total = service.issueCounts.ERROR + service.issueCounts.WARN + service.issueCounts.INFO;
    const worst: Severity | undefined = service.issueCounts.ERROR ? 'ERROR' : service.issueCounts.WARN ? 'WARN' : total ? 'INFO' : undefined;
    const meta = worst ? SEVERITY_META[worst] : undefined;
    const Icon = meta?.icon;
    return (
      <div
        className={cx(
          'relative flex h-full w-full overflow-hidden rounded-2xl border-2 bg-white dark:bg-[#131a26]',
          noData ? 'border-dashed border-slate-300 dark:border-slate-600' : 'border-slate-200 dark:border-slate-700/80',
          stale && 'opacity-70 saturate-50',
          displayClass(data),
        )}
      >
        <Handles />
        <div className="w-2.5 shrink-0" style={{ background: noData ? 'transparent' : color }} aria-hidden />
        <div className="flex min-w-0 flex-1 flex-col justify-center gap-1 px-4 py-2">
          <div className="flex items-center justify-between gap-2">
            <span className="truncate text-[22px] leading-tight font-semibold text-slate-900 dark:text-slate-50">{shortServiceName(service.name)}</span>
            {Icon && meta ? (
              <span className={cx('inline-flex shrink-0 items-center gap-1 text-[18px] font-bold', meta.text)}>
                <Icon className="size-5" aria-hidden />
                {total}
              </span>
            ) : null}
          </div>
          <span className="truncate text-[16px] text-slate-500 dark:text-slate-400">{noData ? 'ожидание данных' : stale ? 'недоступен' : service.team}</span>
          {chips.map((chip) => {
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
        noData ? 'border-dashed border-slate-300 dark:border-slate-600' : 'border-slate-200 dark:border-slate-700/80',
        stale && 'saturate-50',
        displayClass(data),
      )}
    >
      <Handles />
      <div className="w-1 shrink-0" style={{ background: noData ? 'transparent' : color, opacity: stale ? 0.5 : 1 }} aria-hidden />
      <div className={cx('flex min-w-0 flex-1 flex-col px-3 pt-2.5 pb-2', stale && 'opacity-70')}>
        <div className="flex items-start justify-between gap-2">
          <div className="min-w-0">
            <div className="truncate text-[13px] font-semibold text-slate-900 dark:text-slate-50" title={service.name}>
              {service.name}
            </div>
            <div className="mt-0.5 flex items-center gap-1.5 truncate text-[11px] text-slate-500 dark:text-slate-400">
              <span className="size-1.5 shrink-0 rounded-full" style={{ background: color }} aria-hidden />
              <span className="truncate">{service.team ?? 'Без команды'}</span>
              {service.hub ? <span className="rounded bg-slate-100 px-1 text-[10px] text-slate-500 dark:bg-slate-800 dark:text-slate-400">общий</span> : null}
            </div>
          </div>
          <IssueBadge counts={service.issueCounts} />
        </div>
        {noData ? (
          <div className="mt-3 flex items-center gap-1.5 text-[11px] text-slate-500 dark:text-slate-400">
            <LoaderCircle className="size-3 animate-spin" aria-hidden /> ожидание данных
          </div>
        ) : (
          <div className="mt-2.5 flex items-center gap-3 border-t border-slate-100 pt-2 text-[11px] text-slate-600 dark:border-slate-800 dark:text-slate-300">
            <Counter
              label="REST"
              inbound={service.counts.restIn}
              outbound={service.counts.restOut}
              titleIn={`эндпоинтов: ${service.counts.restIn}`}
              titleOut={`вызовов: ${service.counts.restOut}`}
            />
            <Counter
              label="Kafka"
              inbound={service.counts.kafkaIn}
              outbound={service.counts.kafkaOut}
              titleIn={`читает топиков: ${service.counts.kafkaIn}`}
              titleOut={`отправок в топики: ${service.counts.kafkaOut}`}
            />
            {service.counts.scheduled ? (
              <span className="inline-flex items-center gap-0.5 tabular-nums" title={`задач по расписанию: ${service.counts.scheduled}`}>
                <Clock className="size-3 text-slate-400" aria-hidden />
                {service.counts.scheduled}
              </span>
            ) : null}
          </div>
        )}
        {chips.length ? (
          <div className="mt-2 flex flex-col gap-1">
            {chips.map((chip) => (
              <HubChipView
                key={chip.hub}
                chip={chip}
                emphasis={data.chipEmphasis?.includes(chip.hub)}
                sensitiveOverlay={data.sensitiveOverlay}
                onClick={() => data.onChipClick?.(chip)}
              />
            ))}
          </div>
        ) : null}
        {stale ? (
          <div className="mt-1.5 flex items-center gap-1 text-[11px] text-amber-700 dark:text-amber-300" title={service.lastError}>
            <Clock className="size-3" aria-hidden /> последний ответ {timeAgo(service.lastSeen, data.now)}
          </div>
        ) : null}
      </div>
    </div>
  );
});

export const TopicPill = memo(function TopicPill({ data }: NodeProps<TopicFlowNode>) {
  const { topic, worst } = data;
  const meta = worst ? SEVERITY_META[worst] : undefined;
  const Icon = meta?.icon;
  const compact = useCompact();
  if (compact) {
    return (
      <div className={cx('flex h-full w-full items-center gap-1.5 rounded-full border-2 border-slate-300 bg-white px-3 dark:border-slate-600 dark:bg-[#131a26]', displayClass(data))}>
        <Handles />
        <span className="min-w-0 flex-1 truncate font-mono text-[16px] font-medium text-slate-700 dark:text-slate-200">{topic.name}</span>
        {Icon && meta ? <Icon className={cx('size-5 shrink-0', meta.text)} aria-label={meta.label} /> : null}
      </div>
    );
  }
  return (
    <div
      className={cx(
        'flex h-full w-full items-center gap-1.5 rounded-full border border-slate-300 bg-white px-3 shadow-xs dark:border-slate-600 dark:bg-[#131a26]',
        displayClass(data),
      )}
      title={`Топик Kafka ${topic.name}`}
    >
      <Handles />
      <Radio className="size-3.5 shrink-0 text-slate-400" aria-hidden />
      <span className="min-w-0 flex-1 truncate font-mono text-[11px] text-slate-700 dark:text-slate-200">{topic.name}</span>
      {Icon && meta ? <Icon className={cx('size-3.5 shrink-0', meta.text)} aria-label={meta.label} /> : null}
    </div>
  );
});

export const ExternalCard = memo(function ExternalCard({ data }: NodeProps<ExternalFlowNode>) {
  const { external } = data;
  const compact = useCompact();
  if (compact) {
    return (
      <div className={cx('flex h-full w-full items-center gap-2 rounded-2xl border-2 border-zinc-300 bg-zinc-100 px-3 dark:border-zinc-700 dark:bg-zinc-800/70', displayClass(data))}>
        <Handles />
        <Globe className="size-6 shrink-0 text-zinc-500" aria-hidden />
        <span className="truncate text-[19px] font-semibold text-zinc-800 dark:text-zinc-100">{external.name}</span>
        {data.sensitive ? <ShieldAlert className="size-5 shrink-0 text-violet-600 dark:text-violet-300" aria-label="получает чувствительные данные" /> : null}
      </div>
    );
  }
  return (
    <div
      className={cx(
        'flex h-full w-full items-center gap-2.5 rounded-xl border border-zinc-300 bg-zinc-100 px-3 dark:border-zinc-700 dark:bg-zinc-800/70',
        displayClass(data),
      )}
    >
      <Handles />
      <div className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-white text-zinc-500 ring-1 ring-zinc-200 dark:bg-zinc-900 dark:text-zinc-400 dark:ring-zinc-700">
        <Globe className="size-4" aria-hidden />
      </div>
      <div className="min-w-0">
        <div className="flex items-center gap-1 truncate text-[13px] font-semibold text-zinc-800 dark:text-zinc-100">
          {external.name}
          {data.sensitive ? <ShieldAlert className="size-3.5 text-violet-600 dark:text-violet-300" aria-label="получает чувствительные данные" /> : null}
        </div>
        <div className="truncate font-mono text-[10.5px] text-zinc-500 dark:text-zinc-400">{external.host ?? 'внешняя система'}</div>
      </div>
    </div>
  );
});

export const GhostCard = memo(function GhostCard({ data }: NodeProps<GhostFlowNode>) {
  const { ghost } = data;
  const Icon = ghost.type === 'MISSING_ENDPOINT' ? CircleSlash : CircleDashed;
  const title =
    ghost.type === 'MISSING_ENDPOINT'
      ? `Нет эндпоинта${ghost.service ? ` в ${ghost.service}` : ''}`
      : ghost.type === 'UNRESOLVED_TOPIC'
        ? 'Топик не определён'
        : 'URL не определён';
  const compact = useCompact();
  if (compact) {
    return (
      <div className={cx('flex h-full w-full items-center gap-2 rounded-2xl border-2 border-dashed border-red-400 bg-red-50/60 px-3 dark:border-red-400/50 dark:bg-red-400/5', displayClass(data))}>
        <Handles />
        <Icon className="size-6 shrink-0 text-red-600 dark:text-red-400" aria-hidden />
        <span className="line-clamp-2 text-[17px] leading-tight font-semibold text-red-700 dark:text-red-300">{ghost.type === 'MISSING_ENDPOINT' ? 'Нет эндпоинта' : title}</span>
      </div>
    );
  }
  return (
    <div
      className={cx(
        'flex h-full w-full items-center gap-2.5 rounded-xl border-2 border-dashed border-red-300 bg-red-50/60 px-3 dark:border-red-400/40 dark:bg-red-400/5',
        displayClass(data),
      )}
      title={ghost.detail}
    >
      <Handles />
      <Icon className="size-5 shrink-0 text-red-600 dark:text-red-400" aria-hidden />
      <div className="min-w-0">
        <div className="truncate text-[12px] font-semibold text-red-700 dark:text-red-300">{title}</div>
        <div className="truncate font-mono text-[10.5px] text-red-700/80 dark:text-red-300/80">{ghost.label}</div>
      </div>
    </div>
  );
});

export const ChannelsCard = memo(function ChannelsCard({ data }: NodeProps<ChannelsFlowNode>) {
  const compact = useCompact();
  if (compact) {
    return (
      <div className={cx('flex h-full w-full items-center gap-2.5 rounded-2xl border-2 border-slate-200 bg-white px-3 dark:border-slate-700 dark:bg-[#151c29]', displayClass(data))}>
        <Handles />
        <MonitorSmartphone className="size-7 shrink-0 text-blue-600 dark:text-blue-300" aria-hidden />
        <span className="truncate text-[20px] font-semibold text-slate-900 dark:text-slate-50">Каналы</span>
      </div>
    );
  }
  return (
    <div
      className={cx(
        'flex h-full w-full items-center gap-2.5 rounded-xl border border-slate-200 bg-gradient-to-br from-white to-slate-50 px-3 shadow-sm dark:border-slate-700 dark:from-[#151c29] dark:to-[#111723]',
        displayClass(data),
      )}
    >
      <Handles />
      <div className="flex size-8 shrink-0 items-center justify-center rounded-lg bg-blue-50 text-blue-600 dark:bg-blue-400/10 dark:text-blue-300">
        <MonitorSmartphone className="size-4" aria-hidden />
      </div>
      <div className="min-w-0">
        <div className="truncate text-[13px] font-semibold text-slate-900 dark:text-slate-50">Каналы</div>
        <div className="truncate text-[11px] text-slate-500 dark:text-slate-400">веб и мобильное приложение</div>
      </div>
    </div>
  );
});

export const mapNodeTypes = {
  service: ServiceCard,
  topic: TopicPill,
  external: ExternalCard,
  ghost: GhostCard,
  channels: ChannelsCard,
};
