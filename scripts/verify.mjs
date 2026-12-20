#!/usr/bin/env node
// Live verification of the integration map against scripts/expected-demo.json.
//
//   node scripts/verify.mjs                       # against http://localhost:8090
//   MAP_URL=http://integration-map:8080 node scripts/verify.mjs
//   docker compose --profile tools run --rm verify
//
// Waits until /api/status reports every service UP (gives up after 5 minutes), calls POST /api/refresh,
// then checks: the exact set of links, every planted finding, nothing else at ERROR or WARN, hubs,
// externals, technical endpoints, sensitive fields, field lineage, and the three preset traces.
// Exits 0 only if everything holds. Node 18+, no dependencies.

import { readFileSync } from 'node:fs';

const BASE = (process.env.MAP_URL || 'http://localhost:8090').replace(/\/+$/, '');
const WAIT_MS = Number(process.env.VERIFY_WAIT_MS || 5 * 60 * 1000);
const expected = JSON.parse(readFileSync(new URL('./expected-demo.json', import.meta.url), 'utf8'));

const color = process.stdout.isTTY && !process.env.NO_COLOR;
const green = (s) => (color ? `\x1b[32m${s}\x1b[0m` : s);
const red = (s) => (color ? `\x1b[31m${s}\x1b[0m` : s);
const dim = (s) => (color ? `\x1b[2m${s}\x1b[0m` : s);

let failures = 0;
let passes = 0;
function check(ok, what, detail) {
  if (ok) {
    passes++;
    console.log(`  ${green('✓')} ${what}`);
  } else {
    failures++;
    console.log(`  ${red('✗')} ${what}${detail ? `\n      ${detail}` : ''}`);
  }
  return ok;
}

async function api(path, options = {}) {
  const response = await fetch(BASE + path, { ...options, headers: { Accept: 'application/json', ...(options.headers || {}) } });
  if (!response.ok) {
    throw new Error(`${options.method || 'GET'} ${path} → HTTP ${response.status}`);
  }
  return response.json();
}

const sleep = (ms) => new Promise((resolve) => setTimeout(resolve, ms));

async function waitForServices() {
  const started = Date.now();
  let last = '';
  let lastRefresh = 0;
  while (Date.now() - started < WAIT_MS) {
    try {
      if (Date.now() - lastRefresh > 10_000) {
        lastRefresh = Date.now();
        await api('/api/refresh', { method: 'POST' }).catch(() => {});
      }
      const status = await api('/api/status');
      const line = `сервисов UP: ${status.servicesUp}/${status.servicesConfigured}`;
      if (line !== last) {
        console.log(dim(`  … ${line}`));
        last = line;
      }
      if (status.servicesConfigured === expected.servicesConfigured && status.servicesUp === status.servicesConfigured) {
        return status;
      }
    } catch (e) {
      const line = `сервер карты пока недоступен (${e.message})`;
      if (line !== last) {
        console.log(dim(`  … ${line}`));
        last = line;
      }
    }
    await sleep(3000);
  }
  let detail = '';
  try {
    const graph = await api('/api/graph');
    const waiting = graph.services.filter((s) => s.status !== 'UP').map((s) => `${s.name} (${s.status}${s.lastError ? `: ${s.lastError}` : ''})`);
    detail = waiting.length ? ` Всё ещё ждём: ${waiting.join(', ')}.` : '';
  } catch {
    detail = ` Сервер карты ${BASE} недоступен.`;
  }
  throw new Error(`Сдаёмся через ${Math.round(WAIT_MS / 1000)} с: не все ${expected.servicesConfigured} сервисов в статусе UP.${detail}`);
}

function linkKey(l) {
  return `${l.type} ${l.from} -> ${l.to} ${l.status}`;
}

async function main() {
  console.log(`Проверка карты интеграций: ${BASE}\n`);
  console.log('Ожидание сервисов');
  await waitForServices();
  await api('/api/refresh', { method: 'POST' });
  check(true, `все ${expected.servicesConfigured} сервисов в статусе UP`);

  const graph = await api('/api/graph');

  console.log('\nСвязи');
  const actualLinks = new Set(graph.links.map(linkKey));
  const wantedLinks = new Set(expected.links.map(linkKey));
  const missing = [...wantedLinks].filter((k) => !actualLinks.has(k));
  const extra = [...actualLinks].filter((k) => !wantedLinks.has(k));
  check(missing.length === 0, `все ${wantedLinks.size} ожидаемых связей на месте`, missing.length ? `не хватает:\n        ${missing.join('\n        ')}` : '');
  check(extra.length === 0, 'лишних связей нет', extra.length ? `лишние:\n        ${extra.join('\n        ')}` : '');
  const rest = graph.links.filter((l) => l.type === 'REST').length;
  const kafka = graph.links.length - rest;
  console.log(dim(`    связей: ${graph.links.length} (REST: ${rest}, Kafka: ${kafka})`));

  console.log('\nНаходки (спецификация, 7.3)');
  const matched = new Set();
  for (const finding of expected.findings) {
    const issue = graph.issues.find(
      (i) => i.code === finding.code && i.severity === finding.severity && i.subjects[0] === finding.subject && !matched.has(i.id),
    );
    const mentions = finding.mentions || [];
    const ok = !!issue && mentions.every((m) => issue.message.includes(m));
    check(ok, `${finding.severity.padEnd(5)} ${finding.code} — ${short(finding.subject)}`,
      !issue ? 'не найдено' : `в сообщении нет одного из ${JSON.stringify(mentions)}: ${issue.message}`);
    if (issue) matched.add(issue.id);
  }
  const unexpected = graph.issues.filter((i) => !matched.has(i.id) && i.severity !== 'INFO');
  check(unexpected.length === 0, 'других ERROR и WARN нет',
    unexpected.map((i) => `${i.severity} ${i.code}: ${i.message}`).join('\n      '));

  console.log('\nФорма карты');
  const hubs = graph.services.filter((s) => s.hub).map((s) => s.name).sort();
  check(same(hubs, expected.hubs), `хабы: ${expected.hubs.join(', ')}`, `получено: ${hubs.join(', ') || 'ничего'}`);
  const externals = graph.externals.map((e) => e.name).sort();
  check(same(externals, expected.externals), `внешние системы: ${expected.externals.join(', ')}`, `получено: ${externals.join(', ') || 'ничего'}`);
  const technical = graph.operations.filter((o) => o.technical).map((o) => o.id).sort();
  check(same(technical, expected.technical), 'технические эндпоинты', `получено: ${technical.join(', ') || 'ничего'}`);
  for (const s of expected.sensitive) {
    const link = graph.links.find((l) => l.id === s.link);
    const fields = link ? [...new Set(link.sensitive.map((f) => f.path))].sort() : [];
    check(same(fields, s.fields), `${short(s.link)} передаёт ${s.fields.join(', ')}`, `получено: ${fields.join(', ') || 'ничего'}`);
  }
  const field = expected.lineage.field;
  const carrying = new Set(graph.links.filter((l) => l.fields.some((f) => f.path === field || f.path.endsWith(`.${field}`))).map((l) => l.id));
  check(expected.lineage.mustInclude.every((id) => carrying.has(id)),
    `путь данных поля ${field}: связей — ${carrying.size}, включая вызов credit-bureau`);

  console.log('\nТрассировки процессов');
  for (const [presetId, wanted] of Object.entries(expected.traces)) {
    const preset = graph.presets.find((p) => p.id === presetId);
    if (!check(!!preset && !preset.broken, `сценарий ${presetId} находит точку входа`, preset ? preset.reason : 'не настроен')) continue;
    const trace = await api(`/api/trace?from=${encodeURIComponent(preset.from)}`);
    const nodes = new Set(trace.nodes.map((n) => n.id));
    const notReached = wanted.mustReach.filter((id) => !nodes.has(id));
    const steps = Math.max(...trace.nodes.map((n) => n.step));
    check(notReached.length === 0, `${presetId}: шагов — ${steps}, доходит до всех ${wanted.mustReach.length} обязательных узлов`,
      `не достигнуты: ${notReached.join(', ')}`);
    for (const job of wanted.scheduleContinuations || []) {
      check(trace.links.some((l) => l.type === 'SCHEDULE' && l.inferred && l.to === job), `${presetId}: продолжение по расписанию в ${short(job)}`);
    }
    check(!trace.truncated, `${presetId}: не обрезан`, trace.truncatedReason);
  }

  console.log(`\n${failures === 0 ? green('ПРОЙДЕНО') : red('ПРОВАЛЕНО')}: проверок пройдено — ${passes}, провалено — ${failures}.`);
  if (failures === 0) {
    console.log(`Открыть карту: ${process.env.UI_URL || 'http://localhost:8090'}`);
  }
  process.exit(failures === 0 ? 0 : 1);
}

function same(a, b) {
  const x = [...a].sort();
  const y = [...b].sort();
  return x.length === y.length && x.every((v, i) => v === y[i]);
}

function short(id) {
  return id.length > 110 ? `${id.slice(0, 107)}…` : id;
}

main().catch((e) => {
  console.error(`\n${red('ПРОВАЛЕНО')}: ${e.message}`);
  process.exit(1);
});
