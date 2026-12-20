import type { Link, LinkStatus } from '../api/types';
import type { Filters } from '../state/url';
import { lastSegment, shortServiceName, worstStatus, type GraphIndex } from './graphIndex';
import { textWidth } from './layout';

/** What the Map view draws, derived from the graph and the filters. */

export type MapNodeKind = 'service' | 'topic' | 'external' | 'ghost' | 'channels';

export interface HubChip {
  hub: string; // service name
  label: string; // "product-catalog"
  status: LinkStatus;
  links: string[];
  sensitive: boolean;
}

export interface MapNodeModel {
  id: string;
  kind: MapNodeKind;
  width: number;
  height: number;
  chips: HubChip[];
}

export interface MapEdgeModel {
  id: string;
  source: string;
  target: string;
  kind: 'REST' | 'KAFKA' | 'CHANNEL';
  status: LinkStatus;
  links: string[];
  label?: string;
  method?: string;
  sensitive: boolean;
}

export interface MapModel {
  nodes: MapNodeModel[];
  edges: MapEdgeModel[];
  /** Hub services folded into chips. */
  folded: Set<string>;
  /** Links not drawn because of filters. */
  hiddenLinks: number;
}

export const SERVICE_WIDTH = 236;

/** "/reference/api/v1/branches/{branchCode}" -> "/branches/{branchCode}" (drops context path and /api/vN). */
export function shortPath(path: string): string {
  const match = /^(?:\/[^/]+)*?\/api\/v\d+(\/.*)?$/.exec(path);
  if (match) return match[1] ?? '/';
  return path;
}

export function linkHasIssues(link: Link): boolean {
  return link.issues.length > 0 || (link.status !== 'OK' && link.status !== 'EXTERNAL');
}

function serviceHeight(chipCount: number, degraded: boolean): number {
  return 94 + (chipCount ? 8 + chipCount * 25 : 0) + (degraded ? 22 : 0);
}

export function buildMapModel(index: GraphIndex, filters: Filters): MapModel {
  const { graph } = index;
  const folded = new Set<string>(filters.fold ? [...index.hubs] : []);
  const visibleServices = new Set(
    graph.services.filter((s) => !(s.team && filters.hiddenTeams.has(s.team)) && !folded.has(s.name)).map((s) => s.name),
  );

  const edges = new Map<string, MapEdgeModel>();
  const chips = new Map<string, Map<string, HubChip>>();
  let hiddenLinks = 0;

  const addEdge = (key: string, edge: Omit<MapEdgeModel, 'links' | 'id'>, link?: Link) => {
    const existing = edges.get(key);
    if (existing) {
      if (link && !existing.links.includes(link.id)) existing.links.push(link.id);
      existing.status = worstStatus([existing.status, edge.status]);
      existing.sensitive = existing.sensitive || edge.sensitive;
      return;
    }
    edges.set(key, { ...edge, id: key, links: link ? [link.id] : [] });
  };

  const addChip = (service: string, hub: string, link: Link) => {
    const byHub = chips.get(service) ?? new Map<string, HubChip>();
    const chip = byHub.get(hub) ?? { hub, label: shortServiceName(hub), status: 'OK' as LinkStatus, links: [], sensitive: false };
    chip.links.push(link.id);
    chip.status = worstStatus([chip.status, link.status]);
    chip.sensitive = chip.sensitive || link.sensitive.length > 0;
    byHub.set(hub, chip);
    chips.set(service, byHub);
  };

  for (const link of graph.links) {
    if ((link.type === 'REST' && !filters.rest) || (link.type === 'KAFKA' && !filters.kafka) || (link.technical && !filters.technical)) {
      hiddenLinks++;
      continue;
    }
    if (link.audience === 'EXTERNAL' ? !filters.external : !filters.internal) {
      hiddenLinks++;
      continue;
    }
    if (filters.issuesOnly && !linkHasIssues(link)) {
      hiddenLinks++;
      continue;
    }
    const sensitive = link.sensitive.length > 0;
    if (link.type === 'REST') {
      const from = link.fromService;
      if (!from || !visibleServices.has(from)) {
        hiddenLinks++;
        continue;
      }
      const source = `svc:${from}`;
      const label = link.label.trim();
      const method = label.split(' ')[0];
      if (link.external) {
        addEdge(`rest:${source}->${link.external}`, { source, target: link.external, kind: 'REST', status: link.status, label, method, sensitive }, link);
        continue;
      }
      const ghost = link.ghost ? index.ghosts.get(link.ghost) : undefined;
      const targetService = ghost?.service ?? link.toService;
      if (targetService && folded.has(targetService)) {
        addChip(from, targetService, link);
        continue;
      }
      if (link.ghost) {
        addEdge(`rest:${source}->${link.ghost}`, { source, target: link.ghost, kind: 'REST', status: link.status, label, method, sensitive }, link);
        continue;
      }
      if (!targetService || !visibleServices.has(targetService)) {
        hiddenLinks++;
        continue;
      }
      addEdge(`rest:${source}->svc:${targetService}`, { source, target: `svc:${targetService}`, kind: 'REST', status: link.status, label, method, sensitive }, link);
      continue;
    }
    // Kafka
    const writerService = link.fromService;
    const readerService = link.toService;
    if (link.ghost) {
      if (writerService && visibleServices.has(writerService)) {
        addEdge(`kafka:svc:${writerService}->${link.ghost}`, { source: `svc:${writerService}`, target: link.ghost, kind: 'KAFKA', status: link.status, sensitive }, link);
      } else hiddenLinks++;
      continue;
    }
    const topicId = link.topic ? `topic:${link.topic}` : undefined;
    if (!topicId) continue;
    const writerVisible = !!writerService && visibleServices.has(writerService);
    const readerVisible = !!readerService && visibleServices.has(readerService);
    if (!writerVisible && !readerVisible) {
      hiddenLinks++;
      continue;
    }
    if (link.writer && writerVisible) {
      addEdge(`kafka:svc:${writerService}->${topicId}`, { source: `svc:${writerService}`, target: topicId, kind: 'KAFKA', status: 'OK', sensitive }, link);
    }
    if (link.reader && readerVisible) {
      addEdge(`kafka:${topicId}->svc:${readerService}`, { source: topicId, target: `svc:${readerService}`, kind: 'KAFKA', status: link.status, sensitive }, link);
    }
  }

  // Channels
  let channelsVisible = false;
  if (filters.ui && !filters.issuesOnly) {
    for (const opId of graph.channels.endpoints) {
      const op = index.ops.get(opId);
      if (!op || (op.technical && !filters.technical) || !visibleServices.has(op.service)) continue;
      channelsVisible = true;
      const key = `channel:svc:${op.service}`;
      const existing = edges.get(key);
      if (existing) existing.label = undefined;
      else edges.set(key, { id: key, source: 'channels', target: `svc:${op.service}`, kind: 'CHANNEL', status: 'OK', links: [], sensitive: false });
    }
  }

  // Labels for aggregated REST edges
  for (const edge of edges.values()) {
    if (edge.kind === 'REST' && edge.links.length > 1) {
      edge.label = `${edge.links.length} calls`;
      edge.method = undefined;
    }
  }

  // Nodes
  const nodes: MapNodeModel[] = [];
  const used = new Set<string>();
  for (const edge of edges.values()) {
    used.add(edge.source);
    used.add(edge.target);
  }
  if (channelsVisible) nodes.push({ id: 'channels', kind: 'channels', width: 236, height: 64, chips: [] });
  for (const service of graph.services) {
    if (!visibleServices.has(service.name)) continue;
    const serviceChips = [...(chips.get(service.name)?.values() ?? [])].sort((a, b) => a.label.localeCompare(b.label));
    if (filters.issuesOnly) {
      const issues = service.issueCounts.ERROR + service.issueCounts.WARN + service.issueCounts.INFO;
      if (!used.has(service.id) && issues === 0 && serviceChips.length === 0) continue;
    }
    nodes.push({
      id: service.id,
      kind: 'service',
      width: SERVICE_WIDTH,
      height: serviceHeight(serviceChips.length, service.status !== 'UP'),
      chips: serviceChips,
    });
  }
  for (const topic of graph.topics) {
    if (!used.has(topic.id)) {
      if (!(filters.issuesOnly && topic.issues.length > 0 && filters.kafka)) continue;
    }
    nodes.push({ id: topic.id, kind: 'topic', width: Math.min(300, Math.max(170, textWidth(topic.name) + 52)), height: 34, chips: [] });
  }
  for (const external of graph.externals) {
    if (!used.has(external.id)) continue;
    nodes.push({ id: external.id, kind: 'external', width: 214, height: 60, chips: [] });
  }
  for (const ghost of graph.ghosts) {
    if (!used.has(ghost.id)) continue;
    nodes.push({ id: ghost.id, kind: 'ghost', width: Math.min(300, Math.max(220, textWidth(ghost.label, true, 10.5) + 56)), height: 60, chips: [] });
  }
  return { nodes, edges: [...edges.values()], folded, hiddenLinks };
}

/**
 * A left-to-right reading order for the layout: a depth-first topological order starting at the
 * channels and at nodes nobody points to. Edges that point back against this order are the ones
 * ELK draws as feedback (e.g. a status topic flowing back to the service that started the process).
 */
export function readingOrder(model: MapModel): string[] {
  const successors = new Map<string, string[]>();
  const incoming = new Map<string, number>();
  for (const node of model.nodes) {
    successors.set(node.id, []);
    incoming.set(node.id, 0);
  }
  for (const edge of model.edges) {
    successors.get(edge.source)?.push(edge.target);
    incoming.set(edge.target, (incoming.get(edge.target) ?? 0) + 1);
  }
  const visited = new Set<string>();
  const postorder: string[] = [];
  const visit = (start: string) => {
    // iterative DFS (postorder) to avoid deep recursion
    const stack: { id: string; i: number }[] = [{ id: start, i: 0 }];
    visited.add(start);
    while (stack.length) {
      const top = stack[stack.length - 1];
      const next = successors.get(top.id) ?? [];
      if (top.i < next.length) {
        const child = next[top.i++];
        if (!visited.has(child)) {
          visited.add(child);
          stack.push({ id: child, i: 0 });
        }
      } else {
        postorder.push(top.id);
        stack.pop();
      }
    }
  };
  const roots = [
    ...model.nodes.filter((n) => n.kind === 'channels'),
    ...model.nodes.filter((n) => n.kind !== 'channels' && (incoming.get(n.id) ?? 0) === 0),
  ];
  for (const root of roots) if (!visited.has(root.id)) visit(root.id);
  for (const node of model.nodes) if (!visited.has(node.id)) visit(node.id);
  return postorder.reverse();
}

/**
 * Nodes within `hops` of `start`. Topics are connectors: passing through a topic doesn't cost a hop,
 * so a producer's consumers are one hop away.
 */
export function neighbourhood(model: MapModel, start: string, hops: number): Set<string> {
  const out = new Map<string, string[]>();
  const inc = new Map<string, string[]>();
  for (const edge of model.edges) {
    (out.get(edge.source) ?? out.set(edge.source, []).get(edge.source)!).push(edge.target);
    (inc.get(edge.target) ?? inc.set(edge.target, []).get(edge.target)!).push(edge.source);
  }
  // A topic passes data along, it doesn't count as a hop: from a producer go on to its consumers,
  // from a consumer go back to its producers (other consumers of the same topic are not neighbours).
  type State = { id: string; cost: number; dir: 'any' | 'forward' | 'backward' };
  const reached = new Map<string, number>([[start, 0]]);
  const queue: State[] = [{ id: start, cost: 0, dir: 'any' }];
  while (queue.length) {
    const { id, cost, dir } = queue.shift()!;
    const isTopic = id.startsWith('topic:');
    const steps: { next: string; dir: 'forward' | 'backward' }[] = [];
    if (dir !== 'backward' || !isTopic) for (const n of out.get(id) ?? []) steps.push({ next: n, dir: 'forward' });
    if (dir !== 'forward' || !isTopic) for (const n of inc.get(id) ?? []) steps.push({ next: n, dir: 'backward' });
    for (const step of steps) {
      const intoTopic = step.next.startsWith('topic:');
      const nextCost = cost + (intoTopic ? 0 : 1);
      if (nextCost > hops) continue;
      const seen = reached.get(step.next);
      if (seen !== undefined && seen <= nextCost && !intoTopic) continue;
      if (seen === undefined || nextCost < seen) reached.set(step.next, nextCost);
      if (intoTopic && seen !== undefined && seen <= nextCost) continue;
      queue.push({ id: step.next, cost: nextCost, dir: intoTopic ? step.dir : 'any' });
    }
  }
  // drop topics hanging off the edge of the radius: keep those next to the start or between members
  const result = new Set(reached.keys());
  for (const id of [...result]) {
    if (!id.startsWith('topic:') || id === start) continue;
    const producers = (inc.get(id) ?? []).filter((n) => result.has(n));
    const consumers = (out.get(id) ?? []).filter((n) => result.has(n));
    const nextToStart = producers.includes(start) || consumers.includes(start);
    if (!nextToStart && (producers.length === 0 || consumers.length === 0)) result.delete(id);
  }
  return result;
}

/** Edges whose links carry a field with this name. */
export function lineageEdges(model: MapModel, index: GraphIndex, field: string): Set<string> {
  const linkIds = new Set(index.fieldLinks.get(field) ?? []);
  const result = new Set<string>();
  for (const edge of model.edges) if (edge.links.some((l) => linkIds.has(l))) result.add(edge.id);
  return result;
}

export function chipCarriesField(chip: HubChip, index: GraphIndex, field: string): boolean {
  return chip.links.some((id) => index.links.get(id)?.fields.some((f) => lastSegment(f.path) === field));
}
