import { ChevronRight, ShieldAlert } from 'lucide-react';
import { useState } from 'react';
import type { JsonSchema, TypeRef } from '../../api/types';
import {
  buildRows,
  constraintChips,
  descriptionOf,
  enumValues,
  exampleOf,
  rootKind,
  rootSchema,
  typeLabel,
  type SchemaMap,
  type SchemaRow,
} from '../../lib/schema';
import { simpleClassName } from '../../lib/format';
import { cx } from '../common/ui';

function chipClass(kind?: string) {
  switch (kind) {
    case 'pattern':
      return 'bg-sky-50 text-sky-700 ring-sky-200 dark:bg-sky-400/10 dark:text-sky-300 dark:ring-sky-400/25';
    case 'enum':
      return 'bg-indigo-50 text-indigo-700 ring-indigo-200 dark:bg-indigo-400/10 dark:text-indigo-300 dark:ring-indigo-400/25';
    default:
      return 'bg-slate-100 text-slate-600 ring-slate-200 dark:bg-slate-800 dark:text-slate-300 dark:ring-slate-700';
  }
}

function Row({
  row,
  schemas,
  sensitive,
  highlight,
  defaultOpen,
}: {
  row: SchemaRow;
  schemas: SchemaMap;
  sensitive: Set<string>;
  highlight?: string;
  defaultOpen: boolean;
}) {
  const [open, setOpen] = useState(defaultOpen);
  const hasChildren = row.children.length > 0;
  const isSensitive = sensitive.has(row.path) || sensitive.has(row.path.replace(/^\[\]\./, ''));
  const chips = constraintChips(row.schema);
  const values = enumValues(row.schema);
  const description = descriptionOf(row.schema);
  const example = exampleOf(row.schema);
  const isHighlighted = highlight && row.name === highlight;
  return (
    <li>
      <div
        className={cx(
          'group flex items-start gap-1.5 rounded-md py-1 pr-2 transition-colors',
          isHighlighted ? 'bg-blue-50 ring-1 ring-blue-200 dark:bg-blue-500/10 dark:ring-blue-400/30' : 'hover:bg-slate-50 dark:hover:bg-slate-800/40',
        )}
        style={{ paddingLeft: 4 + row.depth * 14 }}
      >
        <button
          type="button"
          onClick={() => setOpen((o) => !o)}
          className={cx('mt-0.5 flex size-4 shrink-0 items-center justify-center rounded text-slate-400', !hasChildren && 'invisible')}
          aria-label={open ? `Свернуть ${row.name}` : `Развернуть ${row.name}`}
          aria-expanded={hasChildren ? open : undefined}
          tabIndex={hasChildren ? 0 : -1}
        >
          <ChevronRight className={cx('size-3.5 transition-transform duration-150', open && 'rotate-90')} />
        </button>
        <div className="min-w-0 flex-1">
          <div className="flex flex-wrap items-center gap-x-1.5 gap-y-1">
            <span className={cx('font-mono text-[12px] font-medium', isSensitive ? 'text-violet-700 dark:text-violet-300' : 'text-slate-900 dark:text-slate-100')}>{row.name}</span>
            {row.required ? (
              <span className="text-[10px] font-semibold text-red-600 dark:text-red-400" title="Обязательное поле">
                обязательное
              </span>
            ) : null}
            <span className="font-mono text-[11px] text-slate-500 dark:text-slate-400">{typeLabel(schemas, row.schema)}</span>
            {isSensitive ? (
              <span className="inline-flex items-center gap-0.5 rounded bg-violet-50 px-1 text-[10px] font-medium text-violet-700 ring-1 ring-violet-200 ring-inset dark:bg-violet-400/10 dark:text-violet-300 dark:ring-violet-400/30">
                <ShieldAlert className="size-2.5" aria-hidden /> чувствительное
              </span>
            ) : null}
            {chips.map((chip) => (
              <span key={chip.label} title={chip.title} className={cx('rounded px-1 py-px font-mono text-[10px] ring-1 ring-inset', chipClass(chip.kind))}>
                {chip.label}
              </span>
            ))}
            {row.cyclic ? <span className="text-[10px] text-slate-500 dark:text-slate-400">↺ рекурсия</span> : null}
          </div>
          {description ? <div className="mt-0.5 text-[11.5px] leading-snug text-slate-600 dark:text-slate-400">{description}</div> : null}
          {example ? (
            <div className="mt-0.5 truncate text-[11px] text-slate-500 dark:text-slate-400">
              например: <span className="font-mono text-slate-600 dark:text-slate-400">{example}</span>
            </div>
          ) : null}
          {values && values.length <= 12 ? (
            <div className="mt-1 flex flex-wrap gap-1">
              {values.map((v) => (
                <span key={v} className="rounded bg-slate-100 px-1 font-mono text-[10px] text-slate-600 dark:bg-slate-800 dark:text-slate-300">
                  {v}
                </span>
              ))}
            </div>
          ) : null}
          {(row.schema['pattern'] as string | undefined) ? (
            <div className="mt-0.5 hidden font-mono text-[10.5px] break-all text-sky-700 group-hover:block dark:text-sky-300">/{String(row.schema['pattern'])}/</div>
          ) : null}
        </div>
      </div>
      {hasChildren && open ? (
        <ul>
          {row.children.map((child) => (
            <Row key={child.key} row={child} schemas={schemas} sensitive={sensitive} highlight={highlight} defaultOpen={child.depth < 1} />
          ))}
        </ul>
      ) : null}
    </li>
  );
}

/** A collapsible tree of a request/response/payload schema. */
export function SchemaTree({
  schemas,
  typeRef,
  schema,
  sensitive = [],
  highlight,
  emptyText = 'Без тела',
}: {
  schemas: SchemaMap;
  typeRef?: TypeRef;
  schema?: JsonSchema;
  sensitive?: string[];
  highlight?: string;
  emptyText?: string;
}) {
  if (typeRef?.unknown) {
    return (
      <div className="rounded-md border border-dashed border-slate-300 px-3 py-2 text-[12px] text-slate-500 dark:border-slate-700 dark:text-slate-400">
        Структура неизвестна — <span className="font-mono">{simpleClassName(typeRef.type) || 'без типа'}</span>. Опишите её DTO-классом.
      </div>
    );
  }
  const root = schema ?? rootSchema(schemas, typeRef);
  if (!root) return <div className="text-[12px] text-slate-500 dark:text-slate-400">{emptyText}</div>;
  const rows = buildRows(schemas, root);
  const kind = rootKind(schemas, root);
  const set = new Set(sensitive);
  if (!rows.length) {
    return (
      <div className="flex flex-wrap items-center gap-1.5 text-[12px]">
        <span className="font-mono text-slate-700 dark:text-slate-200">{kind.label}</span>
        {constraintChips(root).map((chip) => (
          <span key={chip.label} title={chip.title} className={cx('rounded px-1 py-px font-mono text-[10px] ring-1 ring-inset', chipClass(chip.kind))}>
            {chip.label}
          </span>
        ))}
      </div>
    );
  }
  return (
    <div>
      <div className="mb-1 flex items-center gap-1.5 text-[11px] text-slate-500 dark:text-slate-400">
        <span className="font-mono font-medium text-slate-700 dark:text-slate-200">{kind.label}</span>
        {typeRef?.type ? <span className="truncate font-mono" title={typeRef.type}>· {simpleClassName(typeRef.type)}</span> : null}
      </div>
      <ul className="-ml-1">
        {rows.map((row) => (
          <Row key={row.key} row={row} schemas={schemas} sensitive={set} highlight={highlight} defaultOpen={rows.length <= 12} />
        ))}
      </ul>
    </div>
  );
}
