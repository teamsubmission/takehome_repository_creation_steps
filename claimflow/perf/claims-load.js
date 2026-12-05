// k6 load test: 50 concurrent users browsing the claims queue and opening claims.
// Run: make perf   (or: k6 run -e BASE_URL=http://localhost:8080 perf/claims-load.js)
import http from 'k6/http';
import { check, sleep } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';

export const options = {
  scenarios: {
    staff_browsing: { executor: 'constant-vus', vus: 50, duration: __ENV.DURATION || '60s' },
  },
  thresholds: {
    'http_req_duration{endpoint:list}': ['p(95)<300'],
    'http_req_duration{endpoint:detail}': ['p(95)<300'],
    http_req_failed: ['rate<0.01'],
  },
};

const STAFF = ['Catherine Yeo', 'Daniel Ong', 'Farah Ismail', 'Kelvin Ho', 'Sophie Walker', 'Rizky Pratama'];
const STATUSES = ['', 'SUBMITTED', 'UNDER_REVIEW', 'AWAITING_INFORMATION', 'APPROVED'];
const SORTS = ['reportedAt,desc', 'reserve,desc', 'updatedAt,desc', 'claimNumber,asc'];

function json(res) {
  return JSON.parse(res.body);
}

export function setup() {
  const users = json(http.get(`${BASE}/api/v1/dev/users`));
  const tokens = STAFF.map((name) => {
    const user = users.find((u) => u.name === name);
    return json(http.post(`${BASE}/api/v1/dev/token`, JSON.stringify({ userId: user.id }),
      { headers: { 'Content-Type': 'application/json' } })).accessToken;
  });
  const regional = { headers: { Authorization: `Bearer ${tokens[0]}` } };
  const ids = [];
  for (let page = 0; page < 3; page++) {
    json(http.get(`${BASE}/api/v1/claims?size=100&page=${page}`, regional)).content.forEach((c) => ids.push(c.id));
  }
  return { tokens, ids };
}

export default function (data) {
  // Regional manager token can open any claim; others browse their own market's queue.
  const token = data.tokens[__VU % data.tokens.length];
  const auth = { headers: { Authorization: `Bearer ${token}` } };
  const status = STATUSES[Math.floor(Math.random() * STATUSES.length)];
  const sort = SORTS[Math.floor(Math.random() * SORTS.length)];
  const list = http.get(`${BASE}/api/v1/claims?size=20&sort=${sort}${status ? `&status=${status}` : ''}`,
    Object.assign({ tags: { endpoint: 'list' } }, auth));
  check(list, { 'list 200': (r) => r.status === 200 });

  const regional = { headers: { Authorization: `Bearer ${data.tokens[0]}` }, tags: { endpoint: 'detail' } };
  const id = data.ids[Math.floor(Math.random() * data.ids.length)];
  const detail = http.get(`${BASE}/api/v1/claims/${id}`, regional);
  check(detail, { 'detail 200': (r) => r.status === 200 });

  sleep(0.5);
}
