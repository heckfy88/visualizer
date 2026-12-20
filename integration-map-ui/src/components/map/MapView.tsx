import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  MiniMap,
  ReactFlow,
  ReactFlowProvider,
  useNodesInitialized,
  useReactFlow,
  useStore,
  type Node,
} from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { Crosshair, FilterX, Fingerprint, ShieldAlert, X } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { Severity } from '../../api/types';
import { cameraDuration, onFit, onFocus } from '../../lib/events';
import { worstSeverity, type GraphIndex } from '../../lib/graphIndex';
import { useLayout, type LayoutNodeInput } from '../../lib/layout';
import { buildMapModel, chipCarriesField, lineageEdges, neighbourhood, readingOrder, type HubChip, type MapModel } from '../../lib/mapModel';
import { useData, useNow } from '../../state/data';
import { useSelect } from '../../state/selection';
import { DEFAULT_FILTERS, filtersAreDefault, useUrlState } from '../../state/url';
import { plural } from '../../lib/format';
import { Button, cx, EmptyState, FLOW_ARIA_LABELS } from '../common/ui';
import { CanvasSkeleton } from '../common/Skeletons';
import { ContextMenu, type MenuState } from '../common/ContextMenu';
import { edgeStroke, edgeTypes, labelSize, type FlowEdge, type FlowEdgeData } from './StatusEdge';
import { mapNodeTypes } from './nodes';

export function MapView({ theme }: { theme: 'light' | 'dark' }) {
  const { index, loading, error } = useData();
  if (!index) {
    if (loading) return <CanvasSkeleton />;
    return (
      <EmptyState icon={<Crosshair className="size-5" />} title="Карты пока нет">
        {error ?? 'Сервер не вернул граф.'}
      </EmptyState>
    );
  }
  if (index.graph.services.length === 0) {
    return (
      <EmptyState icon={<Crosshair className="size-5" />} title="Сервисы не настроены">
        Добавьте сервисы в <code className="font-mono text-[12px]">map-config/application.yml</code> в раздел{' '}
        <code className="font-mono text-[12px]">integration-map.services</code> и перезапустите сервер.
      </EmptyState>
    );
  }
  return (
    <ReactFlowProvider>
      <MapCanvas index={index} theme={theme} />
    </ReactFlowProvider>
  );
}

function modelKey(model: MapModel): string {
  return [
    model.nodes.map((n) => `${n.id}:${n.width}x${n.height}`).join('|'),
    model.edges.map((e) => `${e.id}:${e.label ?? ''}`).join('|'),
  ].join('#');
}

interface Blocks {
  /** topic / unresolved-topic ghost -> the service that publishes it (drawn right under it) */
  home: Map<string, string>;
  /** member node -> block id ("block:<service id>") */
  blockOf: Map<string, string>;
  /** member offsets inside the block */
  members: Map<string, { x: number; y: number; width: number; height: number; kind: string }>;
  size: Map<string, { width: number; height: number }>;
}

const BLOCK_GAP = 10;

function buildBlocks(model: MapModel): Blocks {
  const order = readingOrder(model);
  const rank = new Map(order.map((id, i) => [id, i]));
  const home = new Map<string, string>();
  const edges = [...model.edges].sort((a, b) => (rank.get(a.source) ?? 0) - (rank.get(b.source) ?? 0));
  for (const e of edges) {
    if (e.kind === 'KAFKA' && e.source.startsWith('svc:') && (e.target.startsWith('topic:') || e.target.startsWith('ghost:topic:')) && !home.has(e.target)) {
      home.set(e.target, e.source);
    }
  }
  const nodeById = new Map(model.nodes.map((n) => [n.id, n]));
  const attached = new Map<string, string[]>();
  for (const [member, owner] of home) attached.set(owner, [...(attached.get(owner) ?? []), member]);
  const blockOf = new Map<string, string>();
  const members = new Map<string, { x: number; y: number; width: number; height: number; kind: string }>();
  const size = new Map<string, { width: number; height: number }>();
  for (const [owner, list] of attached) {
    const service = nodeById.get(owner);
    if (!service) continue;
    const blockId = `block:${owner}`;
    const kids = list.map((id) => nodeById.get(id)!).filter(Boolean).sort((a, b) => (rank.get(a.id) ?? 0) - (rank.get(b.id) ?? 0));
    let y = 0;
    members.set(owner, { x: 0, y: 0, width: service.width, height: service.height, kind: 'service' });
    blockOf.set(owner, blockId);
    y = service.height;
    let width = service.width;
    for (const kid of kids) {
      y += BLOCK_GAP;
      members.set(kid.id, { x: 0, y, width: kid.width, height: kid.height, kind: kid.kind });
      blockOf.set(kid.id, blockId);
      y += kid.height;
      width = Math.max(width, kid.width);
    }
    size.set(blockId, { width, height: y });
  }
  return { home, blockOf, members, size };
}

function MapCanvas({ index, theme }: { index: GraphIndex; theme: 'light' | 'dark' }) {
  const url = useUrlState();
  const { filters, sel, focus, hops, field, update } = url;
  const select = useSelect();
  const rf = useReactFlow();
  const now = useNow(15_000);
  const initialized = useNodesInitialized();
  const [hovered, setHovered] = useState<string | null>(null);
  const [menu, setMenu] = useState<MenuState | null>(null);

  const model = useMemo(() => buildMapModel(index, filters), [index, filters]);
  const key = useMemo(() => modelKey(model), [model]);
  // Topics (and unresolved-topic ghosts) sit right under the service that publishes them, as one
  // block for the layout, so a chain of producer → topic → consumer doesn't become an endless strip.
  const blocks = useMemo(() => buildBlocks(model), [model]);

  const { result } = useLayout(key, () => {
    const order = readingOrder(model);
    const rank = new Map(order.map((id, i) => [id, i]));
    const sorted = [...model.nodes].sort((a, b) => (rank.get(a.id) ?? 0) - (rank.get(b.id) ?? 0));
    const visibleEdges = [...model.edges]
      .filter((e) => blocks.home.get(e.target) !== e.source)
      .sort((a, b) => (rank.get(a.source) ?? 0) - (rank.get(b.source) ?? 0) || (rank.get(a.target) ?? 0) - (rank.get(b.target) ?? 0));
    // ports: service ports spread over the card's side, topic ports at the pill's middle
    const ports = new Map<string, { id: string; x: number; y: number; side: 'EAST' | 'WEST' }[]>();
    const portOf = new Map<string, { source?: string; target?: string }>();
    const serviceSide = new Map<string, { out: string[]; in: string[] }>();
    for (const e of visibleEdges) {
      for (const [end, dir] of [[e.source, 'out'], [e.target, 'in']] as const) {
        const blockId = blocks.blockOf.get(end);
        if (!blockId) continue;
        const member = blocks.members.get(end)!;
        if (member.kind === 'service') {
          const side = serviceSide.get(end) ?? { out: [], in: [] };
          side[dir].push(e.id);
          serviceSide.set(end, side);
        } else {
          const id = `${end}#${dir}`;
          const list = ports.get(blockId) ?? [];
          if (!list.some((p) => p.id === id)) {
            list.push({ id, x: dir === 'out' ? blocks.size.get(blockId)!.width : 0, y: member.y + member.height / 2, side: dir === 'out' ? 'EAST' : 'WEST' });
          }
          ports.set(blockId, list);
          portOf.set(e.id, { ...portOf.get(e.id), [dir === 'out' ? 'source' : 'target']: id });
        }
      }
    }
    for (const [serviceId, side] of serviceSide) {
      const blockId = blocks.blockOf.get(serviceId)!;
      const member = blocks.members.get(serviceId)!;
      const list = ports.get(blockId) ?? [];
      for (const dir of ['out', 'in'] as const) {
        side[dir].forEach((edgeId, i) => {
          const id = `${edgeId}#${dir}`;
          list.push({
            id,
            x: dir === 'out' ? blocks.size.get(blockId)!.width : 0,
            y: member.y + (member.height * (i + 1)) / (side[dir].length + 1),
            side: dir === 'out' ? 'EAST' : 'WEST',
          });
          portOf.set(edgeId, { ...portOf.get(edgeId), [dir === 'out' ? 'source' : 'target']: id });
        });
      }
      ports.set(blockId, list);
    }
    const nodes: LayoutNodeInput[] = [];
    for (const n of sorted) {
      const blockId = blocks.blockOf.get(n.id);
      if (blockId && blockId !== `block:${n.id}`) continue; // a topic inside its producer's block
      if (blockId) {
        const size = blocks.size.get(blockId)!;
        nodes.push({ id: blockId, width: size.width, height: size.height, ports: ports.get(blockId) ?? [], layoutOptions: { 'elk.portConstraints': 'FIXED_POS' } });
      } else {
        nodes.push({ id: n.id, width: n.width, height: n.height, layoutOptions: n.kind === 'channels' ? { 'elk.layered.layering.layerConstraint': 'FIRST' } : undefined });
      }
    }
    return {
      nodes,
      edges: visibleEdges.map((e) => ({
        id: e.id,
        source: portOf.get(e.id)?.source ?? e.source,
        target: portOf.get(e.id)?.target ?? e.target,
        label: e.kind === 'REST' ? labelSize(e.label, e.method) : undefined,
      })),
      options: {
        'elk.layered.cycleBreaking.strategy': 'MODEL_ORDER',
        'elk.layered.spacing.nodeNodeBetweenLayers': '56',
        'elk.layered.nodePlacement.strategy': 'NETWORK_SIMPLEX',
        // A process is a long chain: wrap it into rows that fit the screen, so "fit all" stays readable.
        'elk.layered.wrapping.strategy': 'MULTI_EDGE',
        'elk.aspectRatio': String(Math.round(canvasAspect() * 55) / 100),
        'elk.layered.wrapping.cutting.strategy': 'ARD',
        'elk.layered.wrapping.additionalEdgeSpacing': '24',
      },
    };
  });

  /** Absolute position of every drawn node (block members are offset inside their block). */
  const positions = useMemo(() => {
    const map = new Map<string, { x: number; y: number }>();
    if (!result) return map;
    for (const n of model.nodes) {
      const blockId = blocks.blockOf.get(n.id);
      if (blockId) {
        const p = result.positions.get(blockId);
        const m = blocks.members.get(n.id)!;
        if (p) map.set(n.id, { x: p.x + m.x, y: p.y + m.y });
      } else {
        const p = result.positions.get(n.id);
        if (p) map.set(n.id, p);
      }
    }
    return map;
  }, [result, model, blocks]);

  const focusSet = useMemo(() => (focus && model.nodes.some((n) => n.id === focus) ? neighbourhood(model, focus, hops) : null), [focus, hops, model]);
  const hoverSet = useMemo(() => (hovered ? neighbourhood(model, hovered, 1) : null), [hovered, model]);
  const lineage = useMemo(() => (field ? lineageEdges(model, index, field) : null), [field, model, index]);
  const lineageNodes = useMemo(() => {
    if (!lineage) return null;
    const set = new Set<string>();
    for (const edge of model.edges) if (lineage.has(edge.id)) set.add(edge.source).add(edge.target);
    return set;
  }, [lineage, model]);
  const selectedLinks = useMemo(() => {
    if (!sel) return new Set<string>();
    if (index.links.has(sel)) return new Set([sel]);
    return new Set<string>();
  }, [sel, index]);

  const onChipClick = useCallback(
    (chip: HubChip) => {
      if (chip.links.length === 1) select(chip.links[0]);
      else select(`svc:${chip.hub}`);
    },
    [select],
  );

  const nodes: Node[] = useMemo(() => {
    if (!result) return [];
    return model.nodes.map((m) => {
      const position = positions.get(m.id) ?? { x: 0, y: 0 };
      const inFocus = !focusSet || focusSet.has(m.id);
      const inHover = !hoverSet || hoverSet.has(m.id);
      const inLineage = !lineageNodes || lineageNodes.has(m.id);
      const display = {
        dim: !inFocus || (!!lineageNodes && !inLineage),
        faint: inFocus && !inHover,
        selected: sel === m.id,
        emphasis: !!lineageNodes && inLineage && m.kind !== 'topic',
      };
      const base = { id: m.id, position, width: m.width, height: m.height, measured: { width: m.width, height: m.height }, draggable: false, connectable: false, selectable: false };
      switch (m.kind) {
        case 'service': {
          const service = index.servicesById.get(m.id)!;
          return {
            ...base,
            type: 'service',
            data: {
              ...display,
              service,
              color: index.teamColor(service.team),
              chips: m.chips,
              chipEmphasis: field ? m.chips.filter((c) => chipCarriesField(c, index, field)).map((c) => c.hub) : undefined,
              sensitiveOverlay: filters.sensitive,
              now,
              onChipClick,
            },
          };
        }
        case 'topic': {
          const topic = index.topics.get(m.id)!;
          const worst: Severity | undefined = worstSeverity(topic.issues.map((id) => index.issues.get(id)?.severity).filter((s): s is Severity => !!s));
          return { ...base, type: 'topic', data: { ...display, topic, worst } };
        }
        case 'external': {
          const external = index.externals.get(m.id)!;
          const sensitive = external.links.some((id) => (index.links.get(id)?.sensitive.length ?? 0) > 0);
          return { ...base, type: 'external', data: { ...display, external, sensitive: filters.sensitive && sensitive } };
        }
        case 'ghost':
          return { ...base, type: 'ghost', data: { ...display, ghost: index.ghosts.get(m.id)! } };
        case 'channels':
          return { ...base, type: 'channels', data: { ...display, name: index.graph.channels.name, count: index.graph.channels.endpoints.length } };
      }
    });
  }, [model, result, positions, focusSet, hoverSet, lineageNodes, sel, index, field, filters.sensitive, now, onChipClick]);

  const edges: FlowEdge[] = useMemo(() => {
    if (!result) return [];
    const nodeById = new Map(model.nodes.map((n) => [n.id, n]));
    const stub = (e: (typeof model.edges)[number]) => {
      const sp = positions.get(e.source);
      const tp = positions.get(e.target);
      const sn = nodeById.get(e.source);
      const tn = nodeById.get(e.target);
      if (!sp || !tp || !sn || !tn) return undefined;
      const x = Math.min(sp.x + 22, tp.x + 22);
      return tp.y >= sp.y + sn.height
        ? [{ x, y: sp.y + sn.height }, { x, y: tp.y }]
        : [{ x, y: sp.y }, { x, y: tp.y + tn.height }];
    };
    return model.edges.map((e) => {
      let route: { points?: { x: number; y: number }[]; label?: { x: number; y: number } } | undefined;
      if (blocks.home.get(e.target) === e.source) {
        route = { points: stub(e) };
      } else {
        const raw = result.edges.get(e.id);
        route = raw ? { points: [...raw.points], label: raw.label } : undefined;
        // a member narrower than its block: run the line from its own right side to the block edge
        const sp = positions.get(e.source);
        const sn = nodeById.get(e.source);
        if (route?.points?.length && sp && sn && blocks.blockOf.has(e.source)) {
          const first = route.points[0];
          const right = sp.x + sn.width;
          if (first.x > right + 0.5) route.points.unshift({ x: right, y: first.y });
        }
      }
      const inFocus = !focusSet || (focusSet.has(e.source) && focusSet.has(e.target));
      const inHover = !hoverSet || (hoverSet.has(e.source) && hoverSet.has(e.target) && (e.source === hovered || e.target === hovered || e.source.startsWith('topic:') || e.target.startsWith('topic:')));
      const isLineage = !!lineage && lineage.has(e.id);
      const data: FlowEdgeData = {
        kind: e.kind,
        status: e.status,
        points: route?.points,
        labelPos: route?.label,
        label: e.label,
        method: e.method,
        links: e.links,
        sensitive: e.sensitive,
        sensitiveOverlay: filters.sensitive,
        dim: !inFocus || (!!lineage && !isLineage),
        faint: (inFocus && !inHover) || (filters.sensitive && !e.sensitive),
        lineage: isLineage,
        selected: e.links.some((l) => selectedLinks.has(l)),
        showLabel: e.kind === 'REST',
        onLabelClick: e.links.length ? () => select(e.links[0]) : undefined,
      };
      const stroke = edgeStroke(data);
      return {
        id: e.id,
        source: e.source,
        target: e.target,
        type: 'status',
        data,
        markerEnd: { type: MarkerType.ArrowClosed, color: stroke, width: 16, height: 16 },
        zIndex: data.selected || isLineage ? 10 : e.status !== 'OK' ? 5 : 0,
      };
    });
  }, [model, result, positions, blocks, focusSet, hoverSet, hovered, lineage, filters.sensitive, selectedLinks, select]);

  // ---- camera
  const firstFit = useRef(false);
  const fitAll = useCallback(
    (animate = true) => {
      // Fit ELK's whole drawing, edges included: wrapped edges run outside the node bounds fitView knows about.
      if (result && result.width > 0 && result.height > 0) {
        void rf.fitBounds(
          { x: 0, y: 0, width: result.width, height: result.height },
          { padding: 0.04, duration: animate ? cameraDuration() : 0 },
        );
        return;
      }
      void rf.fitView({ padding: 0.06, duration: animate ? cameraDuration() : 0, maxZoom: 1.1 });
    },
    [rf, result],
  );

  const cameraTargets = useCallback(
    (id: string): string[] => {
      const present = new Set(model.nodes.map((n) => n.id));
      const kind = index.kindOf(id);
      let ids: string[] = [];
      if (kind === 'link') {
        for (const edge of model.edges) if (edge.links.includes(id)) ids.push(edge.source, edge.target);
        if (!ids.length) {
          const link = index.links.get(id);
          if (link?.fromService) ids.push(`svc:${link.fromService}`);
        }
      } else if (kind === 'field') {
        const name = id.slice('field:'.length);
        const set = lineageEdges(model, index, name);
        for (const edge of model.edges) if (set.has(edge.id)) ids.push(edge.source, edge.target);
      } else if (kind === 'service' && focusSet && focus === id) {
        ids = [...focusSet];
      } else {
        const node = index.mapNodeOf(id);
        if (node) ids.push(node);
        if (kind === 'ghost') {
          const ghost = index.ghosts.get(id);
          for (const caller of ghost?.callers ?? []) {
            const op = index.ops.get(caller);
            if (op) ids.push(`svc:${op.service}`);
          }
        }
      }
      // folded hubs: show the callers that carry the chip
      const expanded: string[] = [];
      for (const n of ids) {
        if (present.has(n)) expanded.push(n);
        else if (n.startsWith('svc:') && model.folded.has(n.slice(4))) {
          for (const m of model.nodes) if (m.chips.some((c) => c.hub === n.slice(4))) expanded.push(m.id);
        }
      }
      return [...new Set(expanded)];
    },
    [model, index, focus, focusSet],
  );

  const moveCamera = useCallback(
    (ids: string[], animate = true) => {
      const targets = [...new Set(ids.flatMap(cameraTargets))];
      if (!targets.length) return;
      void rf.fitView({
        nodes: targets.map((id) => ({ id })),
        padding: targets.length === 1 ? 0.9 : 0.3,
        duration: animate ? cameraDuration() : 0,
        maxZoom: 1.15,
      });
    },
    [cameraTargets, rf],
  );

  useEffect(() => {
    if (!initialized || !result) return;
    if (!firstFit.current) {
      firstFit.current = true;
      if (focus) moveCamera([focus], false);
      else if (sel) moveCamera([sel], false);
      else fitAll(false);
      return;
    }
  }, [initialized, result, focus, sel, moveCamera, fitAll]);

  // refit when the layout changes (filters)
  const lastKey = useRef(key);
  useEffect(() => {
    if (!initialized || !result || lastKey.current === key) return;
    lastKey.current = key;
    window.setTimeout(() => (focus ? moveCamera([focus], false) : fitAll(false)), 30);
  }, [key, initialized, result, focus, moveCamera, fitAll]);

  // focus changes from clicks
  const lastFocus = useRef(focus);
  useEffect(() => {
    if (lastFocus.current === focus) return;
    lastFocus.current = focus;
    if (!initialized) return;
    if (focus) window.setTimeout(() => moveCamera([focus]), 20);
  }, [focus, hops, initialized, moveCamera]);

  // The drawer opening or closing resizes the canvas: keep the focused neighbourhood in view.
  const canvasWidth = useStore((state) => state.width);
  const lastWidth = useRef(canvasWidth);
  useEffect(() => {
    if (Math.abs(lastWidth.current - canvasWidth) < 2) return;
    lastWidth.current = canvasWidth;
    if (!initialized || !result) return;
    const timer = window.setTimeout(() => {
      if (focus) moveCamera([focus], false);
      else if (sel) moveCamera([sel], false);
    }, 30);
    return () => window.clearTimeout(timer);
  }, [canvasWidth, initialized, result, focus, sel, moveCamera]);

  useEffect(() => onFit(() => fitAll()), [fitAll]);
  useEffect(() => onFocus((ids) => window.setTimeout(() => moveCamera(ids), 20)), [moveCamera]);

  const onNodeClick = useCallback(
    (_: unknown, node: Node) => {
      setMenu(null);
      select(node.id, { focus: true, camera: false });
    },
    [select],
  );

  const onKeyDown = useCallback(
    (e: React.KeyboardEvent) => {
      if (e.key !== 'Enter' && e.key !== ' ') return;
      const target = (e.target as HTMLElement).closest('.react-flow__node');
      const id = target?.getAttribute('data-id');
      if (id) {
        e.preventDefault();
        select(id, { focus: true });
      }
    },
    [select],
  );

  const noVisible = result && model.nodes.length === 0;

  return (
    <div className="relative h-full w-full" onKeyDown={onKeyDown}>
      <ReactFlow
        nodes={nodes}
        edges={edges}
        nodeTypes={mapNodeTypes}
        edgeTypes={edgeTypes}
        colorMode={theme}
        minZoom={0.12}
        maxZoom={2.2}
        nodesDraggable={false}
        nodesConnectable={false}
        elementsSelectable={false}
        onlyRenderVisibleElements={false}
        attributionPosition="top-right"
        ariaLabelConfig={FLOW_ARIA_LABELS}
        onNodeClick={onNodeClick}
        onEdgeClick={(_, edge) => {
          const links = (edge.data as FlowEdgeData | undefined)?.links ?? [];
          if (links.length) select(links[0], { camera: false });
        }}
        onNodeMouseEnter={(_, node) => setHovered(node.id)}
        onNodeMouseLeave={() => setHovered(null)}
        onPaneClick={() => {
          setMenu(null);
          if (sel || focus) update({ sel: null, focus: null });
        }}
        onNodeContextMenu={(e, node) => {
          e.preventDefault();
          setMenu({ x: e.clientX, y: e.clientY, nodeId: node.id });
        }}
        onMoveStart={() => setMenu(null)}
      >
        <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} />
        <Controls showInteractive={false} position="bottom-left" />
        <MiniMap
          position="bottom-right"
          pannable
          zoomable
          nodeStrokeWidth={2}
          nodeColor={(n) => (n.type === 'service' ? index.teamColor((n.data as { service?: { team?: string } }).service?.team) : n.type === 'ghost' ? '#f87171' : '#cbd5e1')}
          maskColor={theme === 'dark' ? 'rgb(11 15 23 / 0.7)' : 'rgb(241 245 249 / 0.7)'}
          style={{ width: 168, height: 112 }}
        />
      </ReactFlow>
      {!result ? (
        <div className="absolute inset-0">
          <CanvasSkeleton />
        </div>
      ) : null}
      <Overlays
        index={index}
        focusName={focus ? index.servicesById.get(focus)?.name ?? focus.replace(/^[a-z]+:/, '') : null}
        hops={hops}
        field={field}
        lineageCount={field ? index.fieldLinks.get(field)?.length ?? 0 : 0}
        sensitive={filters.sensitive}
        onClearFocus={() => update({ focus: null })}
        onHops={(h) => update({ hops: h === 1 ? null : '2' }, { replace: true })}
        onClearField={() => update({ field: null, sel: sel?.startsWith('field:') ? null : sel })}
        onClearSensitive={() => url.setFilters({ ...filters, sensitive: false })}
      />
      {noVisible ? (
        <div className="absolute inset-0 bg-[var(--canvas-bg)]">
          <EmptyState
            icon={<FilterX className="size-5" />}
            title="Под фильтры ничего не подходит"
            action={
              !filtersAreDefault(filters) ? (
                <Button onClick={() => url.setFilters(DEFAULT_FILTERS)}>Сбросить фильтры</Button>
              ) : undefined
            }
          >
            Включите обратно какие-нибудь команды, типы связей или аудитории на левой панели.
          </EmptyState>
        </div>
      ) : null}
      {menu ? <ContextMenu menu={menu} index={index} onClose={() => setMenu(null)} /> : null}
    </div>
  );
}

function Overlays(props: {
  index: GraphIndex;
  focusName: string | null;
  hops: 1 | 2;
  field: string | null;
  lineageCount: number;
  sensitive: boolean;
  onClearFocus: () => void;
  onHops: (h: 1 | 2) => void;
  onClearField: () => void;
  onClearSensitive: () => void;
}) {
  const sensitiveLinks = props.index.graph.links.filter((l) => l.sensitive.length > 0).length;
  if (!props.focusName && !props.field && !props.sensitive) return null;
  return (
    <div className="pointer-events-none absolute inset-x-0 top-3 z-10 flex flex-wrap items-center justify-center gap-2 px-4">
      {props.focusName ? (
        <div className="pointer-events-auto flex items-center gap-2 rounded-full border border-slate-200 bg-white/95 py-1 pr-1 pl-3 text-[12px] shadow-sm backdrop-blur dark:border-slate-700 dark:bg-slate-900/95">
          <Crosshair className="size-3.5 text-blue-600 dark:text-blue-400" aria-hidden />
          <span className="text-slate-600 dark:text-slate-300">
            Фокус: <span className="font-medium text-slate-900 dark:text-white">{props.focusName}</span>
          </span>
          <div className="flex rounded-full bg-slate-100 p-0.5 dark:bg-slate-800" role="group" aria-label="Радиус окружения">
            {([1, 2] as const).map((h) => (
              <button
                key={h}
                type="button"
                onClick={() => props.onHops(h)}
                className={cx(
                  'rounded-full px-2 py-0.5 text-[11px] font-medium transition-colors',
                  props.hops === h ? 'bg-white text-slate-900 shadow-xs dark:bg-slate-700 dark:text-white' : 'text-slate-500 hover:text-slate-800 dark:text-slate-400',
                )}
                aria-pressed={props.hops === h}
              >
                {plural(h, 'шаг', 'шага', 'шагов')}
              </button>
            ))}
          </div>
          <button type="button" onClick={props.onClearFocus} className="rounded-full p-1 text-slate-400 hover:bg-slate-100 hover:text-slate-700 dark:hover:bg-slate-800" aria-label="Снять фокус">
            <X className="size-3.5" />
          </button>
        </div>
      ) : null}
      {props.field ? (
        <div className="pointer-events-auto flex items-center gap-2 rounded-full border border-blue-200 bg-blue-50/95 py-1 pr-1 pl-3 text-[12px] shadow-sm backdrop-blur dark:border-blue-400/30 dark:bg-blue-950/80">
          <Fingerprint className="size-3.5 text-blue-600 dark:text-blue-300" aria-hidden />
          <span className="text-blue-900 dark:text-blue-100">
            Путь данных <span className="font-mono font-semibold">{props.field}</span> · передаётся по {plural(props.lineageCount, 'связи', 'связям', 'связям')}
          </span>
          <button type="button" onClick={props.onClearField} className="rounded-full p-1 text-blue-500 hover:bg-blue-100 dark:hover:bg-blue-900" aria-label="Убрать путь данных">
            <X className="size-3.5" />
          </button>
        </div>
      ) : null}
      {props.sensitive ? (
        <div className="pointer-events-auto flex items-center gap-2 rounded-full border border-violet-200 bg-violet-50/95 py-1 pr-1 pl-3 text-[12px] shadow-sm backdrop-blur dark:border-violet-400/30 dark:bg-violet-950/70">
          <ShieldAlert className="size-3.5 text-violet-600 dark:text-violet-300" aria-hidden />
          <span className="text-violet-900 dark:text-violet-100">Чувствительные данные · {plural(sensitiveLinks, 'связь передаёт', 'связи передают', 'связей передают')} персональные или карточные данные</span>
          <button type="button" onClick={props.onClearSensitive} className="rounded-full p-1 text-violet-500 hover:bg-violet-100 dark:hover:bg-violet-900" aria-label="Выключить слой чувствительных данных">
            <X className="size-3.5" />
          </button>
        </div>
      ) : null}
    </div>
  );
}

/** Width / height of the canvas area, roughly: the window minus the top bar and the filter panel. */
function canvasAspect(): number {
  if (typeof window === 'undefined') return 1.6;
  const width = Math.max(600, window.innerWidth - 260);
  const height = Math.max(400, window.innerHeight - 60);
  return Math.round((width / height) * 100) / 100;
}
