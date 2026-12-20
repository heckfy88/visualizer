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
import { plural, scheduleLabel, shortLocation, timeAgo } from '../../lib/format';
import { lastSegment, type GraphIndex } from '../../lib/graphIndex';
import type { SchemaMap } from '../../lib/schema';
import { useNow } from '../../state/data';
import { useSelect } from '../../state/selection';
import { useUrlState } from '../../state/url';
import { describeEnd } from '../table/TableView';
import { Button, cx, IconButton, KIND_LABEL, KindBadge, PARAM_IN_LABEL, PART_LABEL, RESOLVED_BY_LABEL, SensitiveBadge, StatusBadge, TeamDot } from '../common/ui';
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
              <ArrowLeft className="size-3.5" /> Проблемы
            </button>
          ) : null}
          {icon}
          {kicker}
        </div>
        <IconButton label="Закрыть (Esc)" onClick={onClose} className="-mr-2 size-7">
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
          <span className="text-[13px] font-medium text-slate-700 dark:text-slate-200">Нет на карте</span>
          <IconButton label="Закрыть" onClick={onClose}>
            <X className="size-4" />
          </IconButton>
        </div>
        <p className="mt-2 text-[12.5px] text-slate-500 dark:text-slate-400">
          <span className="font-mono break-all">{id}</span> нет в текущем графе. Возможно, его переименовали или сервис перестал отвечать.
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
    ['Эндпоинты для UI', ops.filter((o) => o.kind === 'REST_IN' && o.audience === 'UI')],
    ['Внутренние эндпоинты', ops.filter((o) => o.kind === 'REST_IN' && o.audience !== 'UI')],
    ['Вызовы', ops.filter((o) => o.kind === 'REST_OUT')],
    ['Пишет в топики', ops.filter((o) => o.kind === 'KAFKA_OUT')],
    ['Читает топики', ops.filter((o) => o.kind === 'KAFKA_IN')],
    ['По расписанию', ops.filter((o) => o.kind === 'SCHEDULED')],
  ];
  const issues = index.serviceIssues(service.name);
  const pct = service.coverage.total ? Math.round((service.coverage.described / service.coverage.total) * 100) : 100;
  const statusLine =
    service.status === 'UP' ? (
      <span className="inline-flex items-center gap-1.5 text-slate-600 dark:text-slate-300">
        <span className="size-2 rounded-full bg-emerald-500" aria-hidden /> Доступен · обновлено {timeAgo(service.lastSeen, now)}
      </span>
    ) : service.status === 'STALE' ? (
      <span className="inline-flex items-center gap-1.5 text-amber-700 dark:text-amber-300">
        <Clock className="size-3.5" aria-hidden /> Перестал отвечать {timeAgo(service.staleSince, now)} — показаны данные, полученные {timeAgo(service.lastSeen, now)}
      </span>
    ) : (
      <span className="inline-flex items-center gap-1.5 text-slate-500 dark:text-slate-400">
        <span className="size-2 rounded-full border border-dashed border-slate-400" aria-hidden /> Ожидание данных
      </span>
    );
  return (
    <>
      <Header
        icon={<Server className="size-3.5" />}
        kicker={service.hub ? 'Общий сервис' : 'Сервис'}
        title={service.name}
        subtitle={service.description}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            <span className="inline-flex items-center gap-1.5 text-[12px] text-slate-600 dark:text-slate-300">
              <TeamDot color={index.teamColor(service.team)} />
              {service.team ?? 'Без команды'}
            </span>
            {service.swaggerUrl ? (
              <a
                href={service.swaggerUrl}
                target="_blank"
                rel="noreferrer"
                className="inline-flex items-center gap-1 rounded-md border border-slate-200 px-2 py-0.5 text-[12px] font-medium text-slate-700 hover:bg-slate-50 dark:border-slate-700 dark:text-slate-200 dark:hover:bg-slate-800"
              >
                Открыть Swagger UI <ExternalLink className="size-3" aria-hidden />
              </a>
            ) : null}
          </>
        }
      />
      <Section title="Статус">
        <div className="text-[12.5px]">{statusLine}</div>
        {service.lastError && service.status !== 'UP' ? <div className="mt-1 font-mono text-[11px] text-slate-500 dark:text-slate-400">{service.lastError}</div> : null}
        {service.reportedName ? (
          <div className="mt-1 text-[12px] text-slate-500 dark:text-slate-400">
            Представляется как <span className="font-mono">{service.reportedName}</span>
          </div>
        ) : null}
        {service.hub ? (
          <div className="mt-1.5 text-[12px] text-slate-600 dark:text-slate-400">
            Его вызывают {plural(service.callers.length, 'сервис', 'сервиса', 'сервисов')} ({service.callers.join(', ')}), а сам он никого не вызывает, поэтому на карте его можно свернуть в плашки.
          </div>
        ) : null}
      </Section>
      <Section title="Количество">
        <div className="grid grid-cols-5 gap-2 text-center">
          {(
            [
              ['REST вх.', service.counts.restIn],
              ['REST исх.', service.counts.restOut],
              ['Kafka вх.', service.counts.kafkaIn],
              ['Kafka исх.', service.counts.kafkaOut],
              ['Задачи', service.counts.scheduled],
            ] as const
          ).map(([label, value]) => (
            <div key={label} className="rounded-lg bg-slate-50 py-2 dark:bg-slate-800/50">
              <div className="text-[15px] font-semibold text-slate-900 tabular-nums dark:text-white">{value}</div>
              <div className="text-[10.5px] text-slate-500 dark:text-slate-400">{label}</div>
            </div>
          ))}
        </div>
      </Section>
      <Section title="Покрытие описаниями" right={<span className="text-[12px] text-slate-500 tabular-nums">{service.coverage.described}/{service.coverage.total}</span>}>
        <div className="h-1.5 overflow-hidden rounded-full bg-slate-100 dark:bg-slate-800">
          <div className="h-full rounded-full bg-blue-500" style={{ width: `${pct}%` }} />
        </div>
        {service.coverage.undescribed.length ? (
          <div className="mt-2">
            <div className="mb-1 text-[12px] text-slate-500 dark:text-slate-400">Без описания:</div>
            {service.coverage.undescribed.map((opId) => {
              const op = index.ops.get(opId);
              return op ? <OpRow key={opId} index={index} op={op} /> : null;
            })}
          </div>
        ) : (
          <div className="mt-2 text-[12px] text-slate-500 dark:text-slate-400">У всех операций есть описание.</div>
        )}
      </Section>
      <Section title={`Проблемы (${issues.length})`}>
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
      <Section title="Источник">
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
      <Workflow className="size-3.5" /> Проследить отсюда
    </Button>
  ) : null;
  return (
    <>
      <Header
        icon={<KindBadge kind={op.kind} method={op.http?.method} />}
        kicker={`${KIND_LABEL[op.kind]}${op.audience === 'UI' ? ' · для UI' : op.kind === 'REST_IN' ? ' · внутренний' : ''}${op.technical ? ' · служебная операция' : ''}`}
        title={op.kind === 'REST_IN' ? `${op.http?.method} ${op.http?.path}` : op.kind === 'REST_OUT' ? `${op.http?.method} ${op.callPath ?? op.http?.path}` : op.label}
        mono
        subtitle={op.description ?? <span className="italic">Без описания</span>}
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
      <Section title="Источник">
        <dl>
          {op.location || op.handler ? <KV label="Код"><span className="font-mono text-[11.5px]">{shortLocation(op.location ?? op.handler)}</span></KV> : null}
          {op.client ? (
            <>
              <KV label="Feign-клиент">
                <span className="font-mono text-[11.5px]">{op.client.name}</span>
                {op.client.contextId ? <span className="text-slate-500"> (contextId {op.client.contextId})</span> : null}
              </KV>
              <KV label="URL">
                {op.client.url ? <span className="font-mono text-[11.5px]">{op.client.url}</span> : <span className="text-slate-500">нет — по имени (балансировщик нагрузки)</span>}
                {op.client.urlSource ? <div className="font-mono text-[11px] text-slate-500 dark:text-slate-400">{op.client.urlSource}</div> : null}
              </KV>
              {op.client.path ? <KV label="Путь клиента"><span className="font-mono text-[11.5px]">{op.client.path}</span></KV> : null}
              {op.callUrl ? <KV label="Вызывает"><span className="font-mono text-[11.5px] break-all">{op.callUrl}</span></KV> : null}
            </>
          ) : null}
          {op.kafka?.topic || op.kafka?.resolvedBy ? (
            <>
              <KV label="Топик">
                {op.kafka.topic ? (
                  <button type="button" className="font-mono text-[11.5px] hover:underline" onClick={() => select(`topic:${op.kafka!.topic}`)}>
                    {op.kafka.topic}
                  </button>
                ) : (
                  <span className="font-medium text-red-700 dark:text-red-300">не определён</span>
                )}
              </KV>
              <KV label="Как определён">{op.kafka.resolvedBy ? <span title={op.kafka.resolvedBy}>{RESOLVED_BY_LABEL[op.kafka.resolvedBy] ?? op.kafka.resolvedBy}</span> : null}</KV>
              {op.kafka.topicSource ? <KV label="Настройка"><span className="font-mono text-[11.5px]">{op.kafka.topicSource}</span></KV> : null}
            </>
          ) : null}
          {op.kind === 'KAFKA_IN' && op.kafka ? (
            <>
              <KV label={op.kafka.topicPattern ? 'Шаблон' : 'Топики'}>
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
              {op.kafka.groupId ? <KV label="Группа"><span className="font-mono text-[11.5px]">{op.kafka.groupId}</span></KV> : null}
              {op.kafka.topicsSource?.length ? <KV label="Настройка"><span className="font-mono text-[11.5px]">{op.kafka.topicsSource.join(', ')}</span></KV> : null}
            </>
          ) : null}
          {op.schedule ? (
            <>
              <KV label="Расписание"><span className="font-mono text-[11.5px]">{scheduleLabel(op.schedule)}</span></KV>
              {op.schedule.source ? <KV label="Настройка"><span className="font-mono text-[11.5px]">{op.schedule.source}</span></KV> : null}
            </>
          ) : null}
        </dl>
      </Section>
      {op.params?.length ? (
        <Section title="Параметры">
          <table className="w-full text-[12px]">
            <tbody>
              {op.params.map((p) => (
                <tr key={`${p.in}-${p.name}`} className="border-b border-slate-100 last:border-0 dark:border-slate-800">
                  <td className="py-1 pr-2 font-mono text-slate-800 dark:text-slate-200">{p.name}</td>
                  <td className="py-1 pr-2 text-slate-500">{PARAM_IN_LABEL[p.in] ?? p.in}</td>
                  <td className="py-1 pr-2 font-mono text-slate-500">{p.type}</td>
                  <td className="py-1 text-right text-[11px]">{p.required ? <span className="font-semibold text-red-600 dark:text-red-400">обязательный</span> : <span className="text-slate-400">необязательный</span>}</td>
                </tr>
              ))}
            </tbody>
          </table>
        </Section>
      ) : null}
      {op.request || op.response || op.payload ? (
        <Section title="Схемы">
          {op.request ? <TypeBlock title="Тело запроса" typeRef={op.request} schemas={schemas} sensitive={sensitiveFor(links, 'REQUEST')} /> : null}
          {op.response ? <TypeBlock title="Ответ" typeRef={op.response} schemas={schemas} sensitive={sensitiveFor(links, 'RESPONSE')} /> : null}
          {op.payload ? <TypeBlock title="Сообщение" typeRef={op.payload} schemas={schemas} sensitive={sensitiveFor(links, 'PAYLOAD')} /> : null}
        </Section>
      ) : null}
      {op.entry ? (
        <Section title={`Запускает (${op.triggers?.length ?? 0})`} right={op.triggersComplete === false ? <span className="text-[11px] text-amber-700 dark:text-amber-300">неполный список</span> : undefined}>
          {op.triggers?.length ? (
            <div className="-mx-2">
              {op.triggers.map((t) => {
                const target = index.ops.get(t);
                return target ? <OpRow key={t} index={index} op={target} /> : <div key={t} className="px-2 font-mono text-[11px] text-slate-500">{t}</div>;
              })}
            </div>
          ) : (
            <div className="text-[12px] text-slate-500 dark:text-slate-400">
              {op.triggers ? 'Дальше ничего не вызывает и не отправляет.' : 'Нет данных о вызовах: трассировка пойдёт по всем исходящим вызовам сервиса.'}
            </div>
          )}
        </Section>
      ) : null}
      <Section title={`Связи (${links.length})`}>
        {links.length ? (
          <div className="-mx-2">
            {links.map((l) => (
              <LinkRow key={l.id} index={index} link={l} perspective={op.id} />
            ))}
          </div>
        ) : (
          <div className="text-[12px] text-slate-500 dark:text-slate-400">{op.kind === 'REST_IN' ? 'Никто на карте не вызывает этот эндпоинт.' : 'Ни с чем на карте не связано.'}</div>
        )}
      </Section>
      {issues.length ? (
        <Section title={`Проблемы (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Исходные данные">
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
        kicker={link.type === 'REST' ? 'REST-вызов' : 'Сообщение Kafka'}
        title={link.label}
        mono
        subtitle={link.description}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            <StatusBadge status={link.status} />
            <span className="text-[12px] text-slate-500 dark:text-slate-400">{link.audience === 'EXTERNAL' ? 'Внешняя связь' : 'Внутренняя связь'}</span>
            {link.technical ? <span className="rounded bg-slate-100 px-1.5 text-[11px] text-slate-500 dark:bg-slate-800">служебная</span> : null}
            {sensitiveNames.length ? <SensitiveBadge label={plural(sensitiveNames.length, 'чувствительное поле', 'чувствительных поля', 'чувствительных полей')} /> : null}
          </>
        }
      />
      <div className="flex items-stretch gap-2 px-5 pb-4">
        <EndCard index={index} id={link.from} role={link.type === 'KAFKA' && !link.writer ? 'Топик' : 'Откуда'} />
        <div className="flex items-center text-slate-400"><ArrowRight className="size-4" /></div>
        <EndCard index={index} id={link.to} role="Куда" />
      </div>
      {link.contract.status === 'MISMATCH' ? (
        <Section title="Расхождения контракта">
          <ContractDiff findings={link.contract.findings} />
        </Section>
      ) : (
        <Section title="Контракт">
          <div className="text-[12.5px] text-slate-600 dark:text-slate-400">
            {link.contract.status === 'OK'
              ? 'Стороны согласованы: все поля, которые ждёт получатель, передаются с тем же типом.'
              : link.contract.status === 'UNKNOWN'
                ? 'У одной из сторон нет структуры (String, Map или Object), поэтому контракт не проверить.'
                : link.to.startsWith('svc:')
                  ? 'Целевой сервис ещё не прислал данные, поэтому контракт не проверить.'
                  : 'Не проверялся: на другой стороне нет получателя.'}
          </div>
        </Section>
      )}
      {sensitiveNames.length ? (
        <Section title="Передаваемые чувствительные данные">
          <div className="flex flex-wrap gap-1.5">
            {link.sensitive.map((f) => (
              <span key={`${f.part}-${f.path}`} className="inline-flex items-center gap-1 rounded bg-violet-50 px-1.5 py-0.5 font-mono text-[11px] text-violet-700 ring-1 ring-violet-200 ring-inset dark:bg-violet-400/10 dark:text-violet-300 dark:ring-violet-400/30">
                <ShieldAlert className="size-3" aria-hidden />
                {f.path}
                <span className="font-sans text-[10px] opacity-70">{PART_LABEL[f.part]}</span>
              </span>
            ))}
          </div>
        </Section>
      ) : null}
      <Section title="Схемы">
        {link.type === 'REST' ? (
          <>
            {writer?.request || reader?.request ? (
              <>
                <TypeBlock title="Запрос · отправляется" service={writer?.service} typeRef={writer?.request} schemas={schemasOf(writer?.service)} sensitive={sens('REQUEST')} highlight={field} empty="Без тела" />
                {reader ? <TypeBlock title="Запрос · ожидается" service={reader.service} typeRef={reader.request} schemas={schemasOf(reader.service)} highlight={field} empty="Без тела" /> : null}
              </>
            ) : null}
            {reader?.response ? <TypeBlock title="Ответ · отправляется" service={reader.service} typeRef={reader.response} schemas={schemasOf(reader.service)} sensitive={sens('RESPONSE')} highlight={field} /> : null}
            {writer?.response ? <TypeBlock title={reader ? 'Ответ · ожидается' : 'Ответ · ожидает вызывающий'} service={writer.service} typeRef={writer.response} schemas={schemasOf(writer.service)} sensitive={reader ? undefined : sens('RESPONSE')} highlight={field} /> : null}
            {!writer?.request && !reader?.request && !reader?.response && !writer?.response ? <div className="text-[12px] text-slate-500">Без тела запроса и ответа.</div> : null}
          </>
        ) : (
          <>
            {writer ? <TypeBlock title="Сообщение · отправляется" service={writer.service} typeRef={writer.payload} schemas={schemasOf(writer.service)} sensitive={sens('PAYLOAD')} highlight={field} /> : null}
            {reader ? <TypeBlock title="Сообщение · ожидается" service={reader.service} typeRef={reader.payload} schemas={schemasOf(reader.service)} sensitive={writer ? undefined : sens('PAYLOAD')} highlight={field} /> : null}
          </>
        )}
      </Section>
      <Section title="Источник">
        <dl>
          {writer ? <KV label="Отправитель"><span className="font-mono text-[11.5px]">{shortLocation(writer.location ?? writer.handler)}</span></KV> : null}
          {writer?.client?.urlSource ? <KV label="Настройка URL"><span className="font-mono text-[11.5px]">{writer.client.urlSource}</span></KV> : null}
          {writer?.kafka?.topicSource ? <KV label="Настройка топика"><span className="font-mono text-[11.5px]">{writer.kafka.topicSource}</span></KV> : null}
          {reader ? <KV label="Получатель"><span className="font-mono text-[11.5px]">{shortLocation(reader.location ?? reader.handler)}</span></KV> : null}
          {reader?.kafka?.groupId ? <KV label="Группа"><span className="font-mono text-[11.5px]">{reader.kafka.groupId}</span></KV> : null}
        </dl>
      </Section>
      {issues.length ? (
        <Section title={`Проблемы (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      {siblings.length ? (
        <Section title={`Другие ${link.type === 'REST' ? 'вызовы' : 'сообщения'} между этими сервисами`}>
          <div className="-mx-2">
            {siblings.map((l) => (
              <LinkRow key={l.id} index={index} link={l} />
            ))}
          </div>
        </Section>
      ) : null}
      <Section title="Исходные данные">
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
        kicker="Топик Kafka"
        title={topic.name}
        mono
        subtitle={`пишут: ${producers.length} · читают: ${consumers.length}`}
        onClose={onClose}
        onBack={onBack}
        extra={
          <Button size="xs" onClick={() => update({ from: id, preset: null, step: null, sel: null, focus: null }, { view: 'process' })}>
            <Workflow className="size-3.5" /> Проследить от этого топика
          </Button>
        }
      />
      <Section title="Кто пишет">
        {producers.length ? (
          <div className="space-y-2">
            {producers.map((op) => (
              <div key={op.id} className="rounded-lg border border-slate-200 p-2 dark:border-slate-700">
                <OpRow index={index} op={op} showService />
                <div className="px-2 pb-1 text-[11.5px] text-slate-500 dark:text-slate-400">
                  источник топика:{' '}
                  <span className="text-slate-700 dark:text-slate-300" title={op.kafka?.resolvedBy}>
                    {op.kafka?.resolvedBy ? RESOLVED_BY_LABEL[op.kafka.resolvedBy] ?? op.kafka.resolvedBy : '—'}
                  </span>
                  {op.kafka?.topicSource ? <> · <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka.topicSource}</span></> : null}
                  {op.location ? <div className="font-mono text-[11px]">{shortLocation(op.location)}</div> : null}
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="text-[12.5px] text-amber-700 dark:text-amber-300">Ни один известный сервис не пишет в этот топик.</div>
        )}
      </Section>
      <Section title="Кто читает">
        {consumers.length ? (
          <div className="space-y-2">
            {consumers.map((op) => (
              <div key={op.id} className="rounded-lg border border-slate-200 p-2 dark:border-slate-700">
                <OpRow index={index} op={op} showService />
                <div className="px-2 pb-1 text-[11.5px] text-slate-500 dark:text-slate-400">
                  группа <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka?.groupId ?? '—'}</span>
                  {op.kafka?.topicPattern ? <> · по шаблону <span className="font-mono text-slate-700 dark:text-slate-300">{op.kafka.topicPattern}</span></> : null}
                </div>
              </div>
            ))}
          </div>
        ) : (
          <div className="text-[12.5px] text-slate-500 dark:text-slate-400">Никто на карте не читает этот топик.</div>
        )}
      </Section>
      <Section title="Сообщение">
        {producers.map((op) => (
          <TypeBlock key={op.id} title="Отправляется" service={op.service} typeRef={op.payload} schemas={index.graph.schemas[op.service] ?? {}} sensitive={sensitiveFor(links.filter((l) => l.writer === op.id), 'PAYLOAD')} />
        ))}
        {!producers.length
          ? consumers.map((op) => <TypeBlock key={op.id} title="Ожидается" service={op.service} typeRef={op.payload} schemas={index.graph.schemas[op.service] ?? {}} />)
          : null}
      </Section>
      {issues.length ? (
        <Section title={`Проблемы (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Исходные данные">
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
      <Header icon={<Globe className="size-3.5" />} kicker="Внешняя система" title={external.name} subtitle={external.url ?? external.host} onClose={onClose} onBack={onBack}
        extra={sensitive.length ? <SensitiveBadge label={`получает ${sensitive.join(', ')}`} /> : undefined} />
      <Section title={`Вызовы (${links.length})`}>
        <div className="-mx-2">
          {links.map((l) => (
            <LinkRow key={l.id} index={index} link={l} />
          ))}
        </div>
      </Section>
      {issues.length ? (
        <Section title={`Проблемы (${issues.length})`}>
          <IssueList issues={issues} />
        </Section>
      ) : null}
      <Section title="Исходные данные">
        <RawJson value={external} />
      </Section>
    </>
  );
}

function GhostPanel({ index, id, onClose, onBack }: PanelProps & { id: string }) {
  const ghost = index.ghosts.get(id)!;
  const links = ghost.links.map((l) => index.links.get(l)).filter((l): l is Link => !!l);
  const issues = [...new Set([...ghost.issues, ...links.flatMap((l) => l.issues)])].map((i) => index.issues.get(i)).filter((i): i is Issue => !!i);
  const kicker = ghost.type === 'MISSING_ENDPOINT' ? 'Нет такого эндпоинта' : ghost.type === 'UNRESOLVED_TOPIC' ? 'Топик не определён' : 'URL не определён';
  return (
    <>
      <Header icon={<X className="size-3.5 text-red-500" />} kicker={kicker} title={ghost.label} mono subtitle={ghost.detail} onClose={onClose} onBack={onBack} />
      <Section title="Откуда вызывается">
        <div className="-mx-2">
          {ghost.callers.map((c) => {
            const op = index.ops.get(c);
            return op ? <OpRow key={c} index={index} op={op} showService /> : null;
          })}
        </div>
      </Section>
      {issues.length ? (
        <Section title={`Проблемы (${issues.length})`}>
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
      <Header icon={<MonitorSmartphone className="size-3.5" />} kicker="Каналы" title={index.graph.channels.name} subtitle="Все эндпоинты, подходящие под ui-path-patterns, вызываются из веб- и мобильного приложения." onClose={onClose} onBack={onBack} />
      <Section title={`Эндпоинты для UI (${ops.length})`}>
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
      <Header icon={<Braces className="size-3.5" />} kicker={`Схема · ${service}`} title={name} mono onClose={onClose} onBack={onBack} />
      <Section title="Поля">
        <SchemaTree schemas={schemas} schema={{ $ref: `#/components/schemas/${name}` }} />
      </Section>
      <Section title={`Где используется (${users.length})`}>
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
        kicker="Поле"
        title={name}
        mono
        subtitle={`Передаётся по ${plural(links.length, 'связи', 'связям', 'связям')}`}
        onClose={onClose}
        onBack={onBack}
        extra={
          <>
            {sensitive ? <SensitiveBadge /> : null}
            {field !== name ? (
              <Button size="xs" onClick={() => update({ field: name })}>
                Показать путь данных на карте
              </Button>
            ) : null}
          </>
        }
      />
      <Section title="Где передаётся">
        <div className="-mx-2">
          {links.map((l) => (
            <div key={l.id}>
              <LinkRow index={index} link={l} />
              <div className="-mt-1 mb-1 flex flex-wrap gap-1 px-2">
                {l.fields
                  .filter((f) => lastSegment(f.path) === name)
                  .map((f) => (
                    <span key={`${f.part}-${f.path}`} className="font-mono text-[10.5px] text-slate-500 dark:text-slate-400">
                      {PART_LABEL[f.part]}: {f.path}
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

