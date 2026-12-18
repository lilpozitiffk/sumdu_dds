import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { BASE_URL, DEFAULT_HEADERS } from '../config/endpoints.js';

const USERS = Number(__ENV.USERS || 50);
const PLANS = Number(__ENV.PLANS || 5);
const DURATION = __ENV.DURATION || '2m';

const conflicts = new Counter('isolation_conflicts');
const versionConflicts = new Counter('version_conflicts');
const serverErrors = new Counter('isolation_server_errors');
const committed = new Counter('isolation_committed_writes');
const conflictRate = new Rate('isolation_conflict_rate');

http.setResponseCallback(http.expectedStatuses(200, 201, 204, 409));

export const options = {
  setupTimeout: '60s',
  scenarios: {
    contention: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '20s', target: USERS },
        { duration: DURATION, target: USERS },
        { duration: '10s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
  },
  userAgent: 'K6-IsolationTest/1.0',
};

const params = (type, name) => ({ headers: DEFAULT_HEADERS, tags: { type, name } });

export function setup() {
  const ids = [];
  for (let i = 0; i < PLANS; i++) {
    const res = http.post(`${BASE_URL}/api/travel-plans`, JSON.stringify({
      title: `Isolation plan ${i + 1}`,
      start_date: '2027-06-01',
      end_date: '2027-06-20',
      budget: 1000,
      currency: 'EUR',
    }), params('write', 'create plan'));
    check(res, { 'plan created': (r) => r.status === 201 });
    ids.push(res.json('id'));
  }
  return { ids };
}

function record(res) {
  if (res.status === 409 && String(res.body).includes('current_version')) {
    versionConflicts.add(1);
    conflictRate.add(0);
  } else if (res.status === 409) {
    conflicts.add(1);
    conflictRate.add(1);
  } else if (res.status >= 500) {
    serverErrors.add(1);
    conflictRate.add(0);
  } else {
    committed.add(1);
    conflictRate.add(0);
  }
}

export default function (data) {
  const id = data.ids[Math.floor(Math.random() * data.ids.length)];

  const plan = http.get(`${BASE_URL}/api/travel-plans/${id}`, params('read', 'get plan'));
  check(plan, { 'plan read': (r) => r.status === 200 });
  if (plan.status !== 200) {
    return;
  }

  const day = 1 + Math.floor(Math.random() * 18);
  const location = http.post(`${BASE_URL}/api/travel-plans/${id}/locations`, JSON.stringify({
    name: `Stop ${__VU}-${__ITER}`,
    arrival_date: `2027-06-${String(day).padStart(2, '0')}T10:00:00Z`,
    departure_date: `2027-06-${String(day + 1).padStart(2, '0')}T10:00:00Z`,
    budget: 50,
  }), params('write', 'add location'));
  record(location);

  const update = http.put(`${BASE_URL}/api/travel-plans/${id}`, JSON.stringify({
    title: `Isolation plan ${__VU}-${__ITER}`,
    budget: 1000 + __ITER,
    version: plan.json('version'),
  }), params('write', 'update plan'));
  record(update);

  sleep(0.1 + Math.random() * 0.2);
}

export function teardown(data) {
  for (const id of data.ids) {
    http.del(`${BASE_URL}/api/travel-plans/${id}`, null, params('write', 'delete plan'));
  }
}
