import type {
  ContractFinding,
  ExternalNode,
  FieldRef,
  GhostNode,
  GraphResponse,
  Issue,
  JsonSchema,
  Link,
  LinkStatus,
  OperationNode,
  Preset,
  ServiceNode,
  Severity,
  TopicNode,
  TypeRef,
} from '../api/types';
import { flattenPaths, resolve, rootSchema, type SchemaMap } from '../lib/schema';
import { PRESETS, SENSITIVE_PATTERNS, SERVICES, type MockService } from './demo';

/**
 * Derives a full GraphResponse from the compact demo declarations, with the same rules the server
 * applies (matching, hubs, contract check, sensitive fields, issues). Dev-only.
 */

type ServiceState = { status: 'UP' | 'STALE' | 'NO_DATA'; lastSeenAgoMs?: number; error?: string };

function normalize(path: string): string {
  const p = ('/' + path).replace(/\/{2,}/g, '/').replace(/\/$/, '');
  return (p || '/').replace(/\{[^}]+\}/g, '{}');
}

function host(url?: string): string | undefined {
  if (!url) return undefined;
  try {
    return new URL(url).hostname;
  } catch {
    return undefined;
  }
}

function urlPath(url?: string): string {
  if (!url) return '';
  try {
    const p = new URL(url).pathname;
    return p === '/' ? '' : p;
  } catch {
    return '';
  }
}

function segmentsMatch(caller: string, callee: string): number {
  const a = normalize(caller).split('/');
  const b = normalize(callee).split('/');
  if (a.length !== b.length) return -1;
  let score = 0;
  for (let i = 0; i < a.length; i++) {
    if (a[i] === b[i]) score += a[i] === '{}' ? 1 : 2;
    else if (a[i] === '{}' || b[i] === '{}') score += 0;
    else return -1;
  }
  return score;
}

function opId(service: string, operationId: string) {
  return `${service}|${operationId}`;
}

function labelOf(svc: MockService, op: MockService['ops'][number]): string {
  switch (op.kind) {
    case 'REST_IN':
      return `${op.http!.method} ${op.http!.path}`;
    case 'REST_OUT':
      return `${op.http!.method} ${callPath(op)}`;
    case 'KAFKA_IN':
      return op.kafka?.topicPattern ? `on pattern ${op.kafka.topicPattern}` : `on ${(op.kafka?.topics ?? []).join(', ')}`;
    case 'KAFKA_OUT':
      return op.kafka?.topic ? `publish ${op.kafka.topic}` : 'publish (unresolved topic)';
    case 'SCHEDULED':
      return op.schedule?.cron ? `cron ${op.schedule.cron}` : `every ${op.schedule?.fixedDelay}`;
  }
  void svc;
  return op.operationId;
}

function callPath(op: MockService['ops'][number]): string {
  return normalizeRaw(`${urlPath(op.client?.url)}/${op.client?.path ?? ''}/${op.http?.path ?? ''}`);
}

function normalizeRaw(path: string): string {
  const p = ('/' + path).replace(/\/{2,}/g, '/').replace(/\/$/, '');
  return p || '/';
}

function sensitive(name: string): boolean {
  return SENSITIVE_PATTERNS.some((p) => p.test(name));
}

function fieldRefs(schemas: SchemaMap, ref: TypeRef | undefined, part: FieldRef['part']): FieldRef[] {
  if (!ref || ref.unknown) return [];
  return flattenPaths(schemas, rootSchema(schemas, ref)).map((path) => ({ part, path }));
}

function lastSegment(path: string): string {
  const parts = path.replace(/\[\]/g, '').split('.');
  return parts[parts.length - 1];
}

// ------------------------------------------------------------------ contract check

function typeOf(schema: JsonSchema | undefined): string | undefined {
  if (!schema) return undefined;
  if (typeof schema['type'] === 'string') return schema['type'] as string;
  if (schema['properties']) return 'object';
  if (schema['enum']) return 'string';
  return undefined;
}

function isUnknownSchema(schema: JsonSchema | undefined): boolean {
  if (!schema) return true;
  const type = typeOf(schema);
  if (!type) return true;
  return type === 'object' && !schema['properties'];
}

function compare(
  part: ContractFinding['part'],
  writer: { service: string; schemas: SchemaMap; root: JsonSchema | undefined },
  reader: { service: string; schemas: SchemaMap; root: JsonSchema | undefined },
): { unknown: boolean; findings: ContractFinding[] } {
  const findings: ContractFinding[] = [];
  const top = { w: resolve(writer.schemas, writer.root), r: resolve(reader.schemas, reader.root) };
  if (isUnknownSchema(top.w.schema) || isUnknownSchema(top.r.schema)) return { unknown: true, findings };
  const seen = new Set<string>();
  const walk = (
    w: { schema: JsonSchema | undefined; refName?: string },
    r: { schema: JsonSchema | undefined; refName?: string },
    path: string,
    depth: number,
  ) => {
    if (depth > 6 || !w.schema || !r.schema) return;
    const key = `${w.refName ?? path}|${r.refName ?? path}`;
    if (w.refName && r.refName) {
      if (seen.has(key)) return;
      seen.add(key);
    }
    if (isUnknownSchema(w.schema) || isUnknownSchema(r.schema)) return;
    const wt = typeOf(w.schema)!;
    const rt = typeOf(r.schema)!;
    if (wt !== rt && !(wt === 'integer' && rt === 'number')) {
      findings.push({
        part,
        path: path || '(root)',
        problem: 'TYPE_MISMATCH',
        severity: 'ERROR',
        message: `${writer.service} sends ${wt}, ${reader.service} expects ${rt}.`,
        writer: { service: writer.service, schema: w.refName, type: wt },
        reader: { service: reader.service, schema: r.refName, type: rt },
      });
      return;
    }
    const we = w.schema['enum'] as string[] | undefined;
    const re = r.schema['enum'] as string[] | undefined;
    if (we && re) {
      const extra = we.filter((v) => !re.includes(v));
      if (extra.length) {
        findings.push({
          part,
          path: path || '(root)',
          problem: 'UNKNOWN_ENUM_VALUES',
          severity: 'WARN',
          message: `${reader.service} doesn't know ${extra.join(', ')}.`,
          writer: { service: writer.service, schema: w.refName, type: wt, values: we },
          reader: { service: reader.service, schema: r.refName, type: rt, values: re },
        });
      }
    }
    if (wt === 'array') {
      walk(
        resolve(writer.schemas, w.schema['items'] as JsonSchema),
        resolve(reader.schemas, r.schema['items'] as JsonSchema),
        `${path}[]`,
        depth + 1,
      );
      return;
    }
    if (wt === 'object') {
      const wp = (w.schema['properties'] ?? {}) as Record<string, JsonSchema>;
      const rp = (r.schema['properties'] ?? {}) as Record<string, JsonSchema>;
      const required = new Set((r.schema['required'] as string[] | undefined) ?? []);
      for (const [name, prop] of Object.entries(rp)) {
        const childPath = path ? `${path}.${name}` : name;
        if (!(name in wp)) {
          const isRequired = required.has(name);
          if (part === 'REQUEST' && !isRequired) continue;
          findings.push({
            part,
            path: childPath,
            problem: 'MISSING_FIELD',
            severity: isRequired ? 'ERROR' : 'WARN',
            message: isRequired
              ? `${reader.service} requires ${childPath}, but ${writer.service} never sends it.`
              : `${reader.service} reads ${childPath}, but ${writer.service} never sends it; it is always empty.`,
            writer: { service: writer.service, schema: w.refName },
            reader: { service: reader.service, schema: r.refName, type: typeOf(resolve(reader.schemas, prop).schema), required: isRequired },
          });
          continue;
        }
        walk(resolve(writer.schemas, wp[name]), resolve(reader.schemas, prop), childPath, depth + 1);
      }
    }
  };
  walk(top.w, top.r, '', 0);
  return { unknown: false, findings };
}

// ------------------------------------------------------------------ build

export function buildMockGraph(states: Record<string, ServiceState> = {}): GraphResponse {
  const now = Date.now();
  const schemas: Record<string, SchemaMap> = {};
  const operations: OperationNode[] = [];
  const opMeta = new Map<string, { svc: MockService; op: MockService['ops'][number] }>();

  for (const svc of SERVICES) {
    schemas[svc.name] = svc.schemas;
    for (const op of svc.ops) {
      const id = opId(svc.name, op.operationId);
      opMeta.set(id, { svc, op });
      const technical = !!op.technical || (op.kind === 'REST_IN' && op.http!.path.includes('/internal/admin/'));
      operations.push({
        id,
        service: svc.name,
        operationId: op.operationId,
        kind: op.kind,
        label: labelOf(svc, op),
        description: op.description,
        technical,
        audience: op.kind === 'REST_IN' ? (op.http!.path.includes('/ui/') ? 'UI' : 'INTERNAL') : undefined,
        entry: op.kind === 'REST_IN' || op.kind === 'KAFKA_IN' || op.kind === 'SCHEDULED',
        http: op.http,
        callPath: op.kind === 'REST_OUT' ? callPath(op) : undefined,
        callUrl: op.kind === 'REST_OUT' && op.client?.url ? `${op.client.url}${normalizeRaw(`/${op.client.path ?? ''}/${op.http!.path}`)}` : undefined,
        client: op.client ? { name: op.client.name, url: op.client.url, urlSource: op.client.urlSource, path: op.client.path } : undefined,
        kafka: op.kafka,
        schedule: op.schedule,
        handler: op.handler,
        location: op.line ? `${op.handler}:${op.line}` : op.kind === 'KAFKA_OUT' ? `${op.handler}:20` : undefined,
        params: op.params,
        request: op.request,
        response: op.response,
        payload: op.payload,
        triggers: op.triggers?.map((t) => opId(svc.name, t)),
        triggersComplete: op.triggers ? true : undefined,
        links: [],
        issues: [],
      });
    }
  }
  const ops = new Map(operations.map((o) => [o.id, o]));
  const links: Link[] = [];
  const externals = new Map<string, ExternalNode>();
  const ghosts = new Map<string, GhostNode>();
  const topics = new Map<string, TopicNode>();
  const issues: Issue[] = [];
  let issueSeq = 0;
  const addIssue = (issue: Omit<Issue, 'id'>) => {
    const full = { id: `i${++issueSeq}`, ...issue };
    issues.push(full);
    return full;
  };

  const serviceByHost = (h?: string, name?: string) =>
    SERVICES.find((s) => h && (s.name === h || h.split('.')[0] === s.name)) ??
    SERVICES.find((s) => name && s.name === name);

  // ---- REST
  for (const op of operations.filter((o) => o.kind === 'REST_OUT')) {
    const { svc, op: raw } = opMeta.get(op.id)!;
    const target = serviceByHost(host(raw.client?.url), raw.client?.name);
    const caller = { service: svc.name, schemas: svc.schemas };
    let link: Link;
    const base = {
      type: 'REST' as const,
      from: op.id,
      fromService: svc.name,
      writer: op.id,
      technical: false,
      description: op.description,
      issues: [] as string[],
    };
    if (!target) {
      const h = host(raw.client?.url);
      const extId = h ? `ext:${h}` : `ext:name:${raw.client?.name}`;
      const ext = externals.get(extId) ?? {
        id: extId,
        name: raw.client?.name ?? h ?? 'external',
        host: h,
        url: raw.client?.url,
        callers: [],
        services: [],
        links: [],
        issues: [],
      };
      ext.callers.push(op.id);
      if (!ext.services.includes(svc.name)) ext.services.push(svc.name);
      externals.set(extId, ext);
      const fields = [...fieldRefs(caller.schemas, op.request, 'REQUEST'), ...(op.params ?? []).map((p) => ({ part: 'PARAM' as const, path: p.name }))];
      link = {
        ...base,
        id: `rest:${op.id}->${extId}`,
        to: extId,
        external: extId,
        label: `${op.http!.method} ${op.callPath}`,
        status: 'EXTERNAL',
        audience: 'EXTERNAL',
        contract: { status: 'NOT_CHECKED', findings: [] },
        fields: [...fields, ...fieldRefs(caller.schemas, op.response, 'RESPONSE')],
        sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
      };
      ext.links.push(link.id);
    } else {
      const candidates = target.ops
        .filter((o) => o.kind === 'REST_IN' && (o.http!.method === op.http!.method || o.http!.method === 'ANY'))
        .map((o) => ({ o, score: segmentsMatch(op.callPath!, o.http!.path) }))
        .filter((c) => c.score >= 0)
        .sort((a, b) => b.score - a.score);
      const match = candidates[0]?.o;
      if (!match) {
        const ghostId = `ghost:endpoint:${target.name}|${op.http!.method} ${op.callPath}`;
        ghosts.set(ghostId, {
          id: ghostId,
          type: 'MISSING_ENDPOINT',
          label: `${op.http!.method} ${op.callPath}`,
          service: target.name,
          detail: `${target.name} has no ${op.http!.method} endpoint matching ${op.callPath}.`,
          callers: [op.id],
          links: [],
          issues: [],
        });
        const fields = [...fieldRefs(caller.schemas, op.request, 'REQUEST'), ...(op.params ?? []).map((p) => ({ part: 'PARAM' as const, path: p.name }))];
        link = {
          ...base,
          id: `rest:${op.id}->${ghostId}`,
          to: ghostId,
          toService: target.name,
          ghost: ghostId,
          label: `${op.http!.method} ${op.callPath}`,
          status: 'BROKEN',
          audience: 'INTERNAL',
          contract: { status: 'NOT_CHECKED', findings: [] },
          fields,
          sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        };
        ghosts.get(ghostId)!.links.push(link.id);
        const issue = addIssue({
          code: 'ENDPOINT_NOT_FOUND',
          severity: 'ERROR',
          source: 'SERVER',
          service: svc.name,
          message: `${svc.name} calls ${op.http!.method} ${op.callPath} on ${target.name}, which has no such endpoint.`,
          subjects: [link.id, op.id, ghostId, `svc:${target.name}`],
          hint: `Check the path in ${raw.handler.split('.').pop()} or add the endpoint to ${target.name}.`,
        });
        link.issues.push(issue.id);
      } else {
        const calleeId = opId(target.name, match.operationId);
        const callee = ops.get(calleeId)!;
        const request = compare(
          'REQUEST',
          { service: svc.name, schemas: svc.schemas, root: rootSchema(svc.schemas, op.request) },
          { service: target.name, schemas: target.schemas, root: rootSchema(target.schemas, callee.request) },
        );
        const response = compare(
          'RESPONSE',
          { service: target.name, schemas: target.schemas, root: rootSchema(target.schemas, callee.response) },
          { service: svc.name, schemas: svc.schemas, root: rootSchema(svc.schemas, op.response) },
        );
        const findings = [...request.findings, ...response.findings];
        const worst: Severity | undefined = findings.some((f) => f.severity === 'ERROR') ? 'ERROR' : findings.length ? 'WARN' : undefined;
        const fields = [
          ...fieldRefs(svc.schemas, op.request, 'REQUEST'),
          ...(op.params ?? []).map((p) => ({ part: 'PARAM' as const, path: p.name })),
          ...fieldRefs(target.schemas, callee.response, 'RESPONSE'),
        ];
        link = {
          ...base,
          id: `rest:${op.id}->${calleeId}`,
          to: calleeId,
          toService: target.name,
          reader: calleeId,
          label: `${callee.http!.method} ${callee.http!.path}`,
          status: findings.length ? 'MISMATCH' : 'OK',
          audience: 'INTERNAL',
          technical: callee.technical,
          description: op.description ?? callee.description,
          contract: {
            status: findings.length ? 'MISMATCH' : request.unknown && response.unknown ? 'UNKNOWN' : 'OK',
            severity: worst,
            findings,
          },
          fields,
          sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        };
        callee.links.push(link.id);
        if (findings.length) {
          const first = findings[0];
          const issue = addIssue({
            code: 'CONTRACT_MISMATCH',
            severity: worst!,
            source: 'SERVER',
            service: svc.name,
            message: `${svc.name} → ${target.name} ${callee.label}: ${first.message}`,
            subjects: [link.id, op.id, calleeId],
            hint: 'Align the DTOs on both sides of the link.',
          });
          link.issues.push(issue.id);
        }
      }
    }
    op.links.push(link.id);
    links.push(link);
  }

  // ---- Kafka
  const topicOf = (name: string) => {
    const id = `topic:${name}`;
    let topic = topics.get(id);
    if (!topic) {
      topic = { id, name, producers: [], consumers: [], links: [], issues: [] };
      topics.set(id, topic);
    }
    return topic;
  };
  for (const op of operations) {
    if (op.kind === 'KAFKA_OUT' && op.kafka?.topic) topicOf(op.kafka.topic).producers.push(op.id);
    if (op.kind === 'KAFKA_IN') for (const t of op.kafka?.topics ?? []) topicOf(t).consumers.push(op.id);
  }
  for (const op of operations) {
    if (op.kind === 'KAFKA_IN' && op.kafka?.topicPattern) {
      const re = new RegExp(`^${op.kafka.topicPattern}$`);
      for (const topic of topics.values()) if (re.test(topic.name)) topic.consumers.push(op.id);
    }
  }
  for (const op of operations.filter((o) => o.kind === 'KAFKA_OUT')) {
    const writer = opMeta.get(op.id)!.svc;
    if (!op.kafka?.topic) {
      const ghostId = `ghost:topic:${op.id}`;
      ghosts.set(ghostId, {
        id: ghostId,
        type: 'UNRESOLVED_TOPIC',
        label: 'unresolved topic',
        service: writer.name,
        detail: 'The topic is built at runtime, so nobody can tell where these messages go.',
        callers: [op.id],
        links: [],
        issues: [],
      });
      const fields = fieldRefs(writer.schemas, op.payload, 'PAYLOAD');
      const link: Link = {
        id: `kafka:${op.id}->${ghostId}`,
        type: 'KAFKA',
        from: op.id,
        to: ghostId,
        fromService: writer.name,
        writer: op.id,
        ghost: ghostId,
        label: 'unresolved topic',
        status: 'UNRESOLVED',
        audience: 'INTERNAL',
        technical: false,
        description: op.description,
        contract: { status: 'NOT_CHECKED', findings: [] },
        fields,
        sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        issues: [],
      };
      ghosts.get(ghostId)!.links.push(link.id);
      op.links.push(link.id);
      links.push(link);
      const issue = addIssue({
        code: 'UNRESOLVED_TOPIC',
        severity: 'WARN',
        source: 'LIBRARY',
        service: writer.name,
        message: 'Topic is built at runtime (string concatenation). Declare it with @IntegrationInfo(topic = "...").',
        subjects: [op.id, link.id, ghostId],
        location: op.location,
        hint: 'Add @IntegrationInfo(topic = "card.audit.<region>") to the sending method.',
      });
      link.issues.push(issue.id);
      continue;
    }
    const topic = topics.get(`topic:${op.kafka.topic}`)!;
    if (topic.consumers.length === 0) {
      const fields = fieldRefs(writer.schemas, op.payload, 'PAYLOAD');
      const link: Link = {
        id: `kafka:${op.id}->${topic.id}`,
        type: 'KAFKA',
        from: op.id,
        to: topic.id,
        fromService: writer.name,
        writer: op.id,
        topic: topic.name,
        label: topic.name,
        status: 'OK',
        audience: 'INTERNAL',
        technical: false,
        description: op.description,
        contract: { status: 'NOT_CHECKED', findings: [] },
        fields,
        sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        issues: [],
      };
      topic.links.push(link.id);
      op.links.push(link.id);
      links.push(link);
    }
    for (const consumerId of topic.consumers) {
      const consumer = ops.get(consumerId)!;
      const reader = opMeta.get(consumerId)!.svc;
      const result = compare(
        'PAYLOAD',
        { service: writer.name, schemas: writer.schemas, root: rootSchema(writer.schemas, op.payload) },
        { service: reader.name, schemas: reader.schemas, root: rootSchema(reader.schemas, consumer.payload) },
      );
      const worst: Severity | undefined = result.findings.some((f) => f.severity === 'ERROR') ? 'ERROR' : result.findings.length ? 'WARN' : undefined;
      const fields = fieldRefs(writer.schemas, op.payload, 'PAYLOAD');
      const link: Link = {
        id: `kafka:${op.id}->${consumerId}@${topic.name}`,
        type: 'KAFKA',
        from: op.id,
        to: consumerId,
        fromService: writer.name,
        toService: reader.name,
        writer: op.id,
        reader: consumerId,
        topic: topic.name,
        label: topic.name,
        status: result.findings.length ? 'MISMATCH' : 'OK',
        audience: 'INTERNAL',
        technical: false,
        description: op.description ?? consumer.description,
        contract: {
          status: result.findings.length ? 'MISMATCH' : result.unknown ? 'UNKNOWN' : 'OK',
          severity: worst,
          findings: result.findings,
        },
        fields,
        sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        issues: [],
      };
      topic.links.push(link.id);
      op.links.push(link.id);
      consumer.links.push(link.id);
      links.push(link);
      if (result.findings.length) {
        const issue = addIssue({
          code: 'CONTRACT_MISMATCH',
          severity: worst!,
          source: 'SERVER',
          service: reader.name,
          message: `${topic.name} → ${reader.name}: ${result.findings[0].message}`,
          subjects: [link.id, op.id, consumerId, topic.id],
          hint: 'Align the message classes of producer and consumer.',
        });
        link.issues.push(issue.id);
      }
    }
  }
  // consumers without producers
  for (const topic of topics.values()) {
    if (topic.producers.length > 0) {
      if (topic.consumers.length === 0) {
        const issue = addIssue({
          code: 'NO_CONSUMER',
          severity: 'INFO',
          source: 'SERVER',
          message: `${topic.name} is produced, but nobody in the map consumes it.`,
          subjects: [topic.id, ...topic.producers],
        });
        topic.issues.push(issue.id);
      }
      continue;
    }
    for (const consumerId of topic.consumers) {
      const consumer = ops.get(consumerId)!;
      const reader = opMeta.get(consumerId)!.svc;
      const fields = fieldRefs(reader.schemas, consumer.payload, 'PAYLOAD');
      const link: Link = {
        id: `kafka:${topic.id}->${consumerId}`,
        type: 'KAFKA',
        from: topic.id,
        to: consumerId,
        toService: reader.name,
        reader: consumerId,
        topic: topic.name,
        label: topic.name,
        status: 'OK',
        audience: 'INTERNAL',
        technical: false,
        description: consumer.description,
        contract: { status: 'NOT_CHECKED', findings: [] },
        fields,
        sensitive: fields.filter((f) => sensitive(lastSegment(f.path))),
        issues: [],
      };
      topic.links.push(link.id);
      consumer.links.push(link.id);
      links.push(link);
    }
    const issue = addIssue({
      code: 'NO_PRODUCER',
      severity: 'WARN',
      source: 'SERVER',
      message: `${topic.name} is consumed by ${topic.consumers.map((c) => ops.get(c)!.service).join(', ')}, but no known service produces it.`,
      subjects: [topic.id, ...topic.consumers],
      hint: 'Is the producer missing from the map, or is the topic name wrong?',
    });
    topic.issues.push(issue.id);
  }

  // ---- sensitive data to externals
  for (const link of links) {
    if (link.status === 'EXTERNAL' && link.sensitive.length) {
      const ext = externals.get(link.external!)!;
      const names = [...new Set(link.sensitive.map((f) => lastSegment(f.path)))];
      const issue = addIssue({
        code: 'SENSITIVE_TO_EXTERNAL',
        severity: 'WARN',
        source: 'SERVER',
        service: link.fromService,
        message: `${link.fromService} sends ${names.join(', ')} to ${ext.name} (external).`,
        subjects: [link.id, link.from, ext.id],
        hint: 'Make sure this transfer is approved and the data is minimal.',
      });
      link.issues.push(issue.id);
      ext.issues.push(issue.id);
    }
  }

  // ---- callers, hubs, no known caller
  const callersOf = new Map<string, Set<string>>();
  for (const link of links) {
    if (link.type !== 'REST' || !link.toService || !link.fromService) continue;
    const set = callersOf.get(link.toService) ?? new Set();
    set.add(link.fromService);
    callersOf.set(link.toService, set);
  }
  const calledEndpoints = new Set(links.filter((l) => l.type === 'REST' && l.reader).map((l) => l.reader!));
  for (const op of operations) {
    if (op.kind === 'REST_IN' && op.audience === 'INTERNAL' && !op.technical && !calledEndpoints.has(op.id)) {
      addIssue({
        code: 'NO_KNOWN_CALLER',
        severity: 'INFO',
        source: 'SERVER',
        service: op.service,
        message: `Nobody in the map calls ${op.label} on ${op.service}.`,
        subjects: [op.id],
        hint: 'It may be called from outside the map, or it may be dead code.',
      });
    }
  }

  // attach issues to operations
  for (const issue of issues) for (const s of issue.subjects) ops.get(s)?.issues.push(issue.id);
  for (const ghost of ghosts.values()) ghost.issues = issues.filter((i) => i.subjects.includes(ghost.id)).map((i) => i.id);

  const services: ServiceNode[] = SERVICES.map((svc) => {
    const own = operations.filter((o) => o.service === svc.name);
    const outgoing = own.filter((o) => o.kind === 'REST_OUT' || o.kind === 'KAFKA_OUT');
    const callers = [...(callersOf.get(svc.name) ?? [])].sort();
    const callees = new Set<string>();
    for (const link of links) if (link.fromService === svc.name && link.toService && link.toService !== svc.name) callees.add(link.toService);
    const state = states[svc.name] ?? { status: 'UP' };
    const svcIssues = issues.filter((i) => i.service === svc.name || i.subjects.some((s) => ops.get(s)?.service === svc.name));
    const undescribed = own.filter((o) => !o.description).map((o) => o.id);
    const publicUrl = `http://localhost:${svc.port}${svc.contextPath ?? ''}`;
    return {
      id: `svc:${svc.name}`,
      name: svc.name,
      team: svc.team,
      description: svc.description,
      status: state.status,
      lastSeen: state.status === 'NO_DATA' ? undefined : new Date(now - (state.lastSeenAgoMs ?? 8000)).toISOString(),
      staleSince: state.status === 'STALE' ? new Date(now - (state.lastSeenAgoMs ?? 0) + 30000).toISOString() : undefined,
      lastError: state.error,
      hub: callers.length >= 3 && outgoing.length === 0,
      callers,
      callees: [...callees].sort(),
      publicUrl,
      swaggerUrl: `${publicUrl}/swagger-ui.html`,
      contextPath: svc.contextPath ?? '',
      libraryVersion: '0.1.0',
      descriptorGeneratedAt: new Date(now - 120000).toISOString(),
      operations: own.map((o) => o.id),
      counts: {
        restIn: own.filter((o) => o.kind === 'REST_IN').length,
        restOut: own.filter((o) => o.kind === 'REST_OUT').length,
        kafkaIn: own.filter((o) => o.kind === 'KAFKA_IN').length,
        kafkaOut: own.filter((o) => o.kind === 'KAFKA_OUT').length,
        scheduled: own.filter((o) => o.kind === 'SCHEDULED').length,
      },
      issueCounts: {
        ERROR: svcIssues.filter((i) => i.severity === 'ERROR').length,
        WARN: svcIssues.filter((i) => i.severity === 'WARN').length,
        INFO: svcIssues.filter((i) => i.severity === 'INFO').length,
      },
      coverage: { described: own.length - undescribed.length, total: own.length, undescribed },
    };
  });

  for (const svc of services) {
    if (svc.status !== 'UP') {
      addIssue({
        code: 'SERVICE_UNREACHABLE',
        severity: 'WARN',
        source: 'SERVER',
        service: svc.name,
        message:
          svc.status === 'STALE'
            ? `${svc.name} is unreachable; showing the last known data.`
            : `${svc.name} hasn't reported yet.`,
        subjects: [svc.id],
      });
    }
  }

  const presets: Preset[] = PRESETS.map((p) => {
    if (p.entry.topic) {
      const exists = topics.has(`topic:${p.entry.topic}`);
      return { ...p, from: exists ? `topic:${p.entry.topic}` : undefined, broken: !exists, reason: exists ? undefined : `No topic ${p.entry.topic} in the map.` };
    }
    const match = operations.find(
      (o) => o.service === p.entry.service && o.kind === 'REST_IN' && o.http?.method === p.entry.method && normalize(o.http!.path) === normalize(p.entry.path ?? ''),
    );
    return match
      ? { ...p, from: match.id, broken: false }
      : { ...p, broken: true, reason: `${p.entry.service} has no ${p.entry.method} ${p.entry.path}.` };
  });
  presets.push({
    id: 'contacts-update',
    name: 'Client updates contacts',
    entry: { service: 'client-profile-service', method: 'PATCH', path: '/api/v1/clients/{clientId}/contacts' },
    broken: true,
    reason: 'client-profile-service has no PATCH /api/v1/clients/{clientId}/contacts.',
  });

  const bySeverity: Record<Severity, number> = { ERROR: 0, WARN: 0, INFO: 0 };
  const byCode: Record<string, number> = {};
  for (const issue of issues) {
    bySeverity[issue.severity]++;
    byCode[issue.code] = (byCode[issue.code] ?? 0) + 1;
  }
  const statusCount = (s: string) => services.filter((x) => x.status === s).length;
  return {
    generatedAt: new Date(now).toISOString(),
    services,
    operations,
    topics: [...topics.values()].sort((a, b) => a.name.localeCompare(b.name)),
    externals: [...externals.values()],
    ghosts: [...ghosts.values()],
    channels: {
      id: 'channels',
      name: 'Channels (web & mobile)',
      endpoints: operations.filter((o) => o.kind === 'REST_IN' && o.audience === 'UI' && !o.technical).map((o) => o.id),
    },
    links,
    issues,
    presets,
    schemas,
    stats: {
      servicesConfigured: services.length,
      servicesUp: statusCount('UP'),
      servicesStale: statusCount('STALE'),
      servicesNoData: statusCount('NO_DATA'),
      operations: operations.length,
      links: links.length,
      restLinks: links.filter((l) => l.type === 'REST').length,
      kafkaLinks: links.filter((l) => l.type === 'KAFKA').length,
      topics: topics.size,
      externals: externals.size,
      issuesBySeverity: bySeverity,
      issuesByCode: byCode,
    },
  };
}

export function worst(statuses: LinkStatus[]): LinkStatus {
  const rank: LinkStatus[] = ['OK', 'EXTERNAL', 'MISMATCH', 'UNRESOLVED', 'BROKEN'];
  return statuses.reduce((w, s) => (rank.indexOf(s) > rank.indexOf(w) ? s : w), 'OK' as LinkStatus);
}
