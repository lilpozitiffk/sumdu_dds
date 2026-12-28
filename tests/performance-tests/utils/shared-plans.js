import http from 'k6/http';
import { check, sleep } from 'k6';
import { Counter, Rate } from 'k6/metrics';
import { BASE_URL, DEFAULT_HEADERS, THINK_TIME } from '../config/endpoints.js';
import { THINK } from '../config/think.js';

const SHARED_PLANS = Number(__ENV.SHARED_PLANS || 10);
const SHARED_LOCATIONS = Number(__ENV.SHARED_LOCATIONS || 3);

export const versionConflicts = new Counter('version_conflicts');
export const versionConflictRate = new Rate('version_conflict_rate');
export const conflictRetrySuccess = new Rate('conflict_retry_success');
export const sharedUpdatesOk = new Counter('shared_updates_ok');
export const sharedVersionIncrements = new Counter('shared_version_increments');

const accepted = http.expectedStatuses(200, 201, 204, 409);

function params(type, name) {
  return { headers: DEFAULT_HEADERS, tags: { type, name }, responseCallback: accepted };
}

function readPlan(id) {
  const res = http.get(`${BASE_URL}/api/travel-plans/${id}`, params('read', 'shared plan read'));
  check(res, { 'shared plan read': (r) => r.status === 200 });
  if (res.status !== 200) {
    return null;
  }
  return res.json();
}

function day(offset) {
  const d = new Date(Date.UTC(2027, 5, 1 + offset, 10, 0, 0));
  return d.toISOString().replace('.000Z', 'Z');
}

export function setupSharedPlans() {
  const plans = [];
  for (let i = 0; i < SHARED_PLANS; i++) {
    const res = http.post(`${BASE_URL}/api/travel-plans`, JSON.stringify({
      title: `Group trip ${i + 1}`,
      description: 'Plan edited by several travelers at once',
      start_date: '2027-06-01',
      end_date: '2027-06-30',
      budget: 3000,
      currency: 'EUR',
      is_public: true,
    }), params('write', 'shared plan create'));
    check(res, { 'shared plan created': (r) => r.status === 201 });
    if (res.status !== 201) {
      continue;
    }
    const id = res.json('id');
    for (let j = 0; j < SHARED_LOCATIONS; j++) {
      const loc = http.post(`${BASE_URL}/api/travel-plans/${id}/locations`, JSON.stringify({
        name: `Group stop ${j + 1}`,
        arrival_date: day(j * 3),
        departure_date: day(j * 3 + 2),
        budget: 100,
      }), params('write', 'shared location create'));
      check(loc, { 'shared location created': (r) => r.status === 201 });
    }
    const plan = readPlan(id);
    if (plan) {
      plans.push({
        id,
        version: plan.version,
        locations: plan.locations.map((l) => ({ id: l.id, version: l.version })),
      });
    }
  }
  return { shared: plans };
}

function writeShared(target, version) {
  if (target.kind === 'plan') {
    return http.put(`${BASE_URL}/api/travel-plans/${target.id}`, JSON.stringify({
      title: `Group trip edited by ${__VU}-${__ITER}`,
      budget: 3000 + (__ITER % 500),
      version,
    }), params('write', 'shared plan update'));
  }
  return http.put(`${BASE_URL}/api/locations/${target.id}`, JSON.stringify({
    notes: `Changed by traveler ${__VU} at step ${__ITER}`,
    budget: 100 + (__VU % 50),
    version,
  }), params('write', 'shared location update'));
}

function currentVersion(plan, target) {
  if (target.kind === 'plan') {
    return plan.version;
  }
  const loc = plan.locations.find((l) => l.id === target.id);
  return loc ? loc.version : null;
}

function record(res) {
  const conflict = res.status === 409;
  versionConflictRate.add(conflict);
  if (conflict) {
    versionConflicts.add(1);
  }
  if (res.status === 200) {
    sharedUpdatesOk.add(1);
  }
  check(res, { 'shared update accepted or conflict': (r) => r.status === 200 || r.status === 409 });
  return conflict;
}

export function collaborativeSession(data) {
  if (!data || !data.shared || data.shared.length === 0) {
    return;
  }
  const shared = data.shared[Math.floor(Math.random() * data.shared.length)];
  const plan = readPlan(shared.id);
  if (!plan) {
    return;
  }

  let target = { kind: 'plan', id: plan.id };
  if (plan.locations.length > 0 && Math.random() < 0.5) {
    const loc = plan.locations[Math.floor(Math.random() * plan.locations.length)];
    target = { kind: 'location', id: loc.id };
  }

  const version = currentVersion(plan, target);
  sleep((THINK_TIME.MIN + Math.random() * (THINK_TIME.MAX - THINK_TIME.MIN)) * THINK.scale);

  const first = writeShared(target, version);
  if (!record(first)) {
    return;
  }

  const fresh = readPlan(shared.id);
  const retryVersion = fresh ? currentVersion(fresh, target) : null;
  if (retryVersion === null) {
    conflictRetrySuccess.add(false);
    return;
  }
  const retry = writeShared(target, retryVersion);
  record(retry);
  conflictRetrySuccess.add(retry.status === 200);
}

export function teardownSharedPlans(data) {
  if (!data || !data.shared) {
    return;
  }
  let increments = 0;
  for (const shared of data.shared) {
    const plan = readPlan(shared.id);
    if (!plan) {
      continue;
    }
    increments += plan.version - shared.version;
    for (const start of shared.locations) {
      const loc = plan.locations.find((l) => l.id === start.id);
      if (loc) {
        increments += loc.version - start.version;
      }
    }
  }
  sharedVersionIncrements.add(increments);
  for (const shared of data.shared) {
    http.del(`${BASE_URL}/api/travel-plans/${shared.id}`, null, params('write', 'shared plan delete'));
  }
}
