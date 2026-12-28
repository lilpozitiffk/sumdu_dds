import { BREAKING_THRESHOLDS, stageThresholds, SYSTEM_TAGS } from '../config/thresholds.js';
import { userSession, setupSharedPlans, teardownSharedPlans } from '../utils/user-flow.js';
import { tagStage, toK6Stages } from '../utils/stage-tag.js';
import { useThinkScale } from '../config/think.js';

useThinkScale(Number(__ENV.STRESS_THINK_SCALE || 0.1));

const STEP = __ENV.STEP || '2m';

const MAX_VUS = Number(__ENV.MAX_VUS || 4000);

const RAMP = [
  { duration: STEP, target: 100, name: 'vus_0100' },
  { duration: STEP, target: 250, name: 'vus_0250' },
  { duration: STEP, target: 500, name: 'vus_0500' },
  { duration: STEP, target: 1000, name: 'vus_1000' },
  { duration: STEP, target: 1500, name: 'vus_1500' },
  { duration: STEP, target: 2000, name: 'vus_2000' },
  { duration: STEP, target: 3000, name: 'vus_3000' },
  { duration: STEP, target: 4000, name: 'vus_4000' },
];

const STAGES = [
  ...RAMP.filter((s) => s.target <= MAX_VUS),
  { duration: '1m', target: 100, name: 'drop_to_0100' },
  { duration: '3m', target: 100, name: 'recovery_0100' },
  { duration: '30s', target: 0, name: 'ramp_down' },
];

export const options = {
  setupTimeout: '120s',
  systemTags: SYSTEM_TAGS,
  stages: toK6Stages(STAGES),
  thresholds: stageThresholds(STAGES, BREAKING_THRESHOLDS),
  userAgent: 'K6-StressTest/1.0',
};

export function setup() {
  return setupSharedPlans();
}

export default function (data) {
  tagStage(STAGES);
  userSession(data);
}

export function teardown(data) {
  teardownSharedPlans(data);
}
