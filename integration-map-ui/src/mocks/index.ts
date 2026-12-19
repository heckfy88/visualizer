import type { GraphResponse, TraceResponse } from '../api/types';
import { buildMockGraph } from './build';
import { SERVICES } from './demo';
import { buildTrace } from './trace';

/**
 * Dev-only data source (npm run dev:mock). Prefers real captured responses dropped into
 * src/mocks/real/ (graph.json, trace-<preset>.json); otherwise derives everything from demo.ts.
 *
 * Add ?mockState=degraded to the URL to see STALE / NO_DATA services.
 */

const real = import.meta.glob('./real/*.json');

async function loadReal<T>(name: string): Promise<T | undefined> {
  const loader = real[`./real/${name}`];
  if (!loader) return undefined;
  const module = (await loader()) as { default: T };
  return module.default;
}

type MockState = { status: 'UP' | 'STALE' | 'NO_DATA'; lastSeenAgoMs?: number; error?: string };

function states(): Record<string, MockState> {
  const mode = new URLSearchParams(window.location.search).get('mockState');
  if (mode !== 'degraded') return {};
  return {
    'embossing-service': { status: 'STALE' as const, lastSeenAgoMs: 3 * 60_000, error: 'Connection refused' },
    'card-production-service': { status: 'NO_DATA' as const, error: '503 Service Unavailable' },
  };
}

let cached: GraphResponse | undefined;

/** Applies ?mockState=degraded to a captured graph too, to see STALE / NO_DATA cards and banners. */
function degrade(graph: GraphResponse, overrides: Record<string, MockState>): GraphResponse {
  const now = Date.now();
  for (const service of graph.services) {
    const state = overrides[service.name];
    if (!state) continue;
    service.status = state.status;
    service.lastError = state.error;
    if (state.status === 'STALE') {
      service.lastSeen = new Date(now - (state.lastSeenAgoMs ?? 180_000)).toISOString();
      service.staleSince = new Date(now - (state.lastSeenAgoMs ?? 180_000) + 30_000).toISOString();
    } else if (state.status === 'NO_DATA') {
      service.lastSeen = undefined;
    }
  }
  graph.stats.servicesUp = graph.services.filter((s) => s.status === 'UP').length;
  graph.stats.servicesStale = graph.services.filter((s) => s.status === 'STALE').length;
  graph.stats.servicesNoData = graph.services.filter((s) => s.status === 'NO_DATA').length;
  return graph;
}

export async function mockGraph(): Promise<GraphResponse> {
  await new Promise((resolve) => setTimeout(resolve, 250));
  const captured = await loadReal<GraphResponse>('graph.json');
  if (captured) {
    cached = degrade(structuredClone(captured), states());
    return cached;
  }
  cached = buildMockGraph(states());
  return cached;
}

export async function mockTrace(from: string): Promise<TraceResponse> {
  await new Promise((resolve) => setTimeout(resolve, 150));
  const graph = cached ?? (await mockGraph());
  const preset = graph.presets.find((p) => p.from === from);
  if (preset) {
    const captured = await loadReal<TraceResponse>(`trace-${preset.id}.json`);
    if (captured) return captured;
  }
  return buildTrace(graph, from);
}

export async function mockDescriptor(service: string): Promise<unknown> {
  const captured = await loadReal<Record<string, unknown>>(`descriptor-${service}.json`);
  if (captured) return captured;
  const svc = SERVICES.find((s) => s.name === service);
  if (!svc) throw new Error(`No descriptor for ${service}`);
  return {
    formatVersion: 1,
    generatedAt: new Date().toISOString(),
    service: { name: svc.name, team: svc.team, description: svc.description, contextPath: svc.contextPath ?? '', libraryVersion: '0.1.0' },
    operations: svc.ops,
    schemas: svc.schemas,
    warnings: [],
  };
}
