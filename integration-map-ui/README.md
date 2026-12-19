# integration-map-ui

The web UI of the Integration Map: React + TypeScript + Vite, `@xyflow/react` 12 for the canvas, `elkjs`
for layout (in ELK's own web worker), Tailwind CSS 4, `lucide-react`, fonts from `@fontsource`. Nothing is
loaded from a CDN at runtime; the only network calls go to `/api/*`.

## Run

```bash
npm ci
npm run dev        # http://localhost:5173, proxies /api to http://localhost:8090 (override with MAP_SERVER=...)
npm run dev:mock   # same UI on a built-in dataset, no server needed
npm run build      # production bundle in dist/ (the server serves it, with SPA fallback for /map, /process, /table)
npm run typecheck
```

`dev:mock` prefers real captured responses in `src/mocks/real/` (`graph.json`, `trace-<preset>.json`,
`descriptor-<service>.json`) and otherwise derives a demo graph from `src/mocks/demo.ts`. Add
`?mockState=degraded` to the URL to see STALE / NO_DATA services. Mock code is never part of `npm run build`.

## Where things are

| Path | What |
| --- | --- |
| `src/api/types.ts` | The contract with the server (`/api/graph`, `/api/trace`, `/api/status`) |
| `src/api/client.ts` | Fetching, with the mock switch |
| `src/state/url.ts` | URL state: view, filters, selection, focus, field lineage, preset/step |
| `src/state/data.tsx` | Graph polling (every 30 s), refresh, traces |
| `src/lib/mapModel.ts` | Map nodes/edges from the graph and the filters, hub folding, neighbourhoods |
| `src/lib/processModel.ts`, `src/lib/narrative.ts` | Process view columns and the step narrative |
| `src/lib/layout.ts` | ELK layout in a worker, edge routing helpers |
| `src/components/map`, `process`, `table`, `drawer` | The three views and the details drawer |

## Keyboard

`Ctrl/⌘ K` or `/` search · `1` `2` `3` switch views · `F` fit · `Esc` clear · `←` `→` steps, `space` play (Process).
