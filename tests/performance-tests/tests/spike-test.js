import { BREAKING_THRESHOLDS, stageThresholds, SYSTEM_TAGS } from '../config/thresholds.js';
import { userSession, setupSharedPlans, teardownSharedPlans } from '../utils/user-flow.js';
import { tagStage, toK6Stages } from '../utils/stage-tag.js';

const STAGES = [
  { duration: '1m', target: 100, name: 'warmup' },
  { duration: '1m', target: 100, name: 'before_spike' },
  { duration: '20s', target: 2000, name: 'spike_up' },
  { duration: '1m', target: 2000, name: 'spike_peak' },
  { duration: '20s', target: 100, name: 'spike_down' },
  { duration: '2m', target: 100, name: 'after_spike' },
  { duration: '30s', target: 0, name: 'ramp_down' },
];

export const options = {
  setupTimeout: '120s',
  systemTags: SYSTEM_TAGS,
  stages: toK6Stages(STAGES),
  thresholds: stageThresholds(STAGES, BREAKING_THRESHOLDS),
  userAgent: 'K6-SpikeTest/1.0',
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
