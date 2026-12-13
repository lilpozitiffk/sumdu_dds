import { STRESS_THRESHOLDS } from '../config/endpoints.js';
import { userSession } from '../utils/user-flow.js';

export const options = {
  stages: [
    { duration: '2m', target: 100 },
    { duration: '2m', target: 200 },
    { duration: '2m', target: 400 },
    { duration: '2m', target: 600 },
    { duration: '10m', target: 0 },
  ],
  thresholds: STRESS_THRESHOLDS,
  userAgent: 'K6-StressTest/1.0',
};

export default function () {
  userSession();
}
