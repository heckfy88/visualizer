/** Small UI event bus between panels and canvases (camera moves, fit). */

export function emitFit() {
  window.dispatchEvent(new CustomEvent('im:fit'));
}

export function onFit(handler: () => void): () => void {
  const listener = () => handler();
  window.addEventListener('im:fit', listener);
  return () => window.removeEventListener('im:fit', listener);
}

/** Asks the active canvas to move the camera to these entities (ids of any kind). */
export function emitFocus(ids: string[]) {
  window.dispatchEvent(new CustomEvent<string[]>('im:focus', { detail: ids }));
}

export function onFocus(handler: (ids: string[]) => void): () => void {
  const listener = (e: Event) => handler((e as CustomEvent<string[]>).detail);
  window.addEventListener('im:focus', listener);
  return () => window.removeEventListener('im:focus', listener);
}

export function prefersReducedMotion(): boolean {
  return window.matchMedia('(prefers-reduced-motion: reduce)').matches;
}

export function cameraDuration(): number {
  return prefersReducedMotion() ? 0 : 240;
}
