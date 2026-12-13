import { DEFAULT_THRESHOLDS } from '../config/endpoints.js';
import { userSession } from '../utils/user-flow.js';

export const options = {
  stages: [
    { duration: '2m', target: 100 },
    { duration: '26m', target: 100 },
    { duration: '2m', target: 0 },
  ],
  thresholds: DEFAULT_THRESHOLDS,
  userAgent: 'K6-EnduranceTest/1.0',
};

export default function () {
  userSession();
}
