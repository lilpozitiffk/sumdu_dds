import { STRESS_THRESHOLDS } from '../config/endpoints.js';
import { userSession } from '../utils/user-flow.js';

export const options = {
  stages: [
    { duration: '1m', target: 100 },
    { duration: '1m', target: 100 },
    { duration: '20s', target: 2000 },
    { duration: '1m', target: 2000 },
    { duration: '20s', target: 100 },
    { duration: '2m', target: 100 },
    { duration: '30s', target: 0 },
  ],
  thresholds: STRESS_THRESHOLDS,
  userAgent: 'K6-SpikeTest/1.0',
};

export default function () {
  userSession();
}
