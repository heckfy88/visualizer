import ELK from 'elkjs/lib/elk-api.js';
import type { ElkExtendedEdge, ElkNode } from 'elkjs/lib/elk-api.js';
import elkWorkerUrl from 'elkjs/lib/elk-worker.min.js?url';
import { useEffect, useRef, useState } from 'react';

/** ELK layered layout, run in ELK's own web worker so the main thread stays free. */

export interface Point {
  x: number;
  y: number;
}

export interface LayoutNodeInput {
  id: string;
  width: number;
  height: number;
  layoutOptions?: Record<string, string>;
  /** Grouped nodes (laid out inside this node; the group itself isn't drawn). */
  children?: LayoutNodeInput[];
  /** Fixed ports (use with 'elk.portConstraints': 'FIXED_POS'); x/y relative to the node. */
  ports?: { id: string; x: number; y: number; side: 'EAST' | 'WEST' }[];
}

export interface LayoutEdgeInput {
  id: string;
  source: string;
  target: string;
  label?: { width: number; height: number };
}

export interface LayoutResult {
  positions: Map<string, Point>;
  edges: Map<string, { points: Point[]; label?: Point }>;
  width: number;
  height: number;
}

let elk: { layout(graph: ElkNode): Promise<ElkNode> } | null = null;

function getElk() {
  if (!elk) elk = new ELK({ workerFactory: () => new Worker(elkWorkerUrl) });
  return elk;
}

const BASE_OPTIONS: Record<string, string> = {
  'elk.algorithm': 'layered',
  'elk.direction': 'RIGHT',
  'elk.edgeRouting': 'ORTHOGONAL',
  'elk.layered.spacing.nodeNodeBetweenLayers': '96',
  'elk.spacing.nodeNode': '30',
  'elk.spacing.edgeNode': '22',
  'elk.spacing.edgeEdge': '12',
  'elk.spacing.edgeLabel': '4',
  'elk.layered.spacing.edgeNodeBetweenLayers': '22',
  'elk.layered.spacing.edgeEdgeBetweenLayers': '12',
  'elk.edgeLabels.placement': 'CENTER',
  'elk.layered.nodePlacement.strategy': 'BRANDES_KOEPF',
  'elk.layered.nodePlacement.bk.fixedAlignment': 'BALANCED',
  'elk.layered.crossingMinimization.strategy': 'LAYER_SWEEP',
  'elk.layered.considerModelOrder.strategy': 'NODES_AND_EDGES',
  'elk.layered.mergeEdges': 'false',
  'elk.separateConnectedComponents': 'false',
  'elk.padding': '[top=24,left=24,bottom=24,right=24]',
};

export async function runLayout(
  nodes: LayoutNodeInput[],
  edges: LayoutEdgeInput[],
  options: Record<string, string> = {},
): Promise<LayoutResult> {
  const ids = new Set<string>();
  const toElk = (n: LayoutNodeInput): ElkNode => {
    ids.add(n.id);
    for (const port of n.ports ?? []) ids.add(port.id);
    if (n.children?.length) return { id: n.id, layoutOptions: n.layoutOptions, children: n.children.map(toElk) };
    return {
      id: n.id,
      width: n.width,
      height: n.height,
      layoutOptions: n.layoutOptions,
      ports: n.ports?.map((p) => ({ id: p.id, x: p.x, y: p.y, width: 0, height: 0, layoutOptions: { 'elk.port.side': p.side } })),
    };
  };
  const graph: ElkNode = {
    id: 'root',
    layoutOptions: { ...BASE_OPTIONS, ...options },
    children: nodes.map(toElk),
    edges: edges
      .filter((e) => ids.has(e.source) && ids.has(e.target) && e.source !== e.target)
      .map<ElkExtendedEdge>((e) => ({
        id: e.id,
        sources: [e.source],
        targets: [e.target],
        labels: e.label ? [{ id: `${e.id}#label`, text: ' ', width: e.label.width, height: e.label.height }] : undefined,
      })),
  };
  try {
    const result = await getElk().layout(graph);
    const positions = new Map<string, Point>();
    const collect = (children: ElkNode[] | undefined, dx: number, dy: number) => {
      for (const child of children ?? []) {
        const x = dx + (child.x ?? 0);
        const y = dy + (child.y ?? 0);
        positions.set(child.id, { x, y });
        if (child.children?.length) collect(child.children, x, y);
      }
    };
    collect(result.children, 0, 0);
    const routed = new Map<string, { points: Point[]; label?: Point }>();
    for (const edge of (result.edges ?? []) as ElkExtendedEdge[]) {
      const section = edge.sections?.[0];
      if (!section) continue;
      const points = [section.startPoint, ...(section.bendPoints ?? []), section.endPoint];
      const label = edge.labels?.[0];
      routed.set(edge.id, {
        points,
        label: label && label.x !== undefined && label.y !== undefined ? { x: label.x + (label.width ?? 0) / 2, y: label.y + (label.height ?? 0) / 2 } : undefined,
      });
    }
    return { positions, edges: routed, width: result.width ?? 0, height: result.height ?? 0 };
  } catch (error) {
    console.warn('ELK layout failed, using a simple grid', error);
    return gridLayout(nodes);
  }
}

function gridLayout(input: LayoutNodeInput[]): LayoutResult {
  const nodes = input.flatMap((n) => (n.children?.length ? n.children : [n]));
  const positions = new Map<string, Point>();
  const perRow = Math.max(1, Math.ceil(Math.sqrt(nodes.length)));
  nodes.forEach((n, i) => positions.set(n.id, { x: (i % perRow) * 300, y: Math.floor(i / perRow) * 170 }));
  return { positions, edges: new Map(), width: perRow * 300, height: Math.ceil(nodes.length / perRow) * 170 };
}

/**
 * Runs the layout when `key` changes and keeps the previous result until the new one is ready, so
 * the canvas never flashes empty.
 */
export function useLayout(
  key: string,
  build: () => { nodes: LayoutNodeInput[]; edges: LayoutEdgeInput[]; options?: Record<string, string> },
) {
  const [state, setState] = useState<{ key?: string; result?: LayoutResult }>({});
  const buildRef = useRef(build);
  buildRef.current = build;
  useEffect(() => {
    let cancelled = false;
    const { nodes, edges, options } = buildRef.current();
    void runLayout(nodes, edges, options).then((result) => {
      if (!cancelled) setState({ key, result });
    });
    return () => {
      cancelled = true;
    };
  }, [key]);
  return { result: state.result, ready: state.key === key, pending: state.key !== key };
}

/** Rounded orthogonal path through points. */
export function roundedPath(points: Point[], radius = 10): string {
  if (points.length < 2) return '';
  let d = `M ${points[0].x} ${points[0].y}`;
  for (let i = 1; i < points.length - 1; i++) {
    const prev = points[i - 1];
    const cur = points[i];
    const next = points[i + 1];
    const d1 = Math.hypot(cur.x - prev.x, cur.y - prev.y);
    const d2 = Math.hypot(next.x - cur.x, next.y - cur.y);
    const r = Math.min(radius, d1 / 2, d2 / 2);
    const a = { x: cur.x - ((cur.x - prev.x) / (d1 || 1)) * r, y: cur.y - ((cur.y - prev.y) / (d1 || 1)) * r };
    const b = { x: cur.x + ((next.x - cur.x) / (d2 || 1)) * r, y: cur.y + ((next.y - cur.y) / (d2 || 1)) * r };
    d += ` L ${a.x} ${a.y} Q ${cur.x} ${cur.y} ${b.x} ${b.y}`;
  }
  const last = points[points.length - 1];
  d += ` L ${last.x} ${last.y}`;
  return d;
}

/** Point halfway along a polyline. */
export function midpoint(points: Point[]): Point {
  if (points.length === 0) return { x: 0, y: 0 };
  let total = 0;
  for (let i = 1; i < points.length; i++) total += Math.hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y);
  let remaining = total / 2;
  for (let i = 1; i < points.length; i++) {
    const seg = Math.hypot(points[i].x - points[i - 1].x, points[i].y - points[i - 1].y);
    if (remaining <= seg) {
      const t = seg === 0 ? 0 : remaining / seg;
      return { x: points[i - 1].x + (points[i].x - points[i - 1].x) * t, y: points[i - 1].y + (points[i].y - points[i - 1].y) * t };
    }
    remaining -= seg;
  }
  return points[points.length - 1];
}

/** Rough text width for label boxes (11px font). */
export function textWidth(text: string, mono = true, size = 11): number {
  return Math.ceil(text.length * (mono ? size * 0.62 : size * 0.56));
}
