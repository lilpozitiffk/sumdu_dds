import { LOAD_THRESHOLDS, SYSTEM_TAGS } from '../config/thresholds.js';
import { userSession, setupSharedPlans, teardownSharedPlans } from '../utils/user-flow.js';

const USERS = Number(__ENV.USERS || 100);

export const options = {
  setupTimeout: '120s',
  systemTags: SYSTEM_TAGS,
  stages: [
    { duration: '5m', target: USERS },
    { duration: '10m', target: USERS },
    { duration: '5m', target: 0 },
  ],
  thresholds: LOAD_THRESHOLDS,
  userAgent: 'K6-LoadTest/1.0',
};

export function setup() {
  return setupSharedPlans();
}

export default function (data) {
  userSession(data);
}

export function teardown(data) {
  teardownSharedPlans(data);
}
