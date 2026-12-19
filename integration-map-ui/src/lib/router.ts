import { useSyncExternalStore } from 'react';

/** A tiny history-API router: the URL is the single source of truth for view, filters and selection. */

export type View = 'map' | 'process' | 'table';

const listeners = new Set<() => void>();

function emit() {
  listeners.forEach((listener) => listener());
}

if (typeof window !== 'undefined') {
  window.addEventListener('popstate', emit);
}

function subscribe(listener: () => void) {
  listeners.add(listener);
  return () => {
    listeners.delete(listener);
  };
}

function snapshot() {
  return window.location.pathname + window.location.search;
}

export function useLocationKey(): string {
  return useSyncExternalStore(subscribe, snapshot, snapshot);
}

export function navigate(url: string, replace = false) {
  if (url === snapshot()) return;
  if (replace) window.history.replaceState(null, '', url);
  else window.history.pushState(null, '', url);
  emit();
}

export function viewFromPath(pathname: string): View {
  const first = pathname.split('/').filter(Boolean)[0];
  return first === 'process' || first === 'table' ? first : 'map';
}
