import { CircleCheck, X } from 'lucide-react';
import { useEffect, useState } from 'react';

interface ToastMessage {
  id: number;
  text: string;
  detail?: string;
}

let seq = 0;

export function toast(text: string, detail?: string) {
  window.dispatchEvent(new CustomEvent<ToastMessage>('im:toast', { detail: { id: ++seq, text, detail } }));
}

export function Toaster() {
  const [items, setItems] = useState<ToastMessage[]>([]);
  useEffect(() => {
    const onToast = (e: Event) => {
      const message = (e as CustomEvent<ToastMessage>).detail;
      setItems((list) => [...list.slice(-2), message]);
      window.setTimeout(() => setItems((list) => list.filter((m) => m.id !== message.id)), 3800);
    };
    window.addEventListener('im:toast', onToast);
    return () => window.removeEventListener('im:toast', onToast);
  }, []);
  return (
    <div className="pointer-events-none fixed top-16 left-1/2 z-[60] flex -translate-x-1/2 flex-col items-center gap-2" aria-live="polite">
      {items.map((m) => (
        <div
          key={m.id}
          className="pointer-events-auto flex max-w-md items-start gap-2.5 rounded-lg border border-slate-200 bg-white px-3.5 py-2.5 text-[13px] shadow-lg dark:border-slate-700 dark:bg-slate-900"
          role="status"
        >
          <CircleCheck className="mt-px size-4 shrink-0 text-emerald-600 dark:text-emerald-400" aria-hidden />
          <div className="min-w-0">
            <div className="font-medium text-slate-900 dark:text-slate-100">{m.text}</div>
            {m.detail ? <div className="mt-0.5 text-[12px] text-slate-500 dark:text-slate-400">{m.detail}</div> : null}
          </div>
          <button
            type="button"
            className="-mr-1 rounded p-0.5 text-slate-400 hover:text-slate-700 dark:hover:text-slate-200"
            onClick={() => setItems((list) => list.filter((x) => x.id !== m.id))}
            aria-label="Dismiss"
          >
            <X className="size-3.5" />
          </button>
        </div>
      ))}
    </div>
  );
}

/** Copies text, falling back to a hidden textarea where the async clipboard isn't available. */
export async function copyText(text: string): Promise<boolean> {
  try {
    await navigator.clipboard.writeText(text);
    return true;
  } catch {
    const area = document.createElement('textarea');
    area.value = text;
    area.style.position = 'fixed';
    area.style.opacity = '0';
    document.body.appendChild(area);
    area.select();
    let ok = false;
    try {
      ok = document.execCommand('copy');
    } catch {
      ok = false;
    }
    area.remove();
    return ok;
  }
}
