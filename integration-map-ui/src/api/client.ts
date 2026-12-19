import type { GraphResponse, StatusResponse, TraceResponse } from './types';

/**
 * Talks to integration-map-server. With VITE_MOCK=1 (npm run dev:mock) it serves the built-in demo
 * dataset instead; that code is dropped from production builds.
 */

const MOCK = import.meta.env.VITE_MOCK === '1';

export class ApiError extends Error {
  constructor(message: string, readonly status?: number) {
    super(message);
  }
}

async function getJson<T>(url: string, init?: RequestInit): Promise<T> {
  let response: Response;
  try {
    response = await fetch(url, { headers: { Accept: 'application/json' }, ...init });
  } catch {
    throw new ApiError('The integration map server is unreachable.');
  }
  if (!response.ok) {
    let detail = '';
    try {
      const body = await response.json();
      detail = body?.detail ?? body?.message ?? body?.error ?? '';
    } catch {
      // not JSON
    }
    throw new ApiError(detail || `${response.status} ${response.statusText}`, response.status);
  }
  return (await response.json()) as T;
}

export async function fetchGraph(): Promise<GraphResponse> {
  if (MOCK) {
    const mock = await import('../mocks');
    return mock.mockGraph();
  }
  return getJson<GraphResponse>('/api/graph');
}

export async function fetchTrace(from: string): Promise<TraceResponse> {
  if (MOCK) {
    const mock = await import('../mocks');
    return mock.mockTrace(from);
  }
  return getJson<TraceResponse>(`/api/trace?from=${encodeURIComponent(from)}`);
}

export async function refreshNow(): Promise<StatusResponse | null> {
  if (MOCK) {
    await new Promise((resolve) => setTimeout(resolve, 400));
    return null;
  }
  return getJson<StatusResponse>('/api/refresh', { method: 'POST' });
}

export async function fetchDescriptor(service: string): Promise<unknown> {
  if (MOCK) {
    const mock = await import('../mocks');
    return mock.mockDescriptor(service);
  }
  return getJson<unknown>(`/api/descriptors/${encodeURIComponent(service)}`);
}
