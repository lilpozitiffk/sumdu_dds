import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Trend } from 'k6/metrics';
import { BASE_URL, DEFAULT_HEADERS } from '../config/endpoints.js';

const USERS = Number(__ENV.USERS || 100);
const PLANS = Number(__ENV.PLANS || 200);
const DURATION = __ENV.DURATION || '3m';
const WRITE_SHARE = Number(__ENV.WRITE_SHARE || 0.1);

const staleReads = new Counter('stale_reads');
const planRead = new Trend('plan_read_duration', true);

export const options = {
  setupTimeout: '120s',
  scenarios: {
    readers: {
      executor: 'ramping-vus',
      startVUs: 0,
      stages: [
        { duration: '30s', target: USERS },
        { duration: DURATION, target: USERS },
        { duration: '10s', target: 0 },
      ],
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    stale_reads: ['count==0'],
  },
  userAgent: 'K6-CacheTest/1.0',
};

const params = (type, name) => ({ headers: DEFAULT_HEADERS, tags: { type, name } });

export function setup() {
  const ids = [];
  for (let i = 0; i < PLANS; i++) {
    const plan = http.post(`${BASE_URL}/api/travel-plans`, JSON.stringify({
      title: `Cache plan ${i + 1}`,
      start_date: '2027-07-01',
      end_date: '2027-07-10',
      budget: 800,
      currency: 'EUR',
    }), params('write', 'create plan'));
    const id = plan.json('id');
    for (let j = 0; j < 2; j++) {
      http.post(`${BASE_URL}/api/travel-plans/${id}/locations`, JSON.stringify({
        name: `Place ${j + 1}`,
        arrival_date: `2027-07-0${2 + j}T10:00:00Z`,
        departure_date: `2027-07-0${3 + j}T10:00:00Z`,
      }), params('write', 'add location'));
    }
    ids.push(id);
  }
  return { ids };
}

function pick(ids) {
  const hot = Math.max(1, Math.floor(ids.length * 0.2));
  if (Math.random() < 0.8) {
    return ids[Math.floor(Math.random() * hot)];
  }
  return ids[hot + Math.floor(Math.random() * (ids.length - hot))];
}

export default function (data) {
  const id = pick(data.ids);
  const res = http.get(`${BASE_URL}/api/travel-plans/${id}`, params('read', 'get plan'));
  planRead.add(res.timings.duration);
  check(res, { 'plan read': (r) => r.status === 200 });

  if (res.status === 200 && Math.random() < WRITE_SHARE) {
    const update = http.put(`${BASE_URL}/api/travel-plans/${id}`, JSON.stringify({
      budget: 800 + __ITER,
      version: res.json('version'),
    }), Object.assign(params('write', 'update plan'), { responseCallback: http.expectedStatuses(200, 409) }));
    if (update.status === 200) {
      const after = http.get(`${BASE_URL}/api/travel-plans/${id}`, params('read', 'get plan'));
      planRead.add(after.timings.duration);
      const fresh = after.status === 200 && after.json('version') >= update.json('version');
      check(after, { 'read after update is fresh': () => fresh });
      if (!fresh) {
        staleReads.add(1);
      }
    }
  }

  sleep(0.2 + Math.random() * 0.3);
}

export function teardown(data) {
  for (const id of data.ids) {
    http.del(`${BASE_URL}/api/travel-plans/${id}`, null, params('write', 'delete plan'));
  }
}
