import { BaseEdge, EdgeLabelRenderer, getBezierPath, useStore, type Edge, type EdgeProps } from '@xyflow/react';
import { Clock, RotateCcw, ShieldAlert } from 'lucide-react';
import { memo } from 'react';
import type { LinkStatus } from '../../api/types';
import { midpoint, roundedPath, type Point } from '../../lib/layout';
import { shortPath } from '../../lib/mapModel';
import { cx, STATUS_META, STATUS_STROKE } from '../common/ui';

export type FlowEdgeData = {
  kind: 'REST' | 'KAFKA' | 'CHANNEL' | 'SCHEDULE';
  status: LinkStatus;
  points?: Point[];
  labelPos?: Point;
  label?: string;
  method?: string;
  links: string[];
  sensitive: boolean;
  sensitiveOverlay?: boolean;
  dim?: boolean;
  faint?: boolean;
  emphasis?: boolean;
  lineage?: boolean;
  selected?: boolean;
  possible?: boolean;
  inferred?: boolean;
  loop?: boolean;
  showLabel?: boolean;
  onLabelClick?: () => void;
};

export type FlowEdge = Edge<FlowEdgeData, 'status'>;

/** Colour of a healthy line, by type. */
export const TYPE_STROKE: Record<FlowEdgeData['kind'], string> = {
  REST: 'var(--edge-rest)',
  KAFKA: 'var(--edge-kafka)',
  SCHEDULE: 'var(--edge-schedule)',
  CHANNEL: 'var(--edge-channel)',
};

/** Line colour: the type's colour, unless something is wrong (or the sensitive overlay is on). */
export function edgeStroke(d: FlowEdgeData): string {
  if (d.sensitiveOverlay && d.sensitive) return 'var(--edge-sensitive)';
  if (d.possible) return 'var(--edge-possible)';
  if (d.status !== 'OK' && d.status !== 'EXTERNAL') return STATUS_STROKE[d.status];
  return TYPE_STROKE[d.kind];
}

function dash(d: FlowEdgeData): string | undefined {
  if (d.kind === 'SCHEDULE') return '1.5 5';
  if (d.kind === 'KAFKA') return '6 5';
  if (d.kind === 'CHANNEL') return '2 4';
  return undefined;
}

export const StatusEdge = memo(function StatusEdge(props: EdgeProps<FlowEdge>) {
  const { id, sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition, markerEnd } = props;
  const d = props.data!;
  let path: string;
  let labelPoint: Point;
  if (d.points && d.points.length >= 2) {
    path = roundedPath(d.points, 12);
    labelPoint = d.labelPos ?? midpoint(d.points);
  } else if (targetX < sourceX + 10) {
    // backward or same-column link (e.g. a loop, or reuse of an earlier activation): arc over the top
    const lift = Math.min(220, 90 + Math.abs(sourceX - targetX) * 0.15);
    path = `M ${sourceX} ${sourceY} C ${sourceX + 70} ${sourceY - lift}, ${targetX - 70} ${targetY - lift}, ${targetX} ${targetY}`;
    labelPoint = { x: (sourceX + targetX) / 2, y: Math.min(sourceY, targetY) - lift * 0.72 };
  } else {
    const [bezier, lx, ly] = getBezierPath({ sourceX, sourceY, targetX, targetY, sourcePosition, targetPosition, curvature: 0.3 });
    path = bezier;
    labelPoint = { x: lx, y: ly };
  }
  const stroke = edgeStroke(d);
  const compact = useStore((state) => state.transform[2] < 0.62);
  const base = d.possible ? 1 : d.selected || d.emphasis || d.lineage ? 2.6 : d.sensitiveOverlay && d.sensitive ? 2.4 : 1.6;
  const width = compact && !d.possible ? base * 1.7 : base;
  const opacity = d.dim ? 0.08 : d.faint ? 0.32 : 1;
  const meta = STATUS_META[d.status];
  const StatusIcon = d.status !== 'OK' && d.status !== 'EXTERNAL' ? meta.icon : null;
  const showLabel = d.showLabel !== false && (d.label || d.loop || d.kind === 'SCHEDULE') && !d.dim && (!compact || d.emphasis || d.selected);

  return (
    <>
      {d.selected || d.lineage ? (
        <path d={path} fill="none" stroke="var(--edge-accent)" strokeOpacity={d.selected ? 0.22 : 0.18} strokeWidth={9} strokeLinecap="round" />
      ) : null}
      <BaseEdge
        id={id}
        path={path}
        markerEnd={markerEnd}
        interactionWidth={18}
        style={{
          stroke,
          strokeWidth: width,
          strokeDasharray: dash(d),
          strokeLinecap: d.kind === 'SCHEDULE' ? 'round' : undefined,
          opacity,
        }}
      />
      {showLabel ? (
        <EdgeLabelRenderer>
          <div
            className={cx(
              'nodrag nopan absolute flex max-w-[260px] items-center gap-1 rounded-md border px-1.5 py-[2px] text-[10.5px] leading-tight shadow-xs transition-opacity duration-200',
              d.onLabelClick ? 'cursor-pointer' : 'pointer-events-none',
              d.status === 'MISMATCH'
                ? 'border-amber-300 bg-amber-50 text-amber-800 dark:border-amber-400/40 dark:bg-[#2a2213] dark:text-amber-200'
                : d.status === 'BROKEN' || d.status === 'UNRESOLVED'
                  ? 'border-red-300 bg-red-50 text-red-800 dark:border-red-400/40 dark:bg-[#2a1517] dark:text-red-200'
                  : 'border-slate-200 bg-[var(--label-bg)] text-[var(--label-fg)] dark:border-slate-700',
              d.sensitiveOverlay && d.sensitive && 'border-violet-300 dark:border-violet-400/50',
              d.lineage && 'ring-1 ring-blue-500 dark:ring-blue-400',
            )}
            style={{ transform: `translate(-50%, -50%) translate(${labelPoint.x}px, ${labelPoint.y}px)`, opacity: d.faint ? 0.45 : 1, pointerEvents: d.onLabelClick ? 'all' : 'none' }}
            onClick={(e) => {
              e.stopPropagation();
              d.onLabelClick?.();
            }}
            title={d.label}
          >
            {d.kind === 'SCHEDULE' ? <Clock className="size-3 shrink-0" aria-hidden /> : null}
            {d.loop ? <RotateCcw className="size-3 shrink-0" aria-label="цикл" /> : null}
            {StatusIcon ? <StatusIcon className="size-3 shrink-0" aria-label={meta.title} /> : null}
            {d.method ? <span className="font-mono font-semibold">{d.method}</span> : null}
            {d.label ? <span className="truncate font-mono">{d.method ? shortPath(d.label.slice(d.method.length + 1)) : d.label}</span> : null}
            {d.sensitiveOverlay && d.sensitive ? <ShieldAlert className="size-3 shrink-0 text-violet-600 dark:text-violet-300" aria-label="чувствительные данные" /> : null}
          </div>
        </EdgeLabelRenderer>
      ) : null}
    </>
  );
});

export const edgeTypes = { status: StatusEdge };

/** Width of the label box for layout. */
export function labelSize(label: string | undefined, method?: string): { width: number; height: number } | undefined {
  if (!label) return undefined;
  const text = method ? `${method} ${shortPath(label.slice(method.length + 1))}` : label;
  return { width: Math.min(260, Math.ceil(text.length * 6.6) + 22), height: 20 };
}
