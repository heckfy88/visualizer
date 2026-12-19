import { createContext, useCallback, useContext, useEffect, useMemo, useRef, useState, type ReactNode } from 'react';
import { fetchGraph, fetchTrace, refreshNow } from '../api/client';
import type { GraphResponse, TraceResponse } from '../api/types';
import { buildIndex, type GraphIndex } from '../lib/graphIndex';

const POLL_MS = 30_000;

interface DataState {
  graph?: GraphResponse;
  index?: GraphIndex;
  /** Set when the last fetch failed; data from before the failure is kept. */
  error?: string;
  loading: boolean;
  refreshing: boolean;
  fetchedAt?: number;
  failedAt?: number;
  refresh: () => Promise<void>;
  reload: () => Promise<void>;
}

const DataContext = createContext<DataState | null>(null);

export function DataProvider({ children }: { children: ReactNode }) {
  const [graph, setGraph] = useState<GraphResponse>();
  const [error, setError] = useState<string>();
  const [loading, setLoading] = useState(true);
  const [refreshing, setRefreshing] = useState(false);
  const [fetchedAt, setFetchedAt] = useState<number>();
  const [failedAt, setFailedAt] = useState<number>();
  const inFlight = useRef(false);

  const reload = useCallback(async () => {
    if (inFlight.current) return;
    inFlight.current = true;
    try {
      const next = await fetchGraph();
      setGraph(next);
      setError(undefined);
      setFailedAt(undefined);
      setFetchedAt(Date.now());
    } catch (e) {
      setError(e instanceof Error ? e.message : String(e));
      setFailedAt(Date.now());
    } finally {
      inFlight.current = false;
      setLoading(false);
    }
  }, []);

  const refresh = useCallback(async () => {
    setRefreshing(true);
    try {
      await refreshNow();
    } catch {
      // the graph fetch below reports reachability
    }
    await reload();
    setRefreshing(false);
  }, [reload]);

  useEffect(() => {
    void reload();
    const timer = window.setInterval(() => void reload(), POLL_MS);
    return () => window.clearInterval(timer);
  }, [reload]);

  const index = useMemo(() => (graph ? buildIndex(graph) : undefined), [graph]);

  const value = useMemo<DataState>(
    () => ({ graph, index, error, loading, refreshing, fetchedAt, failedAt, refresh, reload }),
    [graph, index, error, loading, refreshing, fetchedAt, failedAt, refresh, reload],
  );
  return <DataContext.Provider value={value}>{children}</DataContext.Provider>;
}

export function useData(): DataState {
  const value = useContext(DataContext);
  if (!value) throw new Error('useData outside DataProvider');
  return value;
}

/** Trace for an operation id or topic:<name>; refetched when the graph changes. */
export function useTrace(from: string | null | undefined) {
  const { graph } = useData();
  const [state, setState] = useState<{ from?: string; trace?: TraceResponse; error?: string; loading: boolean }>({ loading: false });
  const generatedAt = graph?.generatedAt;

  useEffect(() => {
    if (!from) {
      setState({ loading: false });
      return;
    }
    let cancelled = false;
    setState((s) => ({ ...s, loading: true, error: s.from === from ? undefined : undefined }));
    fetchTrace(from)
      .then((trace) => {
        if (!cancelled) setState({ from, trace, loading: false });
      })
      .catch((e: unknown) => {
        if (!cancelled) setState({ from, loading: false, error: e instanceof Error ? e.message : String(e) });
      });
    return () => {
      cancelled = true;
    };
  }, [from, generatedAt]);

  return state.from === from ? state : { loading: !!from, trace: undefined, error: undefined };
}

/** Re-renders every `ms` so relative times stay fresh. */
export function useNow(ms = 1000): number {
  const [now, setNow] = useState(Date.now());
  useEffect(() => {
    const timer = window.setInterval(() => setNow(Date.now()), ms);
    return () => window.clearInterval(timer);
  }, [ms]);
  return now;
}
