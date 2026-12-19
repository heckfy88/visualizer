import { useCallback, useMemo } from 'react';
import { navigate, useLocationKey, viewFromPath, type View } from '../lib/router';

export interface Filters {
  hiddenTeams: Set<string>;
  rest: boolean;
  kafka: boolean;
  ui: boolean;
  internal: boolean;
  external: boolean;
  technical: boolean;
  fold: boolean;
  issuesOnly: boolean;
  sensitive: boolean;
}

export const DEFAULT_FILTERS: Filters = {
  hiddenTeams: new Set(),
  rest: true,
  kafka: true,
  ui: true,
  internal: true,
  external: true,
  technical: false,
  fold: true,
  issuesOnly: false,
  sensitive: false,
};

export interface UrlState {
  view: View;
  params: URLSearchParams;
  filters: Filters;
  /** Selected thing: node, operation, link, topic, schema:<svc>:<name>, field:<name>. */
  sel: string | null;
  /** Map focus (a node id) and its radius in hops. */
  focus: string | null;
  hops: 1 | 2;
  /** Field lineage. */
  field: string | null;
  preset: string | null;
  from: string | null;
  step: number;
  issuesOpen: boolean;
  tab: string | null;
}

function readList(value: string | null): string[] {
  return value ? value.split(',').map((s) => s.trim()).filter(Boolean) : [];
}

export function readFilters(p: URLSearchParams): Filters {
  const hiddenTypes = new Set(readList(p.get('hideTypes')));
  const hiddenAudience = new Set(readList(p.get('hideAud')));
  return {
    hiddenTeams: new Set(readList(p.get('hideTeams'))),
    rest: !hiddenTypes.has('rest'),
    kafka: !hiddenTypes.has('kafka'),
    ui: !hiddenAudience.has('ui'),
    internal: !hiddenAudience.has('internal'),
    external: !hiddenAudience.has('external'),
    technical: p.get('tech') === '1',
    fold: p.get('fold') !== '0',
    issuesOnly: p.get('issuesOnly') === '1',
    sensitive: p.get('sensitive') === '1',
  };
}

export function filterParams(f: Filters): Record<string, string | null> {
  const hiddenTypes = [!f.rest && 'rest', !f.kafka && 'kafka'].filter(Boolean) as string[];
  const hiddenAudience = [!f.ui && 'ui', !f.internal && 'internal', !f.external && 'external'].filter(Boolean) as string[];
  return {
    hideTeams: f.hiddenTeams.size ? [...f.hiddenTeams].sort().join(',') : null,
    hideTypes: hiddenTypes.length ? hiddenTypes.join(',') : null,
    hideAud: hiddenAudience.length ? hiddenAudience.join(',') : null,
    tech: f.technical ? '1' : null,
    fold: f.fold ? null : '0',
    issuesOnly: f.issuesOnly ? '1' : null,
    sensitive: f.sensitive ? '1' : null,
  };
}

export function filtersAreDefault(f: Filters): boolean {
  return Object.values(filterParams(f)).every((v) => v === null);
}

export type UrlUpdate = Record<string, string | number | boolean | null | undefined>;

export function buildUrl(view: View, current: URLSearchParams, updates: UrlUpdate): string {
  const next = new URLSearchParams(current);
  for (const [key, value] of Object.entries(updates)) {
    if (value === null || value === undefined || value === false || value === '') next.delete(key);
    else next.set(key, value === true ? '1' : String(value));
  }
  const query = next.toString().replace(/%2C/gi, ',').replace(/%3A/gi, ':').replace(/%7C/gi, '|');
  return `/${view}${query ? `?${query}` : ''}`;
}

export function useUrlState() {
  const key = useLocationKey();
  const state = useMemo<UrlState>(() => {
    const url = new URL(key, window.location.origin);
    const params = url.searchParams;
    const stepRaw = Number(params.get('step') ?? '0');
    return {
      view: viewFromPath(url.pathname),
      params,
      filters: readFilters(params),
      sel: params.get('sel'),
      focus: params.get('focus'),
      hops: params.get('hops') === '2' ? 2 : 1,
      field: params.get('field'),
      preset: params.get('preset'),
      from: params.get('from'),
      step: Number.isFinite(stepRaw) && stepRaw > 0 ? Math.floor(stepRaw) : 0,
      issuesOpen: params.get('issues') === '1',
      tab: params.get('tab'),
    };
  }, [key]);

  const update = useCallback(
    (updates: UrlUpdate, options: { replace?: boolean; view?: View } = {}) => {
      const url = new URL(window.location.href);
      const view = options.view ?? viewFromPath(url.pathname);
      navigate(buildUrl(view, url.searchParams, updates), options.replace ?? false);
    },
    [],
  );

  const setFilters = useCallback(
    (filters: Filters) => {
      update(filterParams(filters), { replace: true });
    },
    [update],
  );

  return { ...state, update, setFilters };
}
