import { LOAD_THRESHOLDS, SYSTEM_TAGS } from '../config/thresholds.js';
import { userSession, setupSharedPlans, teardownSharedPlans } from '../utils/user-flow.js';

export const options = {
  setupTimeout: '120s',
  systemTags: SYSTEM_TAGS,
  stages: [
    { duration: '2m', target: 100 },
    { duration: '26m', target: 100 },
    { duration: '2m', target: 0 },
  ],
  thresholds: LOAD_THRESHOLDS,
  userAgent: 'K6-EnduranceTest/1.0',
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
