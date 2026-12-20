import type { JsonSchema, TypeRef } from '../api/types';
import { groupNumber, plural } from './format';

/** Helpers for OpenAPI 3.0 schemas as produced by swagger-core. */

const REF = '#/components/schemas/';

export type SchemaMap = Record<string, JsonSchema>;

export interface SchemaRow {
  key: string;
  path: string; // "applicant.passportNumber", "cards[].pan", "[].code"
  name: string;
  depth: number;
  schema: JsonSchema; // resolved
  refName?: string;
  required: boolean;
  children: SchemaRow[];
  cyclic: boolean;
}

export interface Chip {
  label: string;
  title?: string;
  kind?: 'constraint' | 'enum' | 'pattern' | 'format';
}

function str(value: unknown): string | undefined {
  return typeof value === 'string' ? value : undefined;
}

export function refName(schema: JsonSchema | undefined): string | undefined {
  const ref = str(schema?.['$ref']);
  return ref && ref.startsWith(REF) ? ref.slice(REF.length) : undefined;
}

/** Follows $ref (and single-entry allOf wrappers) within the service's schemas. */
export function resolve(schemas: SchemaMap, schema: JsonSchema | undefined): { schema: JsonSchema | undefined; refName?: string } {
  let current = schema;
  let name: string | undefined;
  for (let i = 0; i < 8 && current; i++) {
    const ref = refName(current);
    if (ref) {
      name = ref;
      current = schemas[ref];
      continue;
    }
    const allOf = current['allOf'];
    if (Array.isArray(allOf) && allOf.length === 1) {
      current = allOf[0] as JsonSchema;
      continue;
    }
    break;
  }
  return { schema: current, refName: name };
}

export function rootSchema(_schemas: SchemaMap, ref: TypeRef | undefined): JsonSchema | undefined {
  if (!ref || ref.unknown) return undefined;
  if (ref.schema) return { $ref: `${REF}${ref.schema}` };
  return ref.inline;
}

function properties(schema: JsonSchema | undefined): Record<string, JsonSchema> {
  const props = schema?.['properties'];
  return props && typeof props === 'object' ? (props as Record<string, JsonSchema>) : {};
}

function requiredList(schema: JsonSchema | undefined): string[] {
  const req = schema?.['required'];
  return Array.isArray(req) ? (req as string[]) : [];
}

export function typeLabel(schemas: SchemaMap, schema: JsonSchema | undefined): string {
  if (!schema) return 'неизвестно';
  const ref = refName(schema);
  if (ref) return ref;
  const type = str(schema['type']);
  if (type === 'array') {
    const items = schema['items'] as JsonSchema | undefined;
    return `array<${typeLabel(schemas, items)}>`;
  }
  if (type === 'object' && schema['additionalProperties'] && !schema['properties']) {
    const add = schema['additionalProperties'];
    return add && typeof add === 'object' ? `map<string, ${typeLabel(schemas, add as JsonSchema)}>` : 'map';
  }
  const format = str(schema['format']);
  if (type && format && !['int32', 'int64', 'double', 'float'].includes(format)) return `${type} · ${format}`;
  if (type === 'integer' && format === 'int64') return 'integer · int64';
  if (type) return type;
  if (schema['enum']) return 'string';
  return 'object';
}

/**
 * Rows for a schema tree. Object properties become rows; arrays of objects expand their item
 * properties under "name[]". Cycle-safe.
 */
export function buildRows(schemas: SchemaMap, root: JsonSchema | undefined, maxDepth = 8): SchemaRow[] {
  const visit = (schema: JsonSchema | undefined, prefix: string, depth: number, seen: Set<string>): SchemaRow[] => {
    const { schema: resolved, refName: name } = resolve(schemas, schema);
    if (!resolved || depth > maxDepth) return [];
    const nextSeen = new Set(seen);
    if (name) {
      if (seen.has(name)) return [];
      nextSeen.add(name);
    }
    const type = str(resolved['type']);
    if (type === 'array') {
      return visit(resolved['items'] as JsonSchema | undefined, `${prefix}[]`, depth, nextSeen);
    }
    const props = properties(resolved);
    const required = new Set(requiredList(resolved));
    return Object.entries(props).map(([propName, propSchema]) => {
      const path = prefix ? `${prefix}.${propName}` : propName;
      const res = resolve(schemas, propSchema);
      const childRef = res.refName ?? itemRef(schemas, res.schema);
      const cyclic = !!childRef && nextSeen.has(childRef);
      const children = cyclic ? [] : visit(propSchema, path, depth + 1, nextSeen);
      return {
        key: path,
        path,
        name: propName,
        depth,
        schema: res.schema ?? propSchema,
        refName: res.refName,
        required: required.has(propName),
        children,
        cyclic,
      };
    });
  };
  return visit(root, '', 0, new Set());
}

function itemRef(schemas: SchemaMap, schema: JsonSchema | undefined): string | undefined {
  if (!schema || str(schema['type']) !== 'array') return undefined;
  const items = schema['items'] as JsonSchema | undefined;
  return refName(items) ?? itemRef(schemas, items);
}

/** Every field path in a schema, depth-first. */
export function flattenPaths(schemas: SchemaMap, root: JsonSchema | undefined): string[] {
  const out: string[] = [];
  const walk = (rows: SchemaRow[]) => {
    for (const row of rows) {
      out.push(row.path);
      walk(row.children);
    }
  };
  walk(buildRows(schemas, root));
  return out;
}

/** Root-level description of a schema that isn't an object (array of X, integer, ...). */
export function rootKind(schemas: SchemaMap, root: JsonSchema | undefined): { label: string; isArray: boolean } {
  const { schema, refName: name } = resolve(schemas, root);
  if (!schema) return { label: 'неизвестно', isArray: false };
  if (str(schema['type']) === 'array') return { label: typeLabel(schemas, root), isArray: true };
  return { label: name ?? typeLabel(schemas, schema), isArray: false };
}

function num(value: unknown): string {
  return groupNumber(value).replace(/\u2009/g, '\u00A0');
}

export function constraintChips(schema: JsonSchema | undefined): Chip[] {
  if (!schema) return [];
  const chips: Chip[] = [];
  const min = schema['minimum'];
  const max = schema['maximum'];
  const exclusiveMin = schema['exclusiveMinimum'] === true;
  const exclusiveMax = schema['exclusiveMaximum'] === true;
  if (min !== undefined && min !== null) chips.push({ label: `${exclusiveMin ? '>' : 'от'} ${num(min)}`, title: exclusiveMin ? 'больше' : 'не меньше', kind: 'constraint' });
  if (max !== undefined && max !== null) chips.push({ label: `${exclusiveMax ? '<' : 'до'} ${num(max)}`, title: exclusiveMax ? 'меньше' : 'не больше', kind: 'constraint' });
  const minLength = schema['minLength'];
  const maxLength = schema['maxLength'];
  if (minLength !== undefined && maxLength !== undefined) chips.push({ label: `длина ${minLength}–${maxLength}`, kind: 'constraint' });
  else if (minLength !== undefined) chips.push({ label: `длина ≥ ${minLength}`, kind: 'constraint' });
  else if (maxLength !== undefined) chips.push({ label: `длина ≤ ${maxLength}`, kind: 'constraint' });
  const minItems = schema['minItems'];
  const maxItems = schema['maxItems'];
  if (minItems !== undefined) chips.push({ label: `элементов ≥ ${minItems}`, kind: 'constraint' });
  if (maxItems !== undefined) chips.push({ label: `элементов ≤ ${maxItems}`, kind: 'constraint' });
  const pattern = str(schema['pattern']);
  if (pattern) chips.push({ label: 'шаблон', title: pattern, kind: 'pattern' });
  const values = schema['enum'];
  if (Array.isArray(values)) chips.push({ label: plural(values.length, 'значение', 'значения', 'значений'), title: values.join(', '), kind: 'enum' });
  if (schema['nullable'] === true) chips.push({ label: 'может быть null', kind: 'constraint' });
  return chips;
}

export function enumValues(schema: JsonSchema | undefined): string[] | undefined {
  const values = schema?.['enum'];
  return Array.isArray(values) ? values.map(String) : undefined;
}

export function exampleOf(schema: JsonSchema | undefined): string | undefined {
  const example = schema?.['example'];
  if (example === undefined || example === null) return undefined;
  return typeof example === 'string' ? example : JSON.stringify(example);
}

export function descriptionOf(schema: JsonSchema | undefined): string | undefined {
  return str(schema?.['description']);
}

/** All field names in all schemas of all services: name -> [{service, schema, path}] */
export function fieldCatalog(all: Record<string, SchemaMap>): Map<string, { service: string; schema: string; path: string }[]> {
  const catalog = new Map<string, { service: string; schema: string; path: string }[]>();
  for (const [service, schemas] of Object.entries(all)) {
    for (const [schemaName, schema] of Object.entries(schemas)) {
      for (const [prop] of Object.entries(properties(schema))) {
        const list = catalog.get(prop) ?? [];
        list.push({ service, schema: schemaName, path: prop });
        catalog.set(prop, list);
      }
    }
  }
  return catalog;
}
