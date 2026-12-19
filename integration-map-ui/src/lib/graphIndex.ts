import type {
  ExternalNode,
  GhostNode,
  GraphResponse,
  Issue,
  Link,
  LinkStatus,
  OperationNode,
  ServiceNode,
  Severity,
  TopicNode,
} from '../api/types';

/** Fixed, colour-blind-safe team palette (Paul Tol "light"); assigned by sorted team name. */
export const TEAM_PALETTE = [
  '#77AADD', // light blue
  '#44BB99', // mint
  '#EE8866', // orange
  '#BBCC33', // pear
  '#99DDFF', // light cyan
  '#AAAA00', // olive
  '#FFAABB', // pink
  '#EEDD88', // light yellow
  '#B8B8C8', // pale grey-violet
];

export type EntityKind =
  | 'service'
  | 'operation'
  | 'topic'
  | 'external'
  | 'ghost'
  | 'link'
  | 'channels'
  | 'schema'
  | 'field';

export interface GraphIndex {
  graph: GraphResponse;
  services: Map<string, ServiceNode>; // by name
  servicesById: Map<string, ServiceNode>;
  ops: Map<string, OperationNode>;
  topics: Map<string, TopicNode>; // by id
  topicsByName: Map<string, TopicNode>;
  externals: Map<string, ExternalNode>;
  ghosts: Map<string, GhostNode>;
  links: Map<string, Link>;
  issues: Map<string, Issue>;
  issuesBySubject: Map<string, Issue[]>;
  teams: string[];
  hubs: Set<string>;
  /** field name (last path segment) -> ids of links that carry it */
  fieldLinks: Map<string, string[]>;
  teamColor(team?: string | null): string;
  kindOf(id: string | null | undefined): EntityKind | undefined;
  /** Map node that stands for an entity (service card, topic pill, external, ghost, channels). */
  mapNodeOf(id: string): string | undefined;
  issuesFor(id: string): Issue[];
  serviceIssues(name: string): Issue[];
  linkOfPair(writer: string, reader: string): Link | undefined;
}

export function shortServiceName(name: string): string {
  return name.replace(/-service$/, '');
}

export function lastSegment(path: string): string {
  const cleaned = path.replace(/\[\]/g, '');
  const parts = cleaned.split('.');
  return parts[parts.length - 1];
}

export function buildIndex(graph: GraphResponse): GraphIndex {
  const services = new Map(graph.services.map((s) => [s.name, s]));
  const servicesById = new Map(graph.services.map((s) => [s.id, s]));
  const ops = new Map(graph.operations.map((o) => [o.id, o]));
  const topics = new Map(graph.topics.map((t) => [t.id, t]));
  const topicsByName = new Map(graph.topics.map((t) => [t.name, t]));
  const externals = new Map(graph.externals.map((e) => [e.id, e]));
  const ghosts = new Map(graph.ghosts.map((g) => [g.id, g]));
  const links = new Map(graph.links.map((l) => [l.id, l]));
  const issues = new Map(graph.issues.map((i) => [i.id, i]));

  const issuesBySubject = new Map<string, Issue[]>();
  for (const issue of graph.issues) {
    for (const subject of issue.subjects) {
      const list = issuesBySubject.get(subject) ?? [];
      list.push(issue);
      issuesBySubject.set(subject, list);
    }
  }

  const teams = [...new Set(graph.services.map((s) => s.team).filter((t): t is string => !!t))].sort((a, b) =>
    a.localeCompare(b),
  );
  const teamColors = new Map(teams.map((t, i) => [t, TEAM_PALETTE[i % TEAM_PALETTE.length]]));
  const hubs = new Set(graph.services.filter((s) => s.hub).map((s) => s.name));

  const fieldLinks = new Map<string, string[]>();
  for (const link of graph.links) {
    const seen = new Set<string>();
    for (const f of link.fields ?? []) {
      const name = lastSegment(f.path);
      if (seen.has(name)) continue;
      seen.add(name);
      const list = fieldLinks.get(name) ?? [];
      list.push(link.id);
      fieldLinks.set(name, list);
    }
  }

  const pairIndex = new Map<string, Link>();
  for (const link of graph.links) {
    if (link.writer && link.reader) pairIndex.set(`${link.writer}=>${link.reader}`, link);
  }

  function kindOf(id: string | null | undefined): EntityKind | undefined {
    if (!id) return undefined;
    if (id === 'channels') return 'channels';
    if (id.startsWith('svc:')) return 'service';
    if (id.startsWith('topic:')) return 'topic';
    if (id.startsWith('ext:')) return 'external';
    if (id.startsWith('ghost:')) return 'ghost';
    if (id.startsWith('schema:')) return 'schema';
    if (id.startsWith('field:')) return 'field';
    if (links.has(id)) return 'link';
    if (ops.has(id)) return 'operation';
    return undefined;
  }

  function mapNodeOf(id: string): string | undefined {
    const kind = kindOf(id);
    switch (kind) {
      case 'service':
      case 'topic':
      case 'external':
      case 'ghost':
      case 'channels':
        return id;
      case 'operation': {
        const op = ops.get(id);
        return op ? `svc:${op.service}` : undefined;
      }
      case 'link': {
        const link = links.get(id);
        if (!link) return undefined;
        const writer = link.writer ? ops.get(link.writer) : undefined;
        return writer ? `svc:${writer.service}` : link.topic ? `topic:${link.topic}` : undefined;
      }
      case 'schema': {
        const service = id.split(':')[1];
        return service ? `svc:${service}` : undefined;
      }
      default:
        return undefined;
    }
  }

  function issuesFor(id: string): Issue[] {
    return issuesBySubject.get(id) ?? [];
  }

  function serviceIssues(name: string): Issue[] {
    const svcId = `svc:${name}`;
    return graph.issues.filter(
      (i) =>
        i.service === name ||
        i.subjects.includes(svcId) ||
        i.subjects.some((s) => ops.get(s)?.service === name),
    );
  }

  return {
    graph,
    services,
    servicesById,
    ops,
    topics,
    topicsByName,
    externals,
    ghosts,
    links,
    issues,
    issuesBySubject,
    teams,
    hubs,
    fieldLinks,
    teamColor: (team) => (team ? teamColors.get(team) ?? '#B8B8C8' : '#B8B8C8'),
    kindOf,
    mapNodeOf,
    issuesFor,
    serviceIssues,
    linkOfPair: (writer, reader) => pairIndex.get(`${writer}=>${reader}`),
  };
}

const STATUS_RANK: Record<LinkStatus, number> = {
  OK: 0,
  EXTERNAL: 1,
  MISMATCH: 2,
  UNRESOLVED: 3,
  BROKEN: 4,
};

export function worstStatus(statuses: LinkStatus[]): LinkStatus {
  let worst: LinkStatus = 'OK';
  for (const s of statuses) if (STATUS_RANK[s] > STATUS_RANK[worst]) worst = s;
  return worst;
}

const SEVERITY_RANK: Record<Severity, number> = { INFO: 0, WARN: 1, ERROR: 2 };

export function worstSeverity(severities: Severity[]): Severity | undefined {
  let worst: Severity | undefined;
  for (const s of severities) if (!worst || SEVERITY_RANK[s] > SEVERITY_RANK[worst]) worst = s;
  return worst;
}

export function severityRank(s: Severity): number {
  return SEVERITY_RANK[s];
}

/** Human label for where an operation sits: "POST /ui/api/v1/x" etc. */
export function opTitle(op: OperationNode): string {
  return op.label;
}

export function isUiEndpoint(op: OperationNode): boolean {
  return op.kind === 'REST_IN' && op.audience === 'UI';
}
