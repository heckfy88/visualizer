import { useCallback } from 'react';
import { emitFocus } from '../lib/events';
import { useUrlState } from './url';

/** Selecting things keeps the URL in sync and asks the canvas to show them. */
export function useSelect() {
  const { update } = useUrlState();
  return useCallback(
    (id: string | null, options: { focus?: boolean; camera?: boolean; keepFocus?: boolean } = {}) => {
      const updates: Record<string, string | null> = { sel: id };
      if (options.focus && id) updates.focus = id;
      else if (!options.keepFocus) updates.focus = null;
      update(updates);
      if (id && options.camera !== false) window.setTimeout(() => emitFocus([id]), 0);
    },
    [update],
  );
}
