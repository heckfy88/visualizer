import { ServerOff } from 'lucide-react';
import { useCallback, useEffect, useState } from 'react';
import { Banners } from './components/Banners';
import { Button, EmptyState } from './components/common/ui';
import { PanelSkeleton } from './components/common/Skeletons';
import { Toaster } from './components/common/Toast';
import { Drawer } from './components/drawer/Drawer';
import { IssuesPanel } from './components/IssuesPanel';
import { LeftPanel } from './components/LeftPanel';
import { MapView } from './components/map/MapView';
import { ProcessView } from './components/process/ProcessView';
import { SearchPalette } from './components/SearchPalette';
import { TableView } from './components/table/TableView';
import { TopBar } from './components/TopBar';
import { emitFit } from './lib/events';
import { DataProvider, useData } from './state/data';
import { useTheme } from './state/theme';
import { useUrlState } from './state/url';

export function App() {
  return (
    <DataProvider>
      <Shell />
    </DataProvider>
  );
}

function isTyping(target: EventTarget | null): boolean {
  const el = target as HTMLElement | null;
  return !!el?.closest('input, textarea, select, [contenteditable="true"]');
}

function Shell() {
  const theme = useTheme();
  const url = useUrlState();
  const { index, loading, error, reload } = useData();
  const [searchOpen, setSearchOpen] = useState(false);

  // Normalize "/" to "/map" so links are shareable.
  useEffect(() => {
    if (window.location.pathname === '/' || window.location.pathname === '') {
      window.history.replaceState(null, '', `/map${window.location.search}`);
    }
  }, []);

  const clear = useCallback(() => {
    if (url.sel || url.focus || url.field) url.update({ sel: null, focus: null, field: null });
    else if (url.issuesOpen) url.update({ issues: null });
  }, [url]);

  useEffect(() => {
    const onKey = (e: KeyboardEvent) => {
      if ((e.metaKey || e.ctrlKey) && e.key.toLowerCase() === 'k') {
        e.preventDefault();
        setSearchOpen((o) => !o);
        return;
      }
      if (searchOpen || isTyping(e.target) || e.metaKey || e.ctrlKey || e.altKey) return;
      if (document.querySelector('[role="menu"]')) return;
      if (e.key === '/') {
        e.preventDefault();
        setSearchOpen(true);
      } else if (e.key === '1' || e.key === '2' || e.key === '3') {
        url.update({}, { view: e.key === '1' ? 'map' : e.key === '2' ? 'process' : 'table' });
      } else if (e.key === 'f' || e.key === 'F') {
        emitFit();
      } else if (e.key === 'Escape') {
        clear();
      }
    };
    window.addEventListener('keydown', onKey);
    return () => window.removeEventListener('keydown', onKey);
  }, [searchOpen, url, clear]);

  const showDrawer = !!url.sel && !!index;
  const showIssues = !url.sel && url.issuesOpen && !!index;

  let main;
  if (!index) {
    main = loading ? null : (
      <EmptyState
        icon={<ServerOff className="size-5" />}
        title="Не удаётся связаться с сервером карты интеграций"
        action={<Button onClick={() => void reload()}>Повторить</Button>}
      >
        {error ?? 'Данных пока нет.'} Интерфейс повторяет попытку каждые 30 секунд.
      </EmptyState>
    );
  }

  return (
    <div className="flex h-full flex-col">
      <a href="#main" className="sr-only focus:not-sr-only focus:absolute focus:top-2 focus:left-2 focus:z-50 focus:rounded focus:bg-white focus:px-3 focus:py-2">
        Перейти к содержимому
      </a>
      <TopBar onSearch={() => setSearchOpen(true)} theme={theme} onTheme={theme.cycle} />
      <Banners />
      <div className="flex min-h-0 flex-1">
        <LeftPanel index={index} />
        <main id="main" className="relative min-w-0 flex-1">
          {main ??
            (url.view === 'process' && index ? (
              <ProcessView index={index} theme={theme.resolved} />
            ) : url.view === 'table' && index ? (
              <TableView index={index} />
            ) : (
              <MapView theme={theme.resolved} />
            ))}
        </main>
        {showDrawer || showIssues ? (
          <aside
            className="w-[420px] shrink-0 overflow-y-auto border-l border-slate-200 bg-white dark:border-slate-800 dark:bg-[#0f141d]"
            aria-label={showDrawer ? 'Подробности' : 'Проблемы'}
          >
            {showDrawer && index ? (
              <Drawer
                key={url.sel!}
                index={index}
                id={url.sel!}
                onClose={() => url.update({ sel: null, focus: null })}
                onBack={url.issuesOpen ? () => url.update({ sel: null, focus: null }) : undefined}
              />
            ) : index ? (
              <IssuesPanel index={index} onClose={() => url.update({ issues: null })} />
            ) : (
              <PanelSkeleton />
            )}
          </aside>
        ) : null}
      </div>
      {index ? <SearchPalette index={index} open={searchOpen} onClose={() => setSearchOpen(false)} /> : null}
      <Toaster />
    </div>
  );
}
