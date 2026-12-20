/**
 * Contract between integration-map-server and the UI.
 * The server's Java records (com.demo.integrationmap.server.api) mirror these types exactly.
 *
 * Node ids used everywhere (links, issues, trace):
 *   service    "svc:<serviceName>"                        e.g. "svc:scoring-service"
 *   operation  "<serviceName>|<operationId>"              e.g. "application-service|REST_IN:POST /ui/api/v1/card-applications"
 *   topic      "topic:<topicName>"                        e.g. "topic:card.decision.made"
 *   external   "ext:<host>" or "ext:name:<feignName>"     e.g. "ext:api.credit-bureau.example"
 *   ghost      "ghost:endpoint:<service>|<METHOD> <path>" missing endpoint on a known service
 *              "ghost:url:<raw url>"                      Feign url with an unresolved placeholder
 *              "ghost:topic:<operation node id>"          Kafka send whose topic is unknown
 *   channels   "channels"                                 the "Channels (web & mobile)" node
 */

export type Severity = 'ERROR' | 'WARN' | 'INFO';
export type ServiceStatus = 'UP' | 'STALE' | 'NO_DATA';
export type OperationKind = 'REST_IN' | 'REST_OUT' | 'KAFKA_IN' | 'KAFKA_OUT' | 'SCHEDULED';
/** REST_IN endpoints: UI (matches ui-path-patterns) or INTERNAL. Links to external systems: EXTERNAL. */
export type Audience = 'UI' | 'INTERNAL' | 'EXTERNAL';
export type ResolvedBy = 'CONSTANT' | 'BEAN_FIELD' | 'CONFIG_PROPERTIES' | 'STATIC_FIELD' | 'ANNOTATION' | 'UNRESOLVED';
/**
 * OK          matched (contract OK or unknown)
 * MISMATCH    contract mismatch (amber)
 * BROKEN      missing endpoint (red)
 * UNRESOLVED  unresolved URL placeholder or unresolved topic (red)
 * EXTERNAL    call to an external system (grey)
 */
export type LinkStatus = 'OK' | 'MISMATCH' | 'BROKEN' | 'UNRESOLVED' | 'EXTERNAL';
export type ContractStatus = 'OK' | 'MISMATCH' | 'UNKNOWN' | 'NOT_CHECKED';
export type Part = 'REQUEST' | 'RESPONSE' | 'PAYLOAD' | 'PARAM';

/** An OpenAPI 3.0 schema object as produced by swagger-core ($ref: "#/components/schemas/<Name>"). */
export type JsonSchema = Record<string, unknown>;

// ---------------------------------------------------------------------------------------------
// GET /api/graph
// ---------------------------------------------------------------------------------------------

export interface GraphResponse {
  generatedAt: string; // ISO instant the graph was built
  /** LIVE: the server polls the services. SNAPSHOT: descriptors were loaded from saved files; nothing is polled. */
  mode?: 'LIVE' | 'SNAPSHOT';
  snapshotTakenAt?: string; // ISO instant, SNAPSHOT mode only
  services: ServiceNode[];
  operations: OperationNode[];
  topics: TopicNode[];
  externals: ExternalNode[];
  ghosts: GhostNode[];
  channels: ChannelsNode;
  links: Link[];
  issues: Issue[];
  presets: Preset[];
  /** service name -> schema name -> schema. Resolve $ref within the same service. */
  schemas: Record<string, Record<string, JsonSchema>>;
  stats: Stats;
  /** integration-map.title: shown under the app name in the header */
  title?: string;
}

export interface ServiceNode {
  id: string; // "svc:<name>"
  name: string; // configured name = id on the map
  reportedName?: string; // name the descriptor reports, only when different from `name`
  team?: string;
  description?: string;
  status: ServiceStatus;
  lastSeen?: string; // ISO: last successful poll
  staleSince?: string; // ISO: first failed poll after the last success (STALE only)
  lastError?: string; // why the last poll failed
  hub: boolean; // shared service: called by >= hub-min-callers services, calls nothing
  callers: string[]; // service names that call this service
  callees: string[]; // service names this service calls (REST) or feeds (Kafka)
  publicUrl?: string;
  swaggerUrl?: string; // publicUrl + /swagger-ui.html, when publicUrl is configured
  contextPath?: string;
  libraryVersion?: string;
  descriptorGeneratedAt?: string;
  operations: string[]; // operation node ids
  counts: { restIn: number; restOut: number; kafkaIn: number; kafkaOut: number; scheduled: number };
  issueCounts: { ERROR: number; WARN: number; INFO: number };
  coverage: { described: number; total: number; undescribed: string[] }; // undescribed: operation node ids
}

export interface Param {
  in: 'path' | 'query' | 'header' | 'cookie';
  name: string;
  type?: string; // OpenAPI type
  required: boolean;
}

export interface TypeRef {
  type?: string; // Java type, e.g. "com.demo.cards.scoring.client.ProductLimitsDto"
  schema?: string; // name in GraphResponse.schemas[service]
  inline?: JsonSchema; // schema of non-model roots (arrays, primitives)
  unknown?: boolean; // String, byte[], Map, Object: nothing known about the content
}

export interface OperationNode {
  id: string; // "<service>|<operationId>"
  service: string;
  operationId: string; // id from the descriptor
  kind: OperationKind;
  /**
   * REST_IN   "POST /ui/api/v1/card-applications"
   * REST_OUT  "GET /api/v1/product-models/{productCode}"   (full path the call goes to)
   * KAFKA_IN  "из card.decision.made"  or  "по шаблону card\.production\..+" for topicPattern listeners
   * KAFKA_OUT "в card.decision.made"  or  "в (топик не определён)"
   * SCHEDULED "cron 0 0 2 * * *"  or  "раз в 5 мин"
   */
  label: string;
  description?: string;
  technical: boolean;
  audience?: Audience; // REST_IN only: UI or INTERNAL
  entry: boolean; // REST_IN, KAFKA_IN, SCHEDULED
  http?: { method: string; path: string };
  /** REST_OUT: url path + client path + method path, normalized, e.g. "/reference/api/v1/branches/{branchCode}" */
  callPath?: string;
  /** REST_OUT: full url when the client has a resolved url, e.g. "http://product-catalog-service:8080/api/v1/..." */
  callUrl?: string;
  client?: { name: string; contextId?: string; url?: string; urlSource?: string; path?: string; pathSource?: string };
  kafka?: {
    topics?: string[];
    topicPattern?: string;
    groupId?: string;
    topicsSource?: string[];
    topicPatternSource?: string;
    topic?: string;
    resolvedBy?: ResolvedBy;
    topicSource?: string;
  };
  schedule?: { cron?: string; fixedDelay?: string; fixedRate?: string; initialDelay?: string; zone?: string; source?: string };
  handler?: string; // "com.x.Foo#method"
  location?: string; // "com.x.Foo#method:41"
  params?: Param[];
  request?: TypeRef;
  response?: TypeRef;
  payload?: TypeRef;
  triggers?: string[]; // operation node ids this entry causes, in code order
  triggersComplete?: boolean;
  links: string[]; // ids of links touching this operation
  issues: string[]; // ids of issues about this operation
}

export interface TopicNode {
  id: string; // "topic:<name>"
  name: string;
  producers: string[]; // KAFKA_OUT operation ids
  consumers: string[]; // KAFKA_IN operation ids (pattern listeners included)
  links: string[];
  issues: string[];
}

export interface ExternalNode {
  id: string; // "ext:<host>" | "ext:name:<feignName>"
  name: string; // Feign client name, e.g. "credit-bureau"
  host?: string;
  url?: string;
  callers: string[]; // REST_OUT operation ids
  services: string[]; // calling service names
  links: string[];
  issues: string[];
}

export type GhostType = 'MISSING_ENDPOINT' | 'UNRESOLVED_URL' | 'UNRESOLVED_TOPIC';

export interface GhostNode {
  id: string;
  type: GhostType;
  label: string; // "GET /reference/api/v1/branches/{branchCode}/delivery-address", "${clients.x.url}", "unresolved topic"
  service?: string; // MISSING_ENDPOINT: target service; UNRESOLVED_TOPIC: sending service
  detail?: string; // human explanation
  callers: string[]; // operation ids
  links: string[];
  issues: string[];
}

export interface ChannelsNode {
  id: 'channels';
  name: string; // "Channels (web & mobile)"
  endpoints: string[]; // REST_IN operation ids with audience UI (excluding technical)
}

export interface FieldRef {
  part: Part;
  path: string; // "passportNumber", "applicant.birthDate", "cards[].pan"
}

export interface ContractFinding {
  part: Part; // REQUEST | RESPONSE | PAYLOAD
  path: string;
  problem: 'MISSING_FIELD' | 'TYPE_MISMATCH' | 'UNKNOWN_ENUM_VALUES';
  severity: Severity;
  message: string;
  writer: { service?: string; schema?: string; type?: string; values?: string[] }; // what is sent
  reader: { service?: string; schema?: string; type?: string; required?: boolean; values?: string[] }; // what is expected
}

export interface Contract {
  status: ContractStatus;
  severity?: Severity; // worst finding
  findings: ContractFinding[];
}

export interface Link {
  id: string;
  type: 'REST' | 'KAFKA';
  /** REST: REST_OUT op id. KAFKA: KAFKA_OUT op id, or the topic id for a consumer with no producer. */
  from: string;
  /** REST: REST_IN op id | external id | ghost id. KAFKA: KAFKA_IN op id, or the topic id / ghost id when there is no consumer. */
  to: string;
  fromService?: string;
  toService?: string;
  writer?: string; // op id that writes (REST_OUT / KAFKA_OUT), if any
  reader?: string; // op id that reads (REST_IN / KAFKA_IN), if any
  topic?: string; // KAFKA: topic name
  external?: string; // external node id
  ghost?: string; // ghost node id
  /** REST: "GET /api/v1/product-models/{productCode}" (callee path when matched). KAFKA: topic name. */
  label: string;
  status: LinkStatus;
  audience: Audience; // INTERNAL between services, EXTERNAL to externals
  technical: boolean; // the endpoint it reaches is technical
  description?: string; // caller's description, else callee's
  contract: Contract;
  sensitive: FieldRef[]; // sensitive fields carried (writer side)
  fields: FieldRef[]; // every field carried (writer side), for field lineage
  issues: string[];
}

export type IssueCode =
  | 'ENDPOINT_NOT_FOUND'
  | 'CONTRACT_MISMATCH'
  | 'NO_PRODUCER'
  | 'NO_CONSUMER'
  | 'SENSITIVE_TO_EXTERNAL'
  | 'NO_KNOWN_CALLER'
  | 'SERVICE_UNREACHABLE'
  | 'UNRESOLVED_TOPIC'
  | 'UNRESOLVED_URL'
  | 'ANNOTATION_MISMATCH'
  | 'UNKNOWN_PAYLOAD'
  | 'TRIGGERS_INCOMPLETE'
  | 'SCAN_FAILED';

export interface Issue {
  id: string;
  code: IssueCode;
  severity: Severity;
  message: string;
  source: 'SERVER' | 'LIBRARY';
  service?: string;
  subjects: string[]; // node / link / operation ids; the first one is the one to focus
  location?: string; // "Class#method:line" for library warnings
  hint?: string; // how to fix
}

export interface PresetEntry {
  service?: string;
  method?: string;
  path?: string;
  topic?: string;
  operation?: string; // operation id from the descriptor
}

export interface Preset {
  id: string;
  name: string;
  description?: string;
  entry: PresetEntry;
  from?: string; // what to pass to /api/trace?from=...; absent when broken
  broken: boolean;
  reason?: string; // why it is broken
}

export interface Stats {
  servicesConfigured: number;
  servicesUp: number;
  servicesStale: number;
  servicesNoData: number;
  operations: number;
  links: number;
  restLinks: number;
  kafkaLinks: number;
  topics: number;
  externals: number;
  issuesBySeverity: Record<Severity, number>;
  issuesByCode: Record<string, number>;
}

// ---------------------------------------------------------------------------------------------
// GET /api/trace?from=<operation node id | topic:<name>>
// ---------------------------------------------------------------------------------------------

export type TraceNodeType = 'ACTIVATION' | 'TOPIC' | 'EXTERNAL' | 'GHOST' | 'CHANNELS';

export interface TraceNode {
  id: string; // the graph node id (operation id for activations)
  type: TraceNodeType;
  /**
   * ACTIVATION / EXTERNAL / GHOST: the step (column), entry = 1.
   * CHANNELS, and the entry topic of a topic trace: 0.
   * TOPIC: the step of its consumers; draw it between column step-1 and column step.
   */
  step: number;
  service?: string;
  operation?: string; // operation node id (ACTIVATION)
  hub: boolean; // node belongs to a hub service (UI may fold it into a chip on the caller card)
  truncated?: boolean; // not expanded because a limit was hit
}

export type TraceLinkType = 'CHANNEL' | 'REST' | 'KAFKA' | 'SCHEDULE';

export interface TraceLink {
  id: string;
  type: TraceLinkType;
  from: string; // trace node id
  to: string; // trace node id
  step: number; // the step this link leads into
  via?: string; // outgoing operation id (REST_OUT / KAFKA_OUT); for SCHEDULE the SCHEDULED op id
  graphLink?: string; // id of the same link in GraphResponse.links
  label: string; // "GET /api/v1/product-models/{productCode}" | "card.decision.made" | "cron 0 0 2 * * *"
  possible: boolean; // no/incomplete trigger info: any outgoing operation of the service may run
  inferred: boolean; // "continues on schedule"
  loop: boolean; // closes a cycle
}

export interface TraceStep {
  step: number;
  nodes: string[];
  links: string[];
}

export interface TraceResponse {
  from: string;
  title: string; // label of the entry, e.g. "POST /ui/api/v1/card-applications" or "card.account.opened"
  entryService?: string;
  nodes: TraceNode[];
  links: TraceLink[];
  steps: TraceStep[]; // ascending by step, starting at 0
  truncated: boolean;
  truncatedReason?: string;
}

// ---------------------------------------------------------------------------------------------
// GET /api/status   (for scripts)
// ---------------------------------------------------------------------------------------------

export interface StatusResponse {
  servicesConfigured: number;
  servicesUp: number;
  operations: number;
  links: number;
  issuesBySeverity: Record<Severity, number>;
  issuesByCode: Record<string, number>;
}

// GET /api/descriptors/{service} returns the raw descriptor JSON (404 when none yet).
// POST /api/refresh polls every service now and returns StatusResponse.
