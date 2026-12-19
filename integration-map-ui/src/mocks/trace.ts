import type { GraphResponse, Link, OperationNode, TraceLink, TraceNode, TraceResponse } from '../api/types';
import { scheduleLabel } from '../lib/format';

/**
 * Dev-only trace engine that follows spec 5.4 over any GraphResponse: BFS over activations, triggers
 * (or every outgoing operation, marked possible), Kafka fan-out through topics, scheduled continuation,
 * reuse of activations and loop marking, limits.
 */
export function buildTrace(graph: GraphResponse, from: string): TraceResponse {
  const ops = new Map(graph.operations.map((o) => [o.id, o]));
  const services = new Map(graph.services.map((s) => [s.name, s]));
  const hubs = new Set(graph.services.filter((s) => s.hub).map((s) => s.name));
  const linksByWriter = new Map<string, Link[]>();
  for (const link of graph.links) {
    if (!link.writer) continue;
    const list = linksByWriter.get(link.writer) ?? [];
    list.push(link);
    linksByWriter.set(link.writer, list);
  }
  const topicByName = new Map(graph.topics.map((t) => [t.name, t]));
  const ghostsById = new Map(graph.ghosts.map((g) => [g.id, g]));

  const nodes = new Map<string, TraceNode>();
  const links: TraceLink[] = [];
  const parent = new Map<string, string>();
  const entered = new Set<string>();
  const queue: string[] = [];
  let truncated = false;
  let truncatedReason: string | undefined;
  const MAX_STEPS = 15;
  const MAX_NODES = 300;

  const isAncestor = (candidate: string, of: string) => {
    let current: string | undefined = of;
    for (let i = 0; i < 400 && current; i++) {
      if (current === candidate) return true;
      current = parent.get(current);
    }
    return false;
  };

  const addNode = (node: TraceNode, via?: string): boolean => {
    if (nodes.has(node.id)) return false;
    if (nodes.size >= MAX_NODES) {
      truncated = true;
      truncatedReason = `The trace has more than ${MAX_NODES} nodes.`;
      return false;
    }
    nodes.set(node.id, node);
    if (via) parent.set(node.id, via);
    return true;
  };

  const addLink = (link: Omit<TraceLink, 'id' | 'loop'>) => {
    const existing = nodes.get(link.to);
    const loop = !!existing && existing.type === 'ACTIVATION' && isAncestor(link.to, link.from);
    const id = `${link.type}:${link.from}->${link.to}${link.via ? `#${link.via}` : ''}`;
    if (links.some((l) => l.id === id)) return;
    links.push({ ...link, id, loop });
  };

  const activation = (op: OperationNode, step: number): TraceNode => ({
    id: op.id,
    type: 'ACTIVATION',
    step,
    service: op.service,
    operation: op.id,
    hub: hubs.has(op.service),
  });

  let title = from;
  let entryService: string | undefined;
  if (from.startsWith('topic:')) {
    const topic = topicByName.get(from.slice(6));
    if (!topic) throw new Error(`No topic ${from.slice(6)}`);
    title = topic.name;
    addNode({ id: topic.id, type: 'TOPIC', step: 0, hub: false });
    for (const consumerId of topic.consumers) {
      const consumer = ops.get(consumerId);
      if (!consumer) continue;
      if (addNode(activation(consumer, 1), topic.id)) queue.push(consumer.id);
      addLink({ type: 'KAFKA', from: topic.id, to: consumer.id, step: 1, label: topic.name, possible: false, inferred: false });
    }
  } else {
    const entry = ops.get(from);
    if (!entry) throw new Error(`No operation ${from}`);
    title = entry.label;
    entryService = entry.service;
    if (entry.kind === 'REST_IN' && entry.audience === 'UI') {
      addNode({ id: 'channels', type: 'CHANNELS', step: 0, hub: false });
      addNode(activation(entry, 1), 'channels');
      addLink({ type: 'CHANNEL', from: 'channels', to: entry.id, step: 1, label: 'web & mobile', possible: false, inferred: false });
    } else {
      addNode(activation(entry, 1));
    }
    queue.push(entry.id);
  }

  while (queue.length) {
    const currentId = queue.shift()!;
    const current = nodes.get(currentId)!;
    const op = ops.get(currentId)!;
    const step = current.step;
    if (step >= MAX_STEPS) {
      truncated = true;
      truncatedReason = `The process is longer than ${MAX_STEPS} steps.`;
      current.truncated = true;
      continue;
    }
    // scheduled continuation
    if (!entered.has(op.service)) {
      entered.add(op.service);
      const jobs = graph.operations.filter((o) => o.service === op.service && o.kind === 'SCHEDULED' && (o.triggers?.length ?? 0) > 0 && o.id !== op.id);
      for (const job of jobs) {
        if (addNode(activation(job, step + 1), currentId)) queue.push(job.id);
        addLink({
          type: 'SCHEDULE',
          from: currentId,
          to: job.id,
          step: step + 1,
          via: job.id,
          label: scheduleLabel(job.schedule),
          possible: false,
          inferred: true,
        });
      }
    }
    const known = op.triggers !== undefined && op.triggersComplete !== false;
    const outgoing = known
      ? (op.triggers ?? []).map((t) => ops.get(t)).filter((o): o is OperationNode => !!o)
      : graph.operations.filter((o) => o.service === op.service && (o.kind === 'REST_OUT' || o.kind === 'KAFKA_OUT'));
    const possible = !known;
    for (const out of outgoing) {
      const outLinks = linksByWriter.get(out.id) ?? [];
      if (out.kind === 'REST_OUT') {
        for (const link of outLinks) {
          let targetId: string;
          if (link.reader) {
            const target = ops.get(link.reader)!;
            if (addNode(activation(target, step + 1), currentId)) queue.push(target.id);
            targetId = target.id;
          } else if (link.external) {
            addNode({ id: link.external, type: 'EXTERNAL', step: step + 1, hub: false }, currentId);
            targetId = link.external;
          } else if (link.ghost) {
            const ghost = ghostsById.get(link.ghost);
            addNode({ id: link.ghost, type: 'GHOST', step: step + 1, service: ghost?.service, hub: !!ghost?.service && hubs.has(ghost.service) }, currentId);
            targetId = link.ghost;
          } else continue;
          addLink({ type: 'REST', from: currentId, to: targetId, step: step + 1, via: out.id, graphLink: link.id, label: link.label, possible, inferred: false });
        }
      } else if (out.kind === 'KAFKA_OUT') {
        const ghostLink = outLinks.find((l) => l.ghost);
        if (ghostLink) {
          const ghost = ghostsById.get(ghostLink.ghost!);
          addNode({ id: ghostLink.ghost!, type: 'GHOST', step: step + 1, service: ghost?.service, hub: false }, currentId);
          addLink({ type: 'KAFKA', from: currentId, to: ghostLink.ghost!, step: step + 1, via: out.id, graphLink: ghostLink.id, label: 'unresolved topic', possible, inferred: false });
          continue;
        }
        const topic = out.kafka?.topic ? topicByName.get(out.kafka.topic) : undefined;
        if (!topic) continue;
        addNode({ id: topic.id, type: 'TOPIC', step: step + 1, hub: false }, currentId);
        addLink({
          type: 'KAFKA',
          from: currentId,
          to: topic.id,
          step: step + 1,
          via: out.id,
          graphLink: outLinks.find((l) => l.to === topic.id)?.id,
          label: topic.name,
          possible,
          inferred: false,
        });
        for (const consumerId of topic.consumers) {
          const consumer = ops.get(consumerId);
          if (!consumer) continue;
          if (addNode(activation(consumer, step + 1), topic.id)) queue.push(consumer.id);
          addLink({
            type: 'KAFKA',
            from: topic.id,
            to: consumer.id,
            step: step + 1,
            via: out.id,
            graphLink: outLinks.find((l) => l.reader === consumer.id)?.id,
            label: topic.name,
            possible,
            inferred: false,
          });
        }
      }
    }
  }
  void services;

  const all = [...nodes.values()];
  const maxStep = Math.max(0, ...all.map((n) => n.step));
  const steps = Array.from({ length: maxStep + 1 }, (_, step) => ({
    step,
    nodes: all.filter((n) => n.step === step).map((n) => n.id),
    links: links.filter((l) => l.step === step).map((l) => l.id),
  }));
  return { from, title, entryService, nodes: all, links, steps, truncated, truncatedReason };
}
