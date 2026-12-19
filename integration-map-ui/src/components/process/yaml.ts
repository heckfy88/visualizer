import type { Preset, TraceResponse } from '../../api/types';
import type { GraphIndex } from '../../lib/graphIndex';

function quote(value: string): string {
  return `"${value.replace(/\\/g, '\\\\').replace(/"/g, '\\"')}"`;
}

function slug(text: string): string {
  return (
    text
      .toLowerCase()
      .replace(/[^a-z0-9]+/g, '-')
      .replace(/^-+|-+$/g, '')
      .slice(0, 48) || 'process'
  );
}

/** A preset snippet for map-config/application.yml (integration-map.presets). */
export function presetYaml(index: GraphIndex, trace: TraceResponse, preset?: Preset): string {
  let entry: string;
  let name: string;
  let id: string;
  if (trace.from.startsWith('topic:')) {
    const topic = trace.from.slice('topic:'.length);
    entry = `{ topic: ${quote(topic)} }`;
    name = preset?.name ?? `From topic ${topic}`;
    id = preset?.id ?? slug(`from-${topic}`);
  } else {
    const op = index.ops.get(trace.from);
    if (op && op.kind === 'REST_IN' && op.http) {
      entry = `{ service: ${op.service}, method: ${op.http.method}, path: ${quote(op.http.path)} }`;
    } else if (op) {
      entry = `{ service: ${op.service}, operation: ${quote(op.operationId)} }`;
    } else {
      entry = `{ operation: ${quote(trace.from)} }`;
    }
    name = preset?.name ?? (op ? op.description ?? `${op.service}: ${op.label}` : trace.title);
    id = preset?.id ?? slug(op ? `${op.service.replace(/-service$/, '')}-${op.description ?? op.label}` : trace.title);
  }
  const lines = [`    - id: ${id}`, `      name: ${quote(name)}`];
  if (preset?.description) lines.push(`      description: ${quote(preset.description)}`);
  lines.push(`      entry: ${entry}`);
  return lines.join('\n') + '\n';
}
