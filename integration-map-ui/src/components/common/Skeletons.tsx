import { Skeleton } from './ui';

export function CanvasSkeleton() {
  const columns = [
    [56, 150],
    [20, 140, 260],
    [80, 230],
    [40, 170, 300],
    [110],
  ];
  return (
    <div className="relative h-full w-full overflow-hidden bg-[var(--canvas-bg)]" aria-busy="true" aria-label="Loading the map">
      {columns.map((rows, c) =>
        rows.map((top, r) => (
          <div key={`${c}-${r}`} className="absolute" style={{ left: 60 + c * 300, top: 80 + top }}>
            <div className="w-[240px] rounded-xl border border-slate-200 bg-white p-3 dark:border-slate-800 dark:bg-[#131a26]">
              <Skeleton className="h-3.5 w-36" />
              <Skeleton className="mt-2 h-2.5 w-24" />
              <Skeleton className="mt-4 h-2.5 w-44" />
            </div>
          </div>
        )),
      )}
    </div>
  );
}

export function PanelSkeleton({ rows = 6 }: { rows?: number }) {
  return (
    <div className="space-y-3 p-4" aria-busy="true">
      {Array.from({ length: rows }, (_, i) => (
        <div key={i} className="space-y-1.5">
          <Skeleton className="h-3 w-2/3" />
          <Skeleton className="h-2.5 w-1/2" />
        </div>
      ))}
    </div>
  );
}
