import {
  ArrowLeft,
  ArrowRight,
  Braces,
  Clock,
  ExternalLink,
  Fingerprint,
  Globe,
  MonitorSmartphone,
  Radio,
  Server,
  ShieldAlert,
  Workflow,
  X,
} from 'lucide-react';
import type { ReactNode } from 'react';
import type { Issue, Link, OperationNode, Part, TypeRef } from '../../api/types';
import { scheduleLabel, shortLocation, timeAgo } from '../../lib/format';
import { lastSegment, type GraphIndex } from '../../lib/graphIndex';
import type { SchemaMap } from '../../lib/schema';
import { useNow } from '../../state/data';
import { useSelect } from '../../state/selection';
import { useUrlState } from '../../state/url';
import { describeEnd } from '../table/TableView';
import { Button, cx, IconButton, KIND_LABEL, KindBadge, SensitiveBadge, StatusBadge, TeamDot } from '../common/ui';
import { ContractDiff, IssueList, KV, LinkRow, OpRow, RawDescriptor, RawJson, Section } from './parts';
import { SchemaTree } from './SchemaTree';

function Header({ icon, kicker, title, mono, subtitle, onClose, onBack, extra }: {
  icon: ReactNode;
  kicker: string;
  title: string;
  mono?: boolean;
  subtitle?: ReactNode;
  onClose: () => void;
  onBack?: () => void;
  extra?: ReactNode;
}) {
  return (
    <div className="px-5 pt-4 pb-4">
      <div className="mb-2 flex items-center justify-between">
        <div className="flex items-center gap-1.5 text-[11px] font-semibold tracking-wider text-slate-500 uppercase dark:text-slate-400">
          {onBack ? (
            <button type="button" onClick={onBack} className="mr-1 inline-flex items-center gap-1 rounded px-1 py-0.5 normal-case tracking-normal text-blue-600 hover:bg-blue-50 dark:text-blue-400 dark:hover:bg-blue-500/10">
              <ArrowLeft className="size-3.5" /> Issues
            </button>
          ) : null}
          {icon}
          {kicker}
        </div>
        <IconButton label="Close details (Esc)" onClick={onClose} className="-mr-2 size-7">
          <X className="size-4" />
        </IconButton>
      </div>
      <h2 className={cx('text-[15px] leading-snug font-semibold break-words text-slate-900 dark:text-white', mono && 'font-mono text-[13.5px]')}>{title}</h2>
      {subtitle ? <div className="mt-1 text-[12.5px] text-slate-600 dark:text-slate-400">{subtitle}</div> : null}
      {extra ? <div className="mt-3 flex flex-wrap items-center gap-2">{extra}</div> : null}
    </div>
  );
}

function sensitiveFor(links: Link[], part: Part): string[] {
  return links.flatMap((l) => l.sensitive.filter((f) => f.part === part).map((f) => f.path));
}

function TypeBlock({ title, service, typeRef, schemas, sensitive, highlight, empty }: {
  title: string;
  service?: string;
  typeRef?: TypeRef;
  schemas: SchemaMap;
  sensitive?: string[];
  highlight?: string;
  empty?: string;
}) {
  return (
    <div className="mb-3 last:mb-0">
      <div className="mb-1 flex items-center gap-1.5 text-[11.5px] font-medium text-slate-600 dark:text-slate-300">
        <Braces className="size-3.5 text-slate-400" aria-hidden />
        {title}
        {service ? <span className="font-normal text-slate-400">· {service}</span> : null}
      </div>
      <div className="rounded-lg border border-slate-200 p-2 dark:border-slate-700/80">
        <SchemaTree schemas={schemas} typeRef={typeRef} sensitive={sensitive} highlight={highlight} emptyText={empty} />
      </div>
    </div>
  );
}

export function Drawer({ index, id, onClose, onBack }: { index: GraphIndex; id: string; onClose: () => void; onBack?: () => void }) {
  const kind = index.kindOf(id);
  const body = (() => {
    switch (kind) {
      case 'service':
        return <ServicePanel index={index} id={id} onClose={onClose} onBack={onBack} />;
      case 'operation':
        return <OperationPanel index={index} op={index.ops.get(id)!} onClose={onClose} onBack={onBack} />;
      case 'link':
        return <LinkPanel index={index} link={index.links.get(id)!} onClose={onClose} onBack={onBack} />;
      case 'topic':
        return index.topics.has(id) ? <TopicPanel index={index} id={id} onClose={onClose} onBack={onBack} /> : null;
      case 'external':
        return index.externals.has(id) ? <ExternalPanel index={index} id={id} onClose={onClose} onBack={onBack} /> : null;
      case 'ghost':
        return index.ghosts.has(id) ? <GhostPanel index={index} id={id} onClose={onClose} onBack={onBack} /> : null;
      case 'channels':
        return <ChannelsPanel index={index} onClose={onClose} onBack={onBack} />;
      case 'schema':
        return <SchemaPanel index={index} id={id} onClose={onClose} onBack={onBack} />;
      case 'field':
        return <FieldPanel index={index} name={id.slice('field:'.length)} onClose={onClose} onBack={onBack} />;
      default:
        return null;
    }
  })();
  if (!body) {
    return (
      <div className="p-5">
        <div className="flex items-center justify-between">
          <span className="text-[13px] font-medium text-slate-700 dark:text-slate-200">Not on the map</span>
          <IconButton label="Close" onClick={onClose}>
            <X className="size-4" />
          </IconButton>
        </div>
        <p className="mt-2 text-[12.5px] text-slate-500 dark:text-slate-400">
          <span className="font-mono break-all">{id}</span> isn't in the current graph. It may have been renamed or its service stopped reporting.
        </p>
      </div>
    );
  }
  return body;
}

type PanelProps = { index: GraphIndex; onClose: () => void; onBack?: () => void };

function ServicePanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const service = index.servicesById.get(id)!;
  const now = useNow(10_000);
  const ops = service.operations.map((o) => index.ops.get(o)).filter((o): o is OperationNode => !!o);
  const groups: [string, OperationNode[]][] = [
    ['UI endpoints', ops.filter((o) => o.kind === 'REST_IN' && o.audience === 'UI')],
    ['Internal endpoints', ops.filter((o) => o.kind === 'REST_IN' && o.audience !== 'UI')],
    ['Calls', ops.filter((o) => o.kind === 'REST_OUT')],
    ['Publishes', ops.filter((o) => o.kind === 'KAFKA_OUT')],
    ['Consumes', ops.filter((o) => o.kind === 'KAFKA_IN')],
    ['Scheduled', ops.filter((o) => o.kind === 'SCHEDULED')],
  ];
  const issues = index.serviceIssues(service.name);
  const pct = service.coverage.total ? Math.round((service.coverage.described / service.coverage.total) * 100) : 100;
  const statusLine =
    service.status === 'UP' ? (
      <span className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300">
        <span className="size-2 rounded-full bg-emerald-500" aria-hidden /> Reporting · updated {timeAgo(service.lastSeen, now)}
      </span>
    ) : service.status === 'STALE' ? (
      <span className="inline-flex items-center gap-1.5 text-amber-700 dark:text-amber-300">
        <Clock className="size-3.5" aria-hidden /> Unreachable since {timeAgo(service.staleSince, now)} — showing data from {timeAgo(service.lastSeen, now)}
      </span>
    ) : (
      <span className="inline-flex items-center gap-1.5 text-slate-500 dark:text-slate-400">
        <span className="size-2 rounded-full border border-dashed border-slate-400" aria-hidden /> Waiting for data
      </span>
    );
  return (
    <>
      <Header
        icon={<Server className="size-3.5" />}
        kicker={service.hub ? 'Shared service' : 'Service'}
        title={service.name}
        subtitle={service.description}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            <span className="inline-flex items-center gap-1.5 text-[12px] text-slate-600 dark:text-slate-300">
              <TeamDot color={index.teamColor(service.team)} />
              {service.team ?? 'No team'}
            </span>
            {service.swaggerUrl ? (
              <a
                href={service.swaggerUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 rounded-md border border-slate-200 px-2 py-0.5 text-[12px] font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                Open Swagger UI <ExternalLink className="size-3" aria-hidden />
              </a>
            ) : null}
          </>
        }
      />
      <Section title="Status">
        <div className="text-[12.5px]">{statusLine}</div>
        {service.lastError && service.status !== 'UP' ? <div className="mt-1 font-mono text-[11px] text-slate-500 dark:text-slate-400">{service.lastError}</div> : null}
        {service.reportedName ? (
          <div className="mt-1 text-[12px] text-slate-500 dark:text-slate-400">
            Reports itself as <span className="font-mono">{service.reportedName}</span>
          </div>
        ) : null}
        {service.hub ? (
          <div className="mt-1.5 text-[12px] text-slate-600 dark:text-slate-400">
            Called by {service.callers.length} services ({service.callers.join(', ')}) and calls nothing itself, so the map can fold it into chips.
          </div>
        ) : null}
      </Section>
      <Section title="Counts">
        <div className="grid grid-cols-5 gap-2 text-center">
          {(
            [
              ['REST in', service.counts.restIn],
              ['REST out', service.counts.restOut],
              ['Kafka in', service.counts.kafkaIn],
              ['Kafka out', service.counts.kafkaOut],
              ['Jobs', service.counts.scheduled],
            ] as const
          ).map(([label, value]) => (
            <div key={label} className="rounded-lg bg-slate-50 py-2 dark:bg-slate-800/50">
              <div className="text-[15px] font-semibold text-slate-900 tabular-nums dark:text-white">{value}</div>
              <div className="text-[10.5px] text-slate-500 dark:text-slate-400">{label}</div>
            </div>
          ))}
        </div>
      </Section>
      <Section title="Description coverage" right={<span className="text-[12px] text-slate-500 tabular-nums">{service.coverage.described}/{service.coverage.total}</span>}>
        <div className="h-1.5 overflow-hidden rounded-full bg-slate-100 dark:bg-slate-800">
          <div className="h-full rounded-full bg-blue-500" style={{ width: `${pct}%` }} />
        </div>
        {service.coverage.undescribed.length ? (
          <div className="mt-2">
            <div className="mb-1 text-[12px] text-slate-500 dark:text-slate-400">Without a description:</div>
            {service.coverage.undescribed.map((opId) => {
              const op = index.ops.get(opId);
              return op ? <OpRow key={opId} index={index} op={op} /> : null;
            })}
          </div>
        ) : (
          <div className="mt-2 text-[12px] text-slate-500 dark:text-slate-400">Every operation has a description.</div>
        )}
      </Section>
      <Section title={`Issues (${issues.length})`}>
        <IssueList issues={issues} />
      </Section>
      {groups.map(([title, list]) =>
        list.length ? (
          <Section key={title} title={`${title} (${list.length})`}>
            <div className="-mx-2">
              {list.map((op) => (
                <OpRow key={op.id} index={index} op={op} />
              ))}
            </div>
          </Section>
        ) : null,
      )}
      <Section title="Source">
        <RawDescriptor service={service.name} />
      </Section>
    </>
  );
}

function OperationPanel({ index, op, onClose, onBack }: PanelProps & { op: OperationNode }) {
  const { update } = useUrlState();
  const select = useSelect();
  const schemas = index.graph.schemas[op.service] ?? {};
  const links = op.links.map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  const issues = op.issues.map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const service = index.services.get(op.service);
  const traceButton = op.entry ? (
    <Button variant="primary" size="xs" onClick={() => update({ from: op.id, preset: null, step: null, sel: null, focus: null }, { view: 'process' })}>
      <Workflow className="size-3.5" /> Trace from here
    </Button>
  ) : null;
  return (
    <>
      <Header
        icon={<KindBadge kind={op.kind} method={op.http?.method} />}
        kicker={`${KIND_LABEL[op.kind]}${op.audience === 'UI' ? ' · UI-facing' : op.kind === 'REST_IN' ? ' · internal' : ''}${op.technical ? ' · technical' : ''}`}
        title={op.kind === 'REST_IN' ? `${op.http?.method} ${op.http?.path}` : op.kind === 'REST_OUT' ? `${op.http?.method} ${op.callPath ?? op.http?.path}` : op.label}
        mono
        subtitle={op.description ?? <span className="italic">No description</span>}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            <button type="button" onClick={() => select(`svc:${op.service}`)} className="inline-flex items-center gap-1.5 text-[12px] font-medium text-slate-700 hover:underline dark:text-slate-200">
              <TeamDot color={index.teamColor(service?.team)} />
              {op.service}
            </button>
            {traceButton}
          </>
        }
      />
      <Section title="Source">
        <dl>
          {op.location || op.handler ? <KV label="Code"><span className="font-mono text-[11.5px]">{shortLocation(op.location ?? op.handler)}</span></KV> : null}
          {op.client ? (
            <>
              <KV label="Feign client">
                <span className="font-mono text-[11.5px]">{op.client.name}</span>
                {op.client.contextId ? <span className="text-slate-500"> (contextId {op.client.contextId})</span> : null}
              </KV>
              <KV label="URL">
                {op.client.url ? <span className="font-mono text-[11.5px]">{op.client.url}</span> : <span className="text-slate-500">none — resolved by name (load balancer)</span>}
                {op.client.urlSource ? <div className="font-mono text-[11px] text-slate-500 dark:text-slate-400">{op.client.urlSource}</div> : null}
              </KV>
              {op.client.path ? <KV label="Client path"><span className="font-mono text-[11.5px]">{op.client.path}</span></KV> : null}
              {op.callUrl ? <KV label="Calls"><span className="font-mono text-[11.5px] break-all">{op.callUrl}</span></KV> : null}
            </>
          ) : null}
          {op.kafka?.topic || op.kafka?.resolvedBy ? (
            <>
              <KV label="Topic">
                {op.kafka.topic ? (
                  <button type="button" className="font-mono text-[11.5px] hover:underline" onClick={() => select(`topic:${op.kafka!.topic}`)}>
                    {op.kafka.topic}
                  </button>
                ) : (
                  <span className="font-medium text-red-700 dark:text-red-300">unresolved</span>
                )}
              </KV>
              <KV label="Resolved by"><span className="font-mono text-[11.5px]">{op.kafka.resolvedBy}</span></KV>
              {op.kafka.topicSource ? <KV label="Config"><span className="font-mono text-[11.5px]">{op.kafka.topicSource}</span></KV> : null}
            </>
          ) : null}
          {op.kind === 'KAFKA_IN' && op.kafka ? (
            <>
              <KV label={op.kafka.topicPattern ? 'Pattern' : 'Topics'}>
                {op.kafka.topicPattern ? (
                  <span className="font-mono text-[11.5px]">{op.kafka.topicPattern}</span>
                ) : (
                  (op.kafka.topics ?? []).map((t) => (
                    <button key={t} type="button" className="mr-2 font-mono text-[11.5px] hover:underline" onClick={() => select(`topic:${t}`)}>
                      {t}
                    </button>
                  ))
                )}
              </KV>
              {op.kafka.groupId ? <KV label="Group"><span className="font-mono text-[11.5px]">{op.kafka.groupId}</span></KV> : null}
              {op.kafka.topicsSource?.length ? <KV label="Config"><span className="font-mono text-[11.5px]">{op.kafka.topicsSource.join(', ')}</span></KV> : null}
            </>
          ) : null}
          {op.schedule ? (
            <>
              <KV label="Schedule"><span className="font-mono text-[11.5px]">{scheduleLabel(op.schedule)}</span></KV>
              {op.schedule.source ? <KV label="Config"><span className="font-mono text-[11.5px]">{op.schedule.source}</span></KV> : null}
            </>
          ) : null}
        </dl>
      </Section>
      {op.params?.length ? (
        <Section title="Parameters">
          <table className="w-full text-[12px]">
            <tbody>
              {op.params.map((p) => (
                <tr key={`${p.in}-${p.name}`} className="border-b border-slate-100 last:border-0 dark:border-slate-800">
                  <td className="py-1 pr-2 font-mono text-slate-800 dark:text-slate-200">{p.name}</td>
                  <td className="py-1 pr-2 text-slate-500">{p.in}</td>
                  <td className="py-1 pr-2 font-mono text-slate-500">{p.type}</td>
                  <td className="py-1 text-right text-[11px]">{p.required ? <span className="font-semibold text-red-600 dark:text-red-400">required</span> : <span className="text-slate-400">optional</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Section>
      ) : null}
      {op.request || op.response || op.payload ? (
        <Section title="Schemas">
          {op.request ? <TypeBlock title="Request body" typeRef={op.request} schemas={schemas} sensitive={sensitiveFor(links, 'REQUEST')} /> : null}
          {op.response ? <TypeBlock title="Response" typeRef={op.response} schemas={schemas} sensitive={sensitiveFor(links, 'RESPONSE')} /> : null}
          {op.payload ? <TypeBlock title="Message" typeRef={op.payload} schemas={schemas} sensitive={sensitiveFor(links, 'PAYLOAD')} /> : null}
        </Section>
      ) : null}
      {op.entry ? (
        <Section title={`Triggers (${op.triggers?.length ?? 0})`} right={op.triggersComplete === false ? <span className="text-[11px] text-amber-700 dark:text-amber-300">incomplete</span> : undefined}>
          {op.triggers?.length ? (
            <div className="-mx-2">
              {op.triggers.map((t) => {
                const target = index.ops.get(t);
                return target ? <OpRow key={t} index={index} op={target} /> : <div key={t} className="px-2 font-mono text-[11px] text-slate-500">{t}</div>;
              })}
            </div>
          ) : (
            <div className="text-[12px] text-slate-500 dark:text-slate-400">
              {op.triggers ? 'Calls and sends nothing further.' : 'No trigger information: a trace follows every outgoing call of the service.'}
            </div>
          )}
        </Section>
      ) : null}
      <Section title={`Links (${links.length})`}>
        {links.length ? (
          <div className="-mx-2">
            {links.map((l) => (
              <LinkRow key={l.id} index={index} link={l} perspective={op.id} />
            ))}
          </div>
        ) : (
          <div className="text-[12px] text-slate-500 dark:text-slate-400">{op.kind === 'REST_IN' ? 'Nobody in the map calls this endpoint.' : 'Not connected to anything in the map.'}</div>
        )}
      </Section>
      {issues.length ? (
        <Section title={`Issues (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Raw">
        <RawJson value={op} />
      </Section>
    </>
  );
}

function EndCard({ index, id, role }: { index: GraphIndex; id?: string; role: string }) {
  const select = useSelect();
  if (!id) return null;
  const op = index.ops.get(id);
  const end = describeEnd(index, id);
  const target = op ? op.id : id;
  return (
    <button type="button" onClick={() => select(target)} className="flex min-w-0 flex-1 flex-col rounded-lg border border-slate-200 p-2.5 text-left hover:bg-slate-50 dark:border-slate-700 dark:hover:bg-slate-800/50">
      <span className="text-[10.5px] font-semibold tracking-wider text-slate-400 uppercase">{role}</span>
      <span className="mt-0.5 truncate text-[13px] font-semibold text-slate-900 dark:text-slate-100">{end.title}</span>
      {end.detail ? <span className="truncate font-mono text-[11px] text-slate-500 dark:text-slate-400" title={end.detail}>{end.detail}</span> : null}
      {op?.description ? <span className="mt-1 line-clamp-2 text-[11.5px] text-slate-600 dark:text-slate-400">{op.description}</span> : null}
    </button>
  );
}

function LinkPanel({ index, link, onClose, onBack }: PanelProps & { link: Link }) {
  const writer = link.writer ? index.ops.get(link.writer) : undefined;
  const reader = link.reader ? index.ops.get(link.reader) : undefined;
  const issues = link.issues.map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const sensitiveNames = [...new Set(link.sensitive.map((f) => lastSegment(f.path)))];
  const schemasOf = (service?: string) => (service ? index.graph.schemas[service] ?? {} : {});
  const sens = (part: Part) => link.sensitive.filter((f) => f.part === part).map((f) => f.path);
  const siblings = link.fromService && link.toService
    ? index.graph.links.filter((l) => l.id !== link.id && l.type === link.type && l.fromService === link.fromService && l.toService === link.toService)
    : [];
  const field = useUrlState().field ?? undefined;
  return (
    <>
      <Header
        icon={link.type === 'REST' ? <ArrowRight className="size-3.5" /> : <Radio className="size-3.5" />}
        kicker={link.type === 'REST' ? 'REST call' : 'Kafka message'}
        title={link.label}
        mono
        subtitle={link.description}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            <StatusBadge status={link.status} />
            <span className="text-[12px] text-slate-500 dark:text-slate-400">{link.audience === 'EXTERNAL' ? 'External' : 'Internal'}</span>
            {link.technical ? <span className="rounded bg-slate-100 px-1.5 text-[11px] text-slate-500 dark:bg-slate-800">technical</span> : null}
            {sensitiveNames.length ? <SensitiveBadge label={`${sensitiveNames.length} sensitive field${sensitiveNames.length > 1 ? 's' : ''}`} /> : null}
          </>
        }
      />
      <div className="flex items-stretch gap-2 px-5 pb-4">
        <EndCard index={index} id={link.from} role={link.type === 'KAFKA' && !link.writer ? 'Topic' : 'From'} />
        <div className="flex items-center text-slate-400"><ArrowRight className="size-4" /></div>
        <EndCard index={index} id={link.to} role="To" />
      </div>
      {link.contract.status === 'MISMATCH' ? (
        <Section title="Contract findings">
          <ContractDiff findings={link.contract.findings} />
        </Section>
      ) : (
        <Section title="Contract">
          <div className="text-[12.5px] text-slate-600 dark:text-slate-400">
            {link.contract.status === 'OK'
              ? 'Both sides agree: every field the reader expects is sent with the same type.'
              : link.contract.status === 'UNKNOWN'
                ? 'One side has no structure (String, Map or Object), so the contract can’t be checked.'
                : link.to.startsWith('svc:')
                  ? 'The target service hasn’t reported yet, so the contract can’t be checked.'
                  : 'Not checked: there is no reader on the other side.'}
          </div>
        </Section>
      )}
      {sensitiveNames.length ? (
        <Section title="Sensitive data carried">
          <div className="flex flex-wrap gap-1.5">
            {link.sensitive.map((f) => (
              <span key={`${f.part}-${f.path}`} className="inline-flex items-center gap-1 rounded bg-violet-50 px-1.5 py-0.5 font-mono text-[11px] text-violet-700 ring-1 ring-violet-200 ring-inset dark:bg-violet-400/10 dark:text-violet-300 dark:ring-violet-400/30">
                <ShieldAlert className="size-3" aria-hidden />
                {f.path}
                <span className="font-sans text-[10px] opacity-70">{f.part.toLowerCase()}</span>
              </span>
            ))}
          </div>
        </Section>
      ) : null}
      <Section title="Schemas">
        {link.type === 'REST' ? (
          <>
            {writer?.request || reader?.request ? (
              <>
                <TypeBlock title="Request · sent" service={writer?.service} typeRef={writer?.request} schemas={schemasOf(writer?.service)} sensitive={sens('REQUEST')} highlight={field} empty="No body" />
                {reader ? <TypeBlock title="Request · expected" service={reader.service} typeRef={reader.request} schemas={schemasOf(reader.service)} highlight={field} empty="No body" /> : null}
              </>
            ) : null}
            {reader?.response ? <TypeBlock title="Response · sent" service={reader.service} typeRef={reader.response} schemas={schemasOf(reader.service)} sensitive={sens('RESPONSE')} highlight={field} /> : null}
            {writer?.response ? <TypeBlock title={reader ? 'Response · expected' : 'Response · expected by caller'} service={writer.service} typeRef={writer.response} schemas={schemasOf(writer.service)} sensitive={reader ? undefined : sens('RESPONSE')} highlight={field} /> : null}
            {!writer?.request && !reader?.request && !reader?.response && !writer?.response ? <div className="text-[12px] text-slate-500">No bodies.</div> : null}
          </>
        ) : (
          <>
            {writer ? <TypeBlock title="Message · sent" service={writer.service} typeRef={writer.payload} schemas={schemasOf(writer.service)} sensitive={sens('PAYLOAD')} highlight={field} /> : null}
            {reader ? <TypeBlock title="Message · expected" service={reader.service} typeRef={reader.payload} schemas={schemasOf(reader.service)} sensitive={writer ? undefined : sens('PAYLOAD')} highlight={field} /> : null}
          </>
        )}
      </Section>
      <Section title="Source">
        <dl>
          {writer ? <KV label="Writer"><span className="font-mono text-[11.5px]">{shortLocation(writer.location ?? writer.handler)}</span></KV> : null}
          {writer?.client?.urlSource ? <KV label="URL config"><span className="font-mono text-[11.5px]">{writer.client.urlSource}</span></KV> : null}
          {writer?.kafka?.topicSource ? <KV label="Topic config"><span className="font-mono text-[11.5px]">{writer.kafka.topicSource}</span></KV> : null}
          {reader ? <KV label="Reader"><span className="font-mono text-[11.5px]">{shortLocation(reader.location ?? reader.handler)}</span></KV> : null}
          {reader?.kafka?.groupId ? <KV label="Group"><span className="font-mono text-[11.5px]">{reader.kafka.groupId}</span></KV> : null}
        </dl>
      </Section>
      {issues.length ? (
        <Section title={`Issues (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      {siblings.length ? (
        <Section title={`Other ${link.type === 'REST' ? 'calls' : 'messages'} between these services`}>
          <div className="-mx-2">
            {siblings.map((l) => (
              <LinkRow key={l.id} index={index} link={l} />
            ))}
          </div>
        </Section>
      ) : null}
      <Section title="Raw">
        <RawJson value={link} />
      </Section>
    </>
  );
}

function TopicPanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const topic = index.topics.get(id)!;
  const { update } = useUrlState();
  const producers = topic.producers.map((p) => index.ops.get(p)).filter((o): o is OperationNode => !!o);
  const consumers = topic.consumers.map((c) => index.ops.get(c)).filter((o): o is OperationNode => !!o);
  const issues = topic.issues.map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const links = topic.links.map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  return (
    <>
      <Header
        icon={<Radio className="size-3.5" />}
        kicker="Kafka topic"
        title={topic.name}
        mono
        subtitle={`${producers.length} producer${producers.length === 1 ? '' : 's'} · ${consumers.length} consumer${consumers.length === 1 ? '' : 's'}`}
        onClose={onClose}
        onBack={onBack}
        extra={
          <Button size="xs" onClick={() => update({ from: id, preset: null, step: null, sel: null, focus: null }, { view: 'process' })}>
            <Workflow className="size-3.5" /> Trace from this topic
          </Button>
        }
      />
      <Section title="Producers">
        {producers.length ? (
          <div className="space-y-2">
            {producers.map((op) => (
              <div key={op.id} className="rounded-lg border border-slate-200 p-2 dark:border-slate-700">
                <OpRow index={index} op={op} showService />
                <div className="px-2 pb-1 text-[11.5px] text-slate-500 dark:text-slate-400">
                  topic resolved by <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka?.resolvedBy}</span>
                  {op.kafka?.topicSource ? <> from <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka.topicSource}</span></> : null}
                  {op.location ? <div className="font-mono text-[11px]">{shortLocation(op.location)}</div> : null}
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="text-[12.5px] text-amber-700 dark:text-amber-300">No known service produces this topic.</div>
        )}
      </Section>
      <Section title="Consumers">
        {consumers.length ? (
          <div className="space-y-2">
            {consumers.map((op) => (
              <div key={op.id} className="rounded-lg border border-slate-200 p-2 dark:border-slate-700">
                <OpRow index={index} op={op} showService />
                <div className="px-2 pb-1 text-[11.5px] text-slate-500 dark:text-slate-400">
                  group <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka?.groupId ?? '—'}</span>
                  {op.kafka?.topicPattern ? <> · via pattern <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka.topicPattern}</span></> : null}
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="text-[12.5px] text-slate-500 dark:text-slate-400">Nobody in the map consumes this topic.</div>
        )}
      </Section>
      <Section title="Payload">
        {producers.map((op) => (
          <TypeBlock key={op.id} title="Sent" service={op.service} typeRef={op.payload} schemas={index.graph.schemas[op.service] ?? {}} sensitive={sensitiveFor(links.filter((l) => l.writer === op.id), 'PAYLOAD')} />
        ))}
        {!producers.length
          ? consumers.map((op) => <TypeBlock key={op.id} title="Expected" service={op.service} typeRef={op.payload} schemas={index.graph.schemas[op.service] ?? {}} />)
          : null}
      </Section>
      {issues.length ? (
        <Section title={`Issues (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Raw">
        <RawJson value={topic} />
      </Section>
    </>
  );
}

function ExternalPanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const external = index.externals.get(id)!;
  const links = external.links.map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  const issues = external.issues.map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const sensitive = [...new Set(links.flatMap((l) => l.sensitive.map((f) => lastSegment(f.path))))];
  return (
    <>
      <Header icon={<Globe className="size-3.5" />} kicker="External system" title={external.name} subtitle={external.url ?? external.host} onClose={onClose} onBack={onBack}
        extra={sensitive.length ? <SensitiveBadge label={`receives ${sensitive.join(', ')}`} /> : undefined} />
      <Section title={`Calls (${links.length})`}>
        <div className="-mx-2">
          {links.map((l) => (
            <LinkRow key={l.id} index={index} link={l} />
          ))}
        </div>
      </Section>
      {issues.length ? (
        <Section title={`Issues (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Raw">
        <RawJson value={external} />
      </Section>
    </>
  );
}

function GhostPanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const ghost = index.ghosts.get(id)!;
  const links = ghost.links.map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  const issues = [...new Set([...ghost.issues, ...links.flatMap((l) => l.issues)])].map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const kicker = ghost.type === 'MISSING_ENDPOINT' ? 'Missing endpoint' : ghost.type === 'UNRESOLVED_TOPIC' ? 'Unresolved topic' : 'Unresolved URL';
  return (
    <>
      <Header icon={<X className="size-3.5 text-red-500" />} kicker={kicker} title={ghost.label} mono subtitle={ghost.detail} onClose={onClose} onBack={onBack} />
      <Section title="Called from">
        <div className="-mx-2">
          {ghost.callers.map((c) => {
            const op = index.ops.get(c);
            return op ? <OpRow key={c} index={index} op={op} showService /> : null;
          })}
        </div>
      </Section>
      {issues.length ? (
        <Section title={`Issues (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
    </>
  );
}

function ChannelsPanel({ index, onClose, onBack }: PanelProps) {
  const ops = index.graph.channels.endpoints.map((e) => index.ops.get(e)).filter((o): o is OperationNode => !!o);
  return (
    <>
      <Header icon={<MonitorSmartphone className="size-3.5" />} kicker="Channels" title={index.graph.channels.name} subtitle="Every endpoint matching ui-path-patterns is called from the web and mobile apps." onClose={onClose} onBack={onBack} />
      <Section title={`UI endpoints (${ops.length})`}>
        <div className="-mx-2">
          {ops.map((op) => (
            <OpRow key={op.id} index={index} op={op} showService />
          ))}
        </div>
      </Section>
    </>
  );
}

function SchemaPanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const [, service, ...rest] = id.split(':');
  const name = rest.join(':');
  const schemas = index.graph.schemas[service] ?? {};
  const users = index.graph.operations.filter(
    (o) => o.service === service && [o.request, o.response, o.payload].some((t) => t?.schema === name),
  );
  return (
    <>
      <Header icon={<Braces className="size-3.5" />} kicker={`Schema · ${service}`} title={name} mono onClose={onClose} onBack={onBack} />
      <Section title="Fields">
        <SchemaTree schemas={schemas} schema={{ $ref: `#/components/schemas/${name}` }} />
      </Section>
      <Section title={`Used by (${users.length})`}>
        <div className="-mx-2">
          {users.map((op) => (
            <OpRow key={op.id} index={index} op={op} />
          ))}
        </div>
      </Section>
    </>
  );
}

function FieldPanel({ index, name, onClose, onBack }: PanelProps & { name: string }) {
  const links = (index.fieldLinks.get(name) ?? []).map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  const { update, field } = useUrlState();
  const sensitive = links.some((l) => l.sensitive.some((f) => lastSegment(f.path) === name));
  return (
    <>
      <Header
        icon={<Fingerprint className="size-3.5" />}
        kicker="Field"
        title={name}
        mono
        subtitle={`Carried by ${links.length} link${links.length === 1 ? '' : 's'}`}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            {sensitive ? <SensitiveBadge /> : null}
            {field !== name ? (
              <Button size="xs" onClick={() => update({ field: name })}>
                Show lineage on the map
              </Button>
            ) : null}
          </>
        }
      />
      <Section title="Where it travels">
        <div className="-mx-2">
          {links.map((l) => (
            <div key={l.id}>
              <LinkRow index={index} link={l} />
              <div className="-mt-1 mb-1 flex flex-wrap gap-1 px-2">
                {l.fields
                  .filter((f) => lastSegment(f.path) === name)
                  .map((f) => (
                    <span key={`${f.part}-${f.path}`} className="font-mono text-[10.5px] text-slate-500 dark:text-slate-400">
                      {f.part.toLowerCase()}: {f.path}
                    </span>
                  ))}
              </div>
            </div>
          ))}
        </div>
      </Section>
    </>
  );
}

