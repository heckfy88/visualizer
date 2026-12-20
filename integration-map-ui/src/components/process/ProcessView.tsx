import {
  Background,
  BackgroundVariant,
  Controls,
  MarkerType,
  ReactFlow,
  ReactFlowProvider,
  useNodesInitialized,
  useReactFlow,
  type Node,
} from '@xyflow/react';
import '@xyflow/react/dist/style.css';
import { BookmarkPlus, ChevronDown, CircleAlert, Workflow } from 'lucide-react';
import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import type { Preset, Severity, TraceResponse } from '../../api/types';
import { cameraDuration, onFit, onFocus } from '../../lib/events';
import { worstSeverity, type GraphIndex } from '../../lib/graphIndex';
import { useLayout } from '../../lib/layout';
import type { HubChip } from '../../lib/mapModel';
import { buildProcessModel, type ProcessModel } from '../../lib/processModel';
import { useTrace } from '../../state/data';
import { useSelect } from '../../state/selection';
import { useUrlState } from '../../state/url';
import { ContextMenu, type MenuState } from '../common/ContextMenu';
import { CanvasSkeleton } from '../common/Skeletons';
import { copyText, toast } from '../common/Toast';
import { plural } from '../../lib/format';
import { Button, cx, EmptyState, FLOW_ARIA_LABELS } from '../common/ui';
import { edgeStroke, edgeTypes, labelSize, type FlowEdge, type FlowEdgeData } from '../map/StatusEdge';
import { processNodeTypes } from './nodes';
import { StepBar } from './StepBar';
import { presetYaml } from './yaml';

export function ProcessView({ index, theme }: { index: GraphIndex; theme: 'light' | 'dark' }) {
  const url = useUrlState();
  const preset = url.preset ? index.graph.presets.find((p) => p.id === url.preset) : undefined;
  const from = url.from ?? (preset && !preset.broken ? preset.from ?? null : null);
  return (
    <ReactFlowProvider>
      <ProcessScreen index={index} preset={preset} from={from} theme={theme} />
    </ReactFlowProvider>
  );
}

function ProcessScreen({ index, preset, from, theme }: { index: GraphIndex; preset?: Preset; from: string | null; theme: 'light' | 'dark' }) {
  const url = useUrlState();
  const { trace, error } = useTrace(from);
  const model = useMemo(() => (trace ? buildProcessModel(trace, index, url.filters.fold) : undefined), [trace, index, url.filters.fold]);
  const maxStep = model?.maxStep ?? 0;
  const step = Math.min(url.step, maxStep);
  const [playing, setPlaying] = useState(false);

  const setStep = useCallback(
    (next: number) => {
      const clamped = Math.max(0, Math.min(maxStep, next));
      url.update({ step: clamped || null }, { replace: true });
    },
    [maxStep, url],
  );

  // keyboard: ← → space
  useEffect(() => {
    if (!trace) return;
    const onKey = (e: KeyboardEvent) => {
      const target = e.target as HTMLElement;
      if (target.closest('input, textarea, select, [contenteditable="true"], [role="dialog"]')) return;
      if (e.metaKey || e.ctrlKey || e.altKey) return;
      if (e.key === 'ArrowRight') {
        e.preventDefault();
        setPlaying(false);
        setStep(step + 1);
      } else if (e.key === 'ArrowLeft') {
        e.preventDefault();
        setPlaying(false);
        setStep(step - 1);
      } else if (e.key === ' ' && !target.closest('button')) {
        e.preventDefault();
        setPlaying((p) => !p);
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [trace, step, setStep]);

  // play
  useEffect(() => {
    if (!playing) return;
    if (step >= maxStep) {
      setPlaying(false);
      return;
    }
    const timer = window.setTimeout(() => setStep(step + 1), step === 0 ? 900 : 2600);
    return () => window.clearTimeout(timer);
  }, [playing, step, maxStep, setStep]);

  return (
    <div className="flex h-full flex-col">
      <ProcessToolbar index={index} preset={preset} from={from} trace={trace} />
      <div className="relative min-h-0 flex-1">
        {!from ? (
          <PresetGallery index={index} brokenSelected={preset?.broken ? preset : undefined} />
        ) : error ? (
          <EmptyState icon={<CircleAlert className="size-5" />} title="Не удалось построить трассировку">
            {error}
          </EmptyState>
        ) : !trace || !model ? (
          <CanvasSkeleton />
        ) : (
          <ProcessCanvas index={index} trace={trace} model={model} step={step} theme={theme} onStep={(s) => { setPlaying(false); setStep(s); }} />
        )}
      </div>
      {trace && model ? (
        <StepBar
          index={index}
          trace={trace}
          preset={preset}
          step={step}
          maxStep={maxStep}
          playing={playing}
          onStep={(s) => {
            setPlaying(false);
            setStep(s);
          }}
          onTogglePlay={() => {
            if (!playing && step >= maxStep) setStep(0);
            setPlaying((p) => !p);
          }}
        />
      ) : null}
    </div>
  );
}

function ProcessToolbar({ index, preset, from, trace }: { index: GraphIndex; preset?: Preset; from: string | null; trace?: TraceResponse }) {
  const url = useUrlState();
  const [open, setOpen] = useState(false);
  const ref = useRef<HTMLDivElement>(null);
  useEffect(() => {
    if (!open) return;
    const onDown = (e: MouseEvent) => {
      if (ref.current && !ref.current.contains(e.target as globalThis.Node)) setOpen(false);
    };
    const onKey = (e: KeyboardEvent) => e.key === 'Escape' && setOpen(false);
    window.addEventListener('mousedown', onDown);
    window.addEventListener('keydown', onKey);
    return () => {
      window.removeEventListener('mousedown', onDown);
      window.removeEventListener('keydown', onKey);
    };
  }, [open]);

  const entryOp = from && !from.startsWith('topic:') ? index.ops.get(from) : undefined;
  const title =
    preset && !url.from ? preset.name : entryOp ? `${entryOp.service} · ${entryOp.label}` : trace?.title ?? from ?? 'Выберите процесс';
  const activations = trace?.nodes.filter((n) => n.type === 'ACTIVATION').length ?? 0;
  const steps = trace ? Math.max(0, ...trace.steps.map((s) => s.step)) : 0;

  const save = async () => {
    if (!trace) return;
    const yaml = presetYaml(index, trace, preset && !url.from ? preset : undefined);
    const ok = await copyText(yaml);
    toast(ok ? 'Сценарий скопирован как YAML' : 'Не удалось скопировать', ok ? 'Вставьте его в integration-map.presets в map-config/application.yml' : yaml);
  };

  return (
    <div className="flex h-12 shrink-0 items-center gap-3 border-b border-slate-200 bg-white px-3 dark:border-slate-800 dark:bg-[#0f141d]">
      <div ref={ref} className="relative min-w-0">
        <button
          type="button"
          onClick={() => setOpen((o) => !o)}
          className="flex h-8 max-w-[420px] min-w-0 items-center gap-2 rounded-md border border-slate-200 bg-white px-2.5 text-[13px] font-medium text-slate-800 shadow-xs hover:bg-slate-50 dark:border-slate-700 dark:bg-slate-900 dark:text-slate-100 dark:hover:bg-slate-800"
          aria-haspopup="listbox"
          aria-expanded={open}
        >
          <Workflow className="size-4 shrink-0 text-blue-600 dark:text-blue-400" aria-hidden />
          <span className="truncate">{title}</span>
          <ChevronDown className="size-4 shrink-0 text-slate-400" aria-hidden />
        </button>
        {open ? (
          <div className="absolute top-10 left-0 z-30 w-[440px] rounded-lg border border-slate-200 bg-white p-1 shadow-lg dark:border-slate-700 dark:bg-slate-900" role="listbox">
            <div className="px-2 pt-1.5 pb-1 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">Сценарии</div>
            {index.graph.presets.map((p) => (
              <button
                key={p.id}
                type="button"
                role="option"
                aria-selected={preset?.id === p.id && !url.from}
                disabled={p.broken}
                onClick={() => {
                  setOpen(false);
                  url.update({ preset: p.id, from: null, step: null, sel: null });
                }}
                className={cx(
                  'flex w-full flex-col items-start gap-0.5 rounded-md px-2 py-2 text-left',
                  p.broken ? 'cursor-not-allowed' : 'hover:bg-slate-100 dark:hover:bg-slate-800',
                  preset?.id === p.id && !url.from && 'bg-blue-50 dark:bg-blue-500/10',
                )}
              >
                <span className={cx('flex items-center gap-1.5 text-[13px] font-medium', p.broken ? 'text-slate-500 dark:text-slate-400' : 'text-slate-900 dark:text-slate-100')}>
                  {p.broken ? <CircleAlert className="size-3.5 text-red-600 dark:text-red-400" aria-label="не работает" /> : null}
                  {p.name}
                </span>
                {p.broken ? (
                  <span className="text-[12px] text-red-700 dark:text-red-300">Не работает: {p.reason}</span>
                ) : p.description ? (
                  <span className="line-clamp-2 text-[12px] text-slate-500 dark:text-slate-400">{p.description}</span>
                ) : null}
              </button>
            ))}
            <div className="mt-1 border-t border-slate-100 px-2 pt-2 pb-1.5 text-[12px] text-slate-500 dark:border-slate-800 dark:text-slate-400">
              Чтобы проследить что-то другое, щёлкните правой кнопкой по сервису на карте или нажмите <span className="font-medium">«Проследить отсюда»</span> в карточке операции.
            </div>
          </div>
        ) : null}
      </div>
      {trace ? (
        <div className="hidden min-w-0 items-center gap-2 text-[12px] text-slate-500 xl:flex dark:text-slate-400">
          <span className="truncate font-mono text-slate-600 dark:text-slate-300">{trace.title}</span>
          <span>·</span>
          <span className="whitespace-nowrap">
            {plural(steps, 'шаг', 'шага', 'шагов')} · {plural(activations, 'активация', 'активации', 'активаций')}
          </span>
          {trace.truncated ? (
            <span className="inline-flex items-center gap-1 rounded bg-amber-50 px-1.5 py-0.5 text-amber-700 dark:bg-amber-400/10 dark:text-amber-300" title={trace.truncatedReason}>
              <CircleAlert className="size-3" /> обрезано
            </span>
          ) : null}
        </div>
      ) : null}
      <div className="ml-auto flex items-center gap-2">
        {trace ? (
          <Button onClick={save} title="Скопировать YAML-фрагмент для map-config" className="shrink-0 whitespace-nowrap">
            <BookmarkPlus className="size-4" aria-hidden /> Сохранить как сценарий
          </Button>
        ) : null}
      </div>
    </div>
  );
}

function PresetGallery({ index, brokenSelected }: { index: GraphIndex; brokenSelected?: Preset }) {
  const url = useUrlState();
  const presets = index.graph.presets;
  return (
    <div className="h-full overflow-y-auto bg-[var(--canvas-bg)] p-8">
      <div className="mx-auto max-w-3xl">
        <h2 className="text-lg font-semibold text-slate-900 dark:text-slate-100">Бизнес-процесс по шагам</h2>
        <p className="mt-1 text-sm text-slate-600 dark:text-slate-400">
          Процесс прослеживается от точки входа через все вызовы и сообщения, шаг за шагом. Выберите сценарий или щёлкните правой кнопкой по сервису
          на карте и выберите <span className="font-medium">«Проследить отсюда»</span>.
        </p>
        {brokenSelected ? (
          <div className="mt-4 flex items-start gap-2 rounded-lg border border-red-200 bg-red-50 p-3 text-sm text-red-800 dark:border-red-400/30 dark:bg-red-400/10 dark:text-red-200">
            <CircleAlert className="mt-0.5 size-4 shrink-0" />
            <div>
              <div className="font-medium">Сценарий «{brokenSelected.name}» не работает</div>
              <div className="mt-0.5">{brokenSelected.reason}</div>
            </div>
          </div>
        ) : null}
        {presets.length === 0 ? (
          <div className="mt-6 rounded-lg border border-dashed border-slate-300 p-6 text-sm text-slate-600 dark:border-slate-700 dark:text-slate-400">
            Сценариев пока нет. Добавьте их в <code className="font-mono text-[12px]">integration-map.presets</code> в <code className="font-mono text-[12px]">map-config/application.yml</code>.
          </div>
        ) : (
          <div className="mt-6 grid gap-3 sm:grid-cols-2">
            {presets.map((p) => (
              <button
                key={p.id}
                type="button"
                disabled={p.broken}
                onClick={() => url.update({ preset: p.id, from: null, step: null })}
                className={cx(
                  'flex flex-col items-start rounded-xl border bg-white p-4 text-left shadow-xs transition-shadow dark:bg-[#131a26]',
                  p.broken ? 'cursor-not-allowed border-dashed border-red-300 dark:border-red-400/40' : 'border-slate-200 hover:shadow-md dark:border-slate-700',
                )}
              >
                <span className="flex items-center gap-1.5 text-sm font-semibold text-slate-900 dark:text-slate-100">
                  {p.broken ? <CircleAlert className="size-4 text-red-600 dark:text-red-400" /> : <Workflow className="size-4 text-blue-600 dark:text-blue-400" />}
                  {p.name}
                </span>
                <span className="mt-1 line-clamp-3 text-[13px] text-slate-600 dark:text-slate-400">{p.broken ? `Не работает: ${p.reason}` : p.description ?? 'Без описания.'}</span>
                <span className="mt-3 truncate font-mono text-[11px] text-slate-500 dark:text-slate-400">
                  {p.entry.topic ? `топик ${p.entry.topic}` : `${p.entry.service} · ${p.entry.method ?? ''} ${p.entry.path ?? p.entry.operation ?? ''}`}
                </span>
              </button>
            ))}
          </div>
        )}
      </div>
    </div>
  );
}

function ProcessCanvas({
  index,
  trace,
  model,
  step,
  theme,
  onStep,
}: {
  index: GraphIndex;
  trace: TraceResponse;
  model: ProcessModel;
  step: number;
  theme: 'light' | 'dark';
  onStep: (step: number) => void;
}) {
  const url = useUrlState();
  const select = useSelect();
  const rf = useReactFlow();
  const initialized = useNodesInitialized();
  const [menu, setMenu] = useState<MenuState | null>(null);
  const key = useMemo(
    () => `${trace.from}|${url.filters.fold}|${model.nodes.map((n) => `${n.id}:${n.height}`).join(',')}|${model.edges.length}`,
    [trace.from, url.filters.fold, model],
  );
  const { result } = useLayout(key, () => ({
    nodes: model.nodes.map((n) => ({ id: n.id, width: n.width, height: n.height, layoutOptions: { 'elk.partitioning.partition': String(n.partition) } })),
    edges: model.edges
      .filter((e) => !e.backward)
      .map((e) => ({ id: e.id, source: e.source, target: e.target, label: e.kind === 'REST' ? labelSize(e.label, e.method) : e.kind === 'SCHEDULE' ? { width: Math.ceil((e.label?.length ?? 8) * 6.6) + 34, height: 20 } : undefined })),
    options: {
      'elk.partitioning.activate': 'true',
      'elk.layered.spacing.nodeNodeBetweenLayers': '70',
      'elk.spacing.nodeNode': '26',
      'elk.layered.nodePlacement.strategy': 'NETWORK_SIMPLEX',
      'elk.padding': '[top=70,left=30,bottom=30,right=30]',
    },
  }));

  const onChipClick = useCallback(
    (chip: HubChip) => {
      if (chip.links.length === 1) select(chip.links[0], { camera: false });
      else select(`svc:${chip.hub}`, { camera: false });
    },
    [select],
  );

  const stepNodes = useMemo(() => new Set(model.nodes.filter((n) => n.step === step).map((n) => n.id)), [model, step]);

  const nodes: Node[] = useMemo(() => {
    if (!result) return [];
    const list: Node[] = [];
    let minY = Infinity;
    for (const n of model.nodes) minY = Math.min(minY, result.positions.get(n.id)?.y ?? 0);
    // step headers above each activation column
    const columns = new Map<number, { x: number; width: number }>();
    for (const n of model.nodes) {
      if (n.type === 'topic' || n.step < 1) continue;
      const p = result.positions.get(n.id);
      if (!p) continue;
      const col = columns.get(n.step);
      const left = Math.min(col?.x ?? Infinity, p.x);
      const right = Math.max((col ? col.x + col.width : -Infinity), p.x + n.width);
      columns.set(n.step, { x: left, width: right - left });
    }
    for (const [s, col] of columns) {
      list.push({
        id: `step-header-${s}`,
        type: 'stepHeader',
        position: { x: col.x + col.width / 2 - 52, y: minY - 52 },
        width: 104,
        height: 26,
        measured: { width: 104, height: 26 },
        draggable: false,
        selectable: false,
        focusable: false,
        data: { step: s, label: `Шаг ${s}`, active: step === s, done: step > s, onClick: onStep },
      });
    }
    for (const n of model.nodes) {
      const position = result.positions.get(n.id) ?? { x: 0, y: 0 };
      const isCurrent = step > 0 && n.step === step;
      const display = {
        dim: step > 0 && n.step > step,
        faint: step > 0 && n.step < step,
        selected: url.sel === n.id,
        emphasis: false,
      };
      const base = { id: n.id, position, width: n.width, height: n.height, measured: { width: n.width, height: n.height }, draggable: false, connectable: false, selectable: false };
      if (n.type === 'activation') {
        const op = n.trace.operation ? index.ops.get(n.trace.operation) : undefined;
        const issues = (op?.issues ?? []).map((id) => index.issues.get(id)).filter((i) => !!i);
        const worst: Severity | undefined = worstSeverity(issues.map((i) => i!.severity).filter((s) => s !== 'INFO'));
        const service = n.trace.service ?? op?.service;
        list.push({
          ...base,
          type: 'activation',
          data: {
            ...display,
            current: isCurrent,
            op,
            service,
            color: index.teamColor(service ? index.services.get(service)?.team : undefined),
            chips: n.chips,
            worst,
            issueCount: issues.filter((i) => i!.severity !== 'INFO').length,
            sensitiveOverlay: url.filters.sensitive,
            onChipClick,
          },
        });
      } else if (n.type === 'topic') {
        const topic = index.topics.get(n.id) ?? { id: n.id, name: n.id.replace(/^topic:/, ''), producers: [], consumers: [], links: [], issues: [] };
        const worst = worstSeverity(topic.issues.map((id) => index.issues.get(id)?.severity).filter((s): s is Severity => !!s));
        list.push({ ...base, type: 'topic', data: { ...display, emphasis: isCurrent, topic, worst } });
      } else if (n.type === 'external') {
        const external = index.externals.get(n.id) ?? { id: n.id, name: n.id.replace(/^ext:(name:)?/, ''), callers: [], services: [], links: [], issues: [] };
        list.push({ ...base, type: 'external', data: { ...display, emphasis: isCurrent, external, sensitive: url.filters.sensitive && external.links.some((l) => (index.links.get(l)?.sensitive.length ?? 0) > 0) } });
      } else if (n.type === 'ghost') {
        const ghost = index.ghosts.get(n.id) ?? { id: n.id, type: 'UNRESOLVED_TOPIC' as const, label: 'не определён', callers: [], links: [], issues: [] };
        list.push({ ...base, type: 'ghost', data: { ...display, emphasis: isCurrent, ghost } });
      } else {
        list.push({ ...base, type: 'channels', data: { ...display, name: index.graph.channels.name, count: index.graph.channels.endpoints.length } });
      }
    }
    return list;
  }, [model, result, step, url.sel, url.filters.sensitive, index, onChipClick, onStep]);

  const edges: FlowEdge[] = useMemo(() => {
    if (!result) return [];
    return model.edges.map((e) => {
      const route = e.backward ? undefined : result.edges.get(e.id);
      const data: FlowEdgeData = {
        kind: e.kind,
        status: e.status,
        points: route?.points,
        labelPos: route?.label,
        label: e.kind === 'REST' || e.kind === 'SCHEDULE' ? e.label : undefined,
        method: e.method,
        links: e.links,
        sensitive: e.sensitive,
        sensitiveOverlay: url.filters.sensitive,
        dim: step > 0 && e.step > step,
        faint: step > 0 && e.step < step,
        emphasis: step > 0 && e.step === step,
        selected: !!url.sel && e.links.includes(url.sel),
        possible: e.possible,
        inferred: e.inferred,
        loop: e.loop,
        showLabel: true,
        onLabelClick: e.links.length ? () => select(e.links[0], { camera: false }) : undefined,
      };
      const stroke = edgeStroke(data);
      return {
        id: e.id,
        source: e.source,
        target: e.target,
        type: 'status',
        data,
        markerEnd: { type: MarkerType.ArrowClosed, color: stroke, width: 16, height: 16 },
        zIndex: data.emphasis ? 10 : 0,
      };
    });
  }, [model, result, step, url.filters.sensitive, url.sel, select]);

  // camera: whole process on load, then the current step
  const lastStep = useRef<number | null>(null);
  const lastKey = useRef<string | null>(null);
  const fitAll = useCallback(
    (animate = true) => void rf.fitView({ padding: 0.06, duration: animate ? cameraDuration() : 0, maxZoom: 1 }),
    [rf],
  );
  useEffect(() => {
    if (!initialized || !result) return;
    if (lastKey.current === key && lastStep.current === step) return;
    const timer = window.setTimeout(() => {
      const animate = lastKey.current === key; // a new trace or layout jumps, a step change glides
      lastKey.current = key;
      lastStep.current = step;
      if (step === 0) {
        fitAll(animate);
        return;
      }
      const ids = new Set<string>(stepNodes);
      for (const e of model.edges) if (e.step === step && !e.backward) ids.add(e.source);
      void rf.fitView({ nodes: [...ids].map((id) => ({ id })), padding: 0.22, duration: animate ? cameraDuration() : 0, maxZoom: 1.05 });
    }, 40);
    return () => window.clearTimeout(timer);
  }, [initialized, result, key, step, stepNodes, model, rf, fitAll]);

  useEffect(() => onFit(() => fitAll()), [fitAll]);
  useEffect(
    () =>
      onFocus((ids) => {
        const present = ids.filter((id) => model.nodes.some((n) => n.id === id));
        if (present.length) void rf.fitView({ nodes: present.map((id) => ({ id })), padding: 0.6, duration: cameraDuration(), maxZoom: 1.1 });
      }),
    [model, rf],
  );

  return (
    <div className="relative h-full w-full">
      <ReactFlow
        nodes={nodes}
        edges={edges}
        nodeTypes={processNodeTypes}
        edgeTypes={edgeTypes}
        colorMode={theme}
        ariaLabelConfig={FLOW_ARIA_LABELS}
        minZoom={0.1}
        maxZoom={2}
        nodesDraggable={false}
        nodesConnectable={false}
        elementsSelectable={false}
        attributionPosition="top-right"
        onNodeClick={(_, node) => {
          setMenu(null);
          if (node.type === 'stepHeader') return;
          const n = model.nodes.find((m) => m.id === node.id);
          select(n?.trace.operation ?? node.id, { camera: false });
        }}
        onEdgeClick={(_, edge) => {
          const links = (edge.data as FlowEdgeData | undefined)?.links ?? [];
          if (links.length) select(links[0], { camera: false });
        }}
        onNodeContextMenu={(e, node) => {
          e.preventDefault();
          if (node.type === 'stepHeader') return;
          const n = model.nodes.find((m) => m.id === node.id);
          setMenu({ x: e.clientX, y: e.clientY, nodeId: n?.trace.operation ?? node.id });
        }}
        onPaneClick={() => {
          setMenu(null);
          if (url.sel) url.update({ sel: null });
        }}
        onMoveStart={() => setMenu(null)}
      >
        <Background variant={BackgroundVariant.Dots} gap={22} size={1.2} />
        <Controls showInteractive={false} position="bottom-left" />
      </ReactFlow>
      {!result ? (
        <div className="absolute inset-0">
          <CanvasSkeleton />
        </div>
      ) : null}
      {menu ? <ContextMenu menu={menu} index={index} onClose={() => setMenu(null)} /> : null}
    </div>
  );
}
