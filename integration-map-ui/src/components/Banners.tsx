import { CircleAlert, LoaderCircle, WifiOff } from 'lucide-react';
import { pluralWord, timeAgo } from '../lib/format';
import { useData, useNow } from '../state/data';
import { useSelect } from '../state/selection';
import { Button } from './common/ui';

/** Honest states: server unreachable, services not reporting yet. */
export function Banners() {
  const { graph, error, fetchedAt, reload, failedAt } = useData();
  const now = useNow(5000);
  const select = useSelect();
  if (error && graph) {
    return (
      <div className="flex shrink-0 items-center gap-2 border-b border-red-200 bg-red-50 px-4 py-2 text-[12.5px] text-red-800 dark:border-red-400/30 dark:bg-red-950/40 dark:text-red-200" role="alert">
        <WifiOff className="size-4 shrink-0" aria-hidden />
        <span>
          Сервер карты интеграций недоступен{error && !error.startsWith('Сервер карты интеграций недоступен') ? ` (${error})` : ''}. Показаны данные,
          полученные {timeAgo(fetchedAt, now)}; повтор каждые 30 с{failedAt ? `, последняя попытка ${timeAgo(failedAt, now)}` : ''}.
        </span>
        <Button size="xs" variant="secondary" className="ml-auto" onClick={() => void reload()}>
          Повторить сейчас
        </Button>
      </div>
    );
  }
  if (!graph) return null;
  const waiting = graph.services.filter((s) => s.status !== 'UP');
  if (!waiting.length) return null;
  const stale = waiting.filter((s) => s.status === 'STALE');
  const noData = waiting.filter((s) => s.status === 'NO_DATA');
  const snapshot = graph.mode === 'SNAPSHOT';
  return (
    <div className="flex shrink-0 flex-wrap items-center gap-x-2 gap-y-1 border-b border-amber-200 bg-amber-50 px-4 py-2 text-[12.5px] text-amber-900 dark:border-amber-400/25 dark:bg-amber-950/30 dark:text-amber-100" role="status">
      {noData.length && !snapshot ? <LoaderCircle className="size-4 shrink-0 animate-spin" aria-hidden /> : <CircleAlert className="size-4 shrink-0" aria-hidden />}
      <span className="font-medium">
        {snapshot ? 'В снимке' : 'Отвечают'} {graph.stats.servicesUp} из {graph.stats.servicesConfigured}{' '}
        {pluralWord(graph.stats.servicesConfigured, 'сервиса', 'сервисов', 'сервисов')}
      </span>
      {noData.length ? (
        <span>
          {snapshot ? '— нет в снимке:' : '— ждём данные от:'}{' '}
          {noData.map((s, i) => (
            <span key={s.id}>
              {i ? ', ' : ''}
              <button type="button" className="font-mono underline decoration-amber-400 underline-offset-2" onClick={() => select(s.id)}>
                {s.name}
              </button>
            </span>
          ))}
        </span>
      ) : null}
      {stale.length ? (
        <span>
          {noData.length ? ' · ' : '— '}недоступны, показаны последние данные:{' '}
          {stale.map((s, i) => (
            <span key={s.id}>
              {i ? ', ' : ''}
              <button type="button" className="font-mono underline decoration-amber-400 underline-offset-2" onClick={() => select(s.id)}>
                {s.name}
              </button>{' '}
              <span className="opacity-75">(последний ответ {timeAgo(s.lastSeen, now)})</span>
            </span>
          ))}
        </span>
      ) : null}
    </div>
  );
}
