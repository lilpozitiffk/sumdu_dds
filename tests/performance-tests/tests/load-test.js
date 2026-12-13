import { DEFAULT_THRESHOLDS } from '../config/endpoints.js';
import { userSession } from '../utils/user-flow.js';

const USERS = Number(__ENV.USERS || 100);

export const options = {
  stages: [
    { duration: '5m', target: USERS },
    { duration: '10m', target: USERS },
    { duration: '5m', target: 0 },
  ],
  thresholds: DEFAULT_THRESHOLDS,
  userAgent: 'K6-LoadTest/1.0',
};

export default function () {
  userSession();
}
