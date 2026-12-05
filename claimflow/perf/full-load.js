// =====================================================================================
//  k6 performance test covering every kind of API call, reads AND writes.
//
//  Three modes (pick with -e MODE=...):
//    baseline  1 user, one request at a time: pure response time with no contention
//    load      50 concurrent users in a realistic mix (default)
//    stress    ramps 50 -> 100 -> 200 -> 400 users to find where latency starts to climb
//
//  Run:  make perf-full                 (load)
//        make perf-full MODE=baseline
//        make perf-full MODE=stress
//
//  Every request is tagged with its endpoint, so the summary shows p50/p90/p95/p99 per endpoint.
// =====================================================================================
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const MODE = __ENV.MODE || 'load';

// Endpoints we report on. Each gets a p95 < 300 ms threshold (the brief's target).
const ENDPOINTS = [
  'queue_list', 'claim_detail', 'my_workload',            // handler reads
  'exposure', 'team_workload',                            // manager dashboards (Redis-cached)
  'my_claims', 'my_policies', 'my_notifications',         // claimant reads
  'submit', 'pick_up', 'change_reserve', 'approve', 'settle', // writes (full lifecycle)
];
const thresholds = { http_req_failed: ['rate<0.01'] };
ENDPOINTS.forEach((e) => (thresholds[`http_req_duration{endpoint:${e}}`] = ['p(95)<300']));

// Shares of users per behaviour: 60% handlers, 10% managers, 20% claimants, 10% full write lifecycles.
function mix(total, duration) {
  const n = (share) => Math.max(1, Math.round(total * share));
  return {
    handlers:   { executor: 'constant-vus', exec: 'handler',   vus: n(0.6), duration },
    managers:   { executor: 'constant-vus', exec: 'manager',   vus: n(0.1), duration },
    claimants:  { executor: 'constant-vus', exec: 'claimant',  vus: n(0.2), duration },
    lifecycles: { executor: 'constant-vus', exec: 'lifecycle', vus: n(0.1), duration },
  };
}

function ramp(share) {
  const stages = [
    { duration: '20s', target: Math.round(50 * share) },
    { duration: '30s', target: Math.round(50 * share) },
    { duration: '20s', target: Math.round(100 * share) },
    { duration: '30s', target: Math.round(100 * share) },
    { duration: '20s', target: Math.round(200 * share) },
    { duration: '30s', target: Math.round(200 * share) },
    { duration: '20s', target: Math.round(400 * share) },
    { duration: '30s', target: Math.round(400 * share) },
    { duration: '10s', target: 0 },
  ];
  return { executor: 'ramping-vus', startVUs: 1, stages };
}

const SCENARIOS = {
  baseline: {
    // One user doing each behaviour in turn: measures pure latency.
    handlers:   { executor: 'per-vu-iterations', exec: 'handler',   vus: 1, iterations: 100, startTime: '0s' },
    managers:   { executor: 'per-vu-iterations', exec: 'manager',   vus: 1, iterations: 50,  startTime: '20s' },
    claimants:  { executor: 'per-vu-iterations', exec: 'claimant',  vus: 1, iterations: 50,  startTime: '35s' },
    lifecycles: { executor: 'per-vu-iterations', exec: 'lifecycle', vus: 1, iterations: 30,  startTime: '50s' },
  },
  load: mix(50, __ENV.DURATION || '60s'),
  stress: {
    handlers:   Object.assign({ exec: 'handler' }, ramp(0.6)),
    managers:   Object.assign({ exec: 'manager' }, ramp(0.1)),
    claimants:  Object.assign({ exec: 'claimant' }, ramp(0.2)),
    lifecycles: Object.assign({ exec: 'lifecycle' }, ramp(0.1)),
  },
};

export const options = {
  scenarios: SCENARIOS[MODE],
  // In stress mode thresholds are informational: we WANT to see where it breaks.
  thresholds: MODE === 'stress' ? {} : thresholds,
  summaryTrendStats: ['avg', 'min', 'med', 'p(90)', 'p(95)', 'p(99)', 'max'],
};

// Pause between user actions ("think time"). Baseline has none, so it measures the raw request.
const think = (s) => { if (MODE !== 'baseline') sleep(s); };

// One (claimant, handler) pair per market: the claimant submits, a same-market handler processes it.
const PAIRS = [
  ['Tan Wei Ming', 'Daniel Ong'], ['Chan Tai Man', 'Kelvin Ho'], ['Olivia Bennett', 'Sophie Walker'],
  ['Ahmad Faizal bin Hassan', 'Hafiz Rahim'], ['Somchai Jaidee', 'Nattapong Chaiyaporn'],
  ['Budi Santoso', 'Rizky Pratama'],
];
const HANDLERS = ['Daniel Ong', 'Farah Ismail', 'Kelvin Ho', 'Sophie Walker', 'Hafiz Rahim', 'Rizky Pratama'];
const MANAGERS = ['Grace Teo', 'Raymond Fung', 'Catherine Yeo'];
const CLAIMANTS = ['Tan Wei Ming', 'Chloe Lim', 'Olivia Bennett', 'Chan Tai Man', 'Budi Santoso', 'Somchai Jaidee'];
const STATUSES = ['', 'SUBMITTED', 'UNDER_REVIEW', 'AWAITING_INFORMATION', 'APPROVED'];
const SORTS = ['reportedAt,desc', 'reserve,desc', 'updatedAt,desc', 'claimNumber,asc'];
const JSON_HEADERS = { 'Content-Type': 'application/json' };

const pick = (a) => a[Math.floor(Math.random() * a.length)];
const body = (r) => JSON.parse(r.body);
const as = (token, endpoint, extra) =>
  ({ headers: Object.assign({ Authorization: `Bearer ${token}` }, extra || {}), tags: { endpoint } });

// ---- setup: log everyone in once, collect claim ids and policy numbers ------------------
export function setup() {
  const users = body(http.get(`${BASE}/api/v1/dev/users`));
  const token = (name) => {
    const u = users.find((x) => x.name === name);
    return body(http.post(`${BASE}/api/v1/dev/token`, JSON.stringify({ userId: u.id }), { headers: JSON_HEADERS }))
      .accessToken;
  };
  const tokens = {};
  [...new Set([...HANDLERS, ...MANAGERS, ...CLAIMANTS, ...PAIRS.flat()])].forEach((n) => (tokens[n] = token(n)));

  // Claim ids for detail views, fetched as the regional manager (sees all markets).
  const ids = [];
  for (let p = 0; p < 3; p++) {
    body(http.get(`${BASE}/api/v1/claims?size=100&page=${p}`, as(tokens['Catherine Yeo'], 'setup')))
      .content.forEach((c) => ids.push(c.id));
  }
  // Each lifecycle claimant's active motor policy.
  const policies = {};
  PAIRS.forEach(([claimant]) => {
    policies[claimant] = body(http.get(`${BASE}/api/v1/policies/mine`, as(tokens[claimant], 'setup')))
      .find((p) => p.status === 'ACTIVE' && p.product === 'MOTOR').policyNumber;
  });
  const d = new Date(Date.now() - 2 * 86400000);
  return { tokens, ids, policies, incidentDate: d.toISOString().slice(0, 10) };
}

// ---- behaviours --------------------------------------------------------------------------

// Handler: browse the queue (filters + sorting), open a claim, check own workload.
export function handler(data) {
  const t = data.tokens[pick(HANDLERS)];
  const status = pick(STATUSES);
  const r1 = http.get(`${BASE}/api/v1/claims?size=20&sort=${pick(SORTS)}${status ? `&status=${status}` : ''}`,
    as(t, 'queue_list'));
  check(r1, { 'queue 200': (r) => r.status === 200 });
  think(0.3);
  // Detail as regional manager so any id is visible (handlers only see their market).
  const r2 = http.get(`${BASE}/api/v1/claims/${pick(data.ids)}`, as(data.tokens['Catherine Yeo'], 'claim_detail'));
  check(r2, { 'detail 200': (r) => r.status === 200 });
  think(0.3);
  const r3 = http.get(`${BASE}/api/v1/workload/me`, as(t, 'my_workload'));
  check(r3, { 'workload 200': (r) => r.status === 200 });
  think(0.4);
}

// Manager: dashboards. These are cached in Redis, so most requests skip Postgres entirely.
export function manager(data) {
  const t = data.tokens[pick(MANAGERS)];
  check(http.get(`${BASE}/api/v1/exposure`, as(t, 'exposure')), { 'exposure 200': (r) => r.status === 200 });
  think(0.5);
  check(http.get(`${BASE}/api/v1/workload/team`, as(t, 'team_workload')), { 'team 200': (r) => r.status === 200 });
  think(1);
}

// Claimant: my claims, my policies, my updates feed.
export function claimant(data) {
  const t = data.tokens[pick(CLAIMANTS)];
  check(http.get(`${BASE}/api/v1/claims/mine`, as(t, 'my_claims')), { 'mine 200': (r) => r.status === 200 });
  think(0.3);
  check(http.get(`${BASE}/api/v1/policies/mine`, as(t, 'my_policies')), { 'policies 200': (r) => r.status === 200 });
  think(0.3);
  check(http.get(`${BASE}/api/v1/notifications/mine`, as(t, 'my_notifications')),
    { 'notifications 200': (r) => r.status === 200 });
  think(0.5);
}

// Full write path: submit -> pick up -> change reserve -> approve -> settle.
// Each write is a DB transaction that also writes an outbox event (-> Kafka -> projections).
export function lifecycle(data) {
  const [claimantName, handlerName] = pick(PAIRS);
  const c = data.tokens[claimantName];
  const h = data.tokens[handlerName];
  const submit = http.post(`${BASE}/api/v1/claims`, JSON.stringify({
    policyNumber: data.policies[claimantName], type: 'MOTOR', incidentDate: data.incidentDate,
    description: 'Load test: minor collision in a car park.', location: 'Load test', estimatedLoss: 4500,
  }), as(c, 'submit', Object.assign({ 'Idempotency-Key': `perf-${__VU}-${__ITER}-${Date.now()}` }, JSON_HEADERS)));
  if (!check(submit, { 'submit 201': (r) => r.status === 201 })) return;
  const id = body(submit).id;
  think(0.2);

  const steps = [
    ['pick_up', 'POST', `/claims/${id}/assignment`, null],
    ['change_reserve', 'PUT', `/claims/${id}/reserve`, { amount: 5200, reason: 'Workshop quote' }],
    ['approve', 'POST', `/claims/${id}/decision`, { outcome: 'APPROVED', amount: 4000 }],
    ['settle', 'POST', `/claims/${id}/settlement`, { paymentReference: `PERF-${__VU}-${__ITER}` }],
  ];
  for (const [endpoint, method, path, payload] of steps) {
    const r = http.request(method, `${BASE}/api/v1${path}`, payload ? JSON.stringify(payload) : null,
      as(h, endpoint, JSON_HEADERS));
    if (!check(r, { [`${endpoint} 200`]: (x) => x.status === 200 })) return;
    think(0.2);
  }
}
