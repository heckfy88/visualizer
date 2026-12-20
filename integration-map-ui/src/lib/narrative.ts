import type { OperationKind, TraceLink, TraceNode, TraceResponse } from '../api/types';
import { lastSegment, shortServiceName, type GraphIndex } from './graphIndex';

/** A plain-language account of what happens in one step of a process, built from descriptions. */

export type Tone = 'warn' | 'error' | 'sensitive' | 'muted';

export interface Note {
  text: string;
  tone: Tone;
}

export interface Call {
  name: string;
  target: string; // trace node id
  notes: Note[];
}

export interface NarrativeItem {
  nodeId: string;
  service?: string;
  kind?: OperationKind;
  label: string;
  description?: string;
  cause?: string;
  calls: Call[];
  publishes: { topic: string; target: string; notes: Note[] }[];
  continues: { label: string; target: string }[];
}

export function narrate(trace: TraceResponse, index: GraphIndex, step: number, foldHubs = false): NarrativeItem[] {
  const nodes = new Map(trace.nodes.map((n) => [n.id, n]));
  const incoming = new Map<string, TraceLink[]>();
  const outgoing = new Map<string, TraceLink[]>();
  for (const link of trace.links) {
    (incoming.get(link.to) ?? incoming.set(link.to, []).get(link.to)!).push(link);
    (outgoing.get(link.from) ?? outgoing.set(link.from, []).get(link.from)!).push(link);
  }
  const items: NarrativeItem[] = [];
  for (const node of trace.nodes) {
    if (node.step !== step || node.type !== 'ACTIVATION') continue;
    // shared services folded into chips are told as calls of their caller
    if (foldHubs && node.id !== trace.from && (node.hub || (node.service && index.hubs.has(node.service)))) continue;
    const op = node.operation ? index.ops.get(node.operation) : undefined;
    const item: NarrativeItem = {
      nodeId: node.id,
      service: node.service ?? op?.service,
      kind: op?.kind,
      label: op?.label ?? node.id,
      description: op?.description,
      cause: cause(incoming.get(node.id) ?? [], nodes, index),
      calls: [],
      publishes: [],
      continues: [],
    };
    const calls = new Map<string, Call>();
    for (const link of outgoing.get(node.id) ?? []) {
      const target = nodes.get(link.to);
      if (!target) continue;
      const graphLink = link.graphLink ? index.links.get(link.graphLink) : undefined;
      if (link.type === 'SCHEDULE') {
        item.continues.push({ label: link.label, target: link.to });
        continue;
      }
      if (link.type === 'KAFKA') {
        const notes: Note[] = [];
        if (target.type === 'GHOST') {
          item.publishes.push({ topic: 'топик, вычисляемый во время работы', target: link.to, notes: [{ text: 'не определён', tone: 'error' }] });
          continue;
        }
        const topic = index.topics.get(target.id);
        if (topic && topic.consumers.length === 0) notes.push({ text: 'его никто не читает', tone: 'muted' });
        if (link.possible) notes.push({ text: 'возможно', tone: 'muted' });
        if (!item.publishes.some((p) => p.target === link.to)) item.publishes.push({ topic: topic?.name ?? target.id.replace(/^topic:/, ''), target: link.to, notes });
        continue;
      }
      if (link.type !== 'REST') continue;
      const name = targetName(target, index);
      const call = calls.get(name) ?? { name, target: link.to, notes: [] };
      const add = (note: Note) => {
        if (!call.notes.some((n) => n.text === note.text)) call.notes.push(note);
      };
      if (target.type === 'EXTERNAL') add({ text: 'внешняя система', tone: 'muted' });
      if (target.type === 'GHOST') add({ text: '✗ эндпоинт не найден', tone: 'error' });
      if (graphLink?.status === 'MISMATCH') add({ text: '⚠ расхождение контракта', tone: 'warn' });
      if (graphLink && graphLink.sensitive.length) {
        const fields = [...new Set(graphLink.sensitive.map((f) => lastSegment(f.path)))];
        add({ text: `передаёт ${fields.join(', ')}`, tone: target.type === 'EXTERNAL' ? 'sensitive' : 'muted' });
      }
      if (link.possible) add({ text: 'возможно', tone: 'muted' });
      if (link.loop) add({ text: '↺ цикл', tone: 'muted' });
      calls.set(name, call);
    }
    item.calls = [...calls.values()];
    items.push(item);
  }
  return items;
}

function targetName(node: TraceNode, index: GraphIndex): string {
  if (node.type === 'EXTERNAL') return index.externals.get(node.id)?.name ?? node.id.replace(/^ext:(name:)?/, '');
  if (node.type === 'GHOST') {
    const ghost = index.ghosts.get(node.id);
    return ghost?.service ? shortServiceName(ghost.service) : 'неизвестный эндпоинт';
  }
  return node.service ? shortServiceName(node.service) : node.id;
}

function cause(links: TraceLink[], nodes: Map<string, TraceNode>, index: GraphIndex): string | undefined {
  const first = links[0];
  if (!first) return undefined;
  if (first.type === 'CHANNEL') return 'Вызывается из веб- и мобильного приложения.';
  if (first.type === 'SCHEDULE') return `Запускается по расписанию (${first.label}) и забирает то, что сохранил предыдущий шаг.`;
  if (first.type === 'KAFKA') return undefined; // the label already says "on <topic>"
  const from = nodes.get(first.from);
  const op = from?.operation ? index.ops.get(from.operation) : undefined;
  const callers = [...new Set(links.map((l) => nodes.get(l.from)?.service).filter((s): s is string => !!s))];
  if (!callers.length && op) return `Вызывается из ${shortServiceName(op.service)}.`;
  return callers.length ? `Вызывается из ${callers.map(shortServiceName).join(', ')}.` : undefined;
}
