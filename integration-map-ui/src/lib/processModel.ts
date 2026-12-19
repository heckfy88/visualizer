import type { LinkStatus, TraceLink, TraceNode, TraceResponse } from '../api/types';
import { shortServiceName, worstStatus, type GraphIndex } from './graphIndex';
import type { HubChip } from './mapModel';
import { textWidth } from './layout';

/** What the Process view draws for a trace: activations in step columns, topics between them. */

export type ProcNodeType = 'activation' | 'topic' | 'external' | 'ghost' | 'channels';

export interface ProcNodeModel {
  id: string;
  type: ProcNodeType;
  trace: TraceNode;
  step: number;
  partition: number;
  width: number;
  height: number;
  chips: HubChip[];
}

export interface ProcEdgeModel {
  id: string;
  source: string;
  target: string;
  kind: 'REST' | 'KAFKA' | 'CHANNEL' | 'SCHEDULE';
  status: LinkStatus;
  step: number;
  label?: string;
  method?: string;
  links: string[];
  sensitive: boolean;
  possible: boolean;
  inferred: boolean;
  loop: boolean;
  backward: boolean;
  trace: TraceLink;
}

export interface ProcessModel {
  nodes: ProcNodeModel[];
  edges: ProcEdgeModel[];
  maxStep: number;
  /** trace link ids folded into chips, by the node that shows the chip */
  foldedInto: Map<string, string>;
}

export const ACTIVATION_WIDTH = 268;

function partitionOf(node: TraceNode, consumerStep?: number): number {
  if (node.type === 'TOPIC') {
    const step = consumerStep ?? node.step;
    return step <= 0 ? 0 : step * 2 - 1;
  }
  return Math.max(0, node.step * 2);
}

export function buildProcessModel(trace: TraceResponse, index: GraphIndex, fold: boolean): ProcessModel {
  const traceNodes = new Map(trace.nodes.map((n) => [n.id, n]));
  const entryId = trace.from;
  const isFolded = (node: TraceNode | undefined): boolean => {
    if (!fold || !node || node.id === entryId) return false;
    if (node.type === 'ACTIVATION') return node.hub || (!!node.service && index.hubs.has(node.service));
    if (node.type === 'GHOST') {
      const ghost = index.ghosts.get(node.id);
      return node.hub || (!!ghost?.service && index.hubs.has(ghost.service));
    }
    return false;
  };

  const chips = new Map<string, Map<string, HubChip>>();
  const foldedInto = new Map<string, string>();
  const edges: ProcEdgeModel[] = [];

  // consumer step per topic, to place topics right before their consumers
  const consumerStep = new Map<string, number>();
  for (const link of trace.links) {
    const from = traceNodes.get(link.from);
    const to = traceNodes.get(link.to);
    if (from?.type === 'TOPIC' && to) {
      consumerStep.set(from.id, Math.min(consumerStep.get(from.id) ?? Infinity, to.step));
    }
  }

  for (const link of trace.links) {
    const from = traceNodes.get(link.from);
    const to = traceNodes.get(link.to);
    if (!from || !to || isFolded(from)) continue;
    const graphLink = link.graphLink ? index.links.get(link.graphLink) : undefined;
    if (isFolded(to)) {
      const service = to.type === 'GHOST' ? index.ghosts.get(to.id)?.service ?? to.service : to.service;
      if (!service) continue;
      const byHub = chips.get(from.id) ?? new Map<string, HubChip>();
      const chip = byHub.get(service) ?? { hub: service, label: shortServiceName(service), status: 'OK' as LinkStatus, links: [], sensitive: false };
      if (graphLink) {
        if (!chip.links.includes(graphLink.id)) chip.links.push(graphLink.id);
        chip.status = worstStatus([chip.status, graphLink.status]);
        chip.sensitive = chip.sensitive || graphLink.sensitive.length > 0;
      } else if (to.type === 'GHOST') {
        chip.status = worstStatus([chip.status, 'BROKEN']);
      }
      byHub.set(service, chip);
      chips.set(from.id, byHub);
      foldedInto.set(link.id, from.id);
      continue;
    }
    const label = link.type === 'REST' ? graphLink?.label ?? link.label : link.type === 'SCHEDULE' ? link.label : undefined;
    const method = link.type === 'REST' && label ? label.split(' ')[0] : undefined;
    edges.push({
      id: link.id,
      source: link.from,
      target: link.to,
      kind: link.type,
      status: link.type === 'KAFKA' && to.type === 'TOPIC' ? (graphLink?.status === 'UNRESOLVED' ? 'UNRESOLVED' : 'OK') : graphLink?.status ?? (to.type === 'GHOST' ? 'UNRESOLVED' : 'OK'),
      step: link.step,
      label,
      method,
      links: graphLink ? [graphLink.id] : [],
      sensitive: (graphLink?.sensitive.length ?? 0) > 0,
      possible: link.possible,
      inferred: link.inferred,
      loop: link.loop,
      backward: false,
      trace: link,
    });
  }

  const nodes: ProcNodeModel[] = [];
  for (const node of trace.nodes) {
    if (isFolded(node)) continue;
    const nodeChips = [...(chips.get(node.id)?.values() ?? [])].sort((a, b) => a.label.localeCompare(b.label));
    const partition = partitionOf(node, consumerStep.get(node.id));
    switch (node.type) {
      case 'ACTIVATION': {
        const op = node.operation ? index.ops.get(node.operation) : undefined;
        const height = 86 + (op?.description ? 0 : -16) + (nodeChips.length ? 8 + nodeChips.length * 25 : 0);
        nodes.push({ id: node.id, type: 'activation', trace: node, step: node.step, partition, width: ACTIVATION_WIDTH, height, chips: nodeChips });
        break;
      }
      case 'TOPIC': {
        const name = index.topics.get(node.id)?.name ?? node.id.replace(/^topic:/, '');
        nodes.push({ id: node.id, type: 'topic', trace: node, step: node.step, partition, width: Math.min(280, Math.max(160, textWidth(name) + 52)), height: 34, chips: [] });
        break;
      }
      case 'EXTERNAL':
        nodes.push({ id: node.id, type: 'external', trace: node, step: node.step, partition, width: 214, height: 60, chips: [] });
        break;
      case 'GHOST': {
        const label = index.ghosts.get(node.id)?.label ?? 'unresolved';
        nodes.push({ id: node.id, type: 'ghost', trace: node, step: node.step, partition, width: Math.min(300, Math.max(220, textWidth(label, true, 10.5) + 56)), height: 60, chips: [] });
        break;
      }
      case 'CHANNELS':
        nodes.push({ id: node.id, type: 'channels', trace: node, step: node.step, partition, width: 196, height: 64, chips: [] });
        break;
    }
  }
  const partitionById = new Map(nodes.map((n) => [n.id, n.partition]));
  for (const edge of edges) {
    const ps = partitionById.get(edge.source) ?? 0;
    const pt = partitionById.get(edge.target) ?? 0;
    edge.backward = pt <= ps;
  }
  const maxStep = Math.max(0, ...trace.steps.map((s) => s.step));
  return { nodes, edges, maxStep, foldedInto };
}
