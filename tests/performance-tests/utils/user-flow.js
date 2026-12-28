import { group } from 'k6';
import { THINK_TIME } from '../config/endpoints.js';
import { THINK } from '../config/think.js';
import {
  checkHealth,
  listTravelPlans,
  getTravelPlan,
  createTravelPlan,
  addLocation,
  updateLocation,
  updateTravelPlan,
  thinkTime,
} from './api-client.js';
import {
  generateTravelPlan,
  generateLocationWithDates,
  generateTravelPlanUpdate,
} from './data-generator.js';
import {
  collaborativeSession,
  setupSharedPlans,
  teardownSharedPlans,
} from './shared-plans.js';

export { setupSharedPlans, teardownSharedPlans };

function pause() {
  thinkTime(THINK_TIME.MIN * THINK.scale, THINK_TIME.MAX * THINK.scale);
}

export function browseSession() {
  group('browse', function () {
    const plans = listTravelPlans();
    pause();
    if (!plans || plans.length === 0) {
      return;
    }
    const count = Math.min(plans.length, 1 + Math.floor(Math.random() * 2));
    for (let i = 0; i < count; i++) {
      const plan = plans[Math.floor(Math.random() * plans.length)];
      getTravelPlan(plan.id);
      pause();
    }
  });
}

export function planningSession() {
  group('planning', function () {
    const plan = createTravelPlan(generateTravelPlan());
    if (!plan) {
      return;
    }
    pause();

    const locations = [];
    const count = 2 + Math.floor(Math.random() * 3);
    for (let i = 0; i < count; i++) {
      const location = addLocation(plan.id, generateLocationWithDates(30 + i));
      if (location) {
        locations.push(location);
      }
      pause();
    }

    const full = getTravelPlan(plan.id);
    pause();

    if (full && full.locations && full.locations.length > 0) {
      const location = full.locations[0];
      updateLocation(location.id, {
        notes: 'Tickets booked',
        budget: 120.5,
        version: location.version,
      });
      pause();
    }

    updateTravelPlan(plan.id, generateTravelPlanUpdate(plan.version));
    pause();
  });
}

const BROWSE_SHARE = Number(__ENV.BROWSE_SHARE || 0.6);
const SHARED_EDIT_SHARE = Number(__ENV.SHARED_EDIT_SHARE || 0.15);

export function userSession(data) {
  if (Math.random() < 0.1) {
    checkHealth();
  }
  const roll = Math.random();
  if (roll < BROWSE_SHARE) {
    browseSession();
  } else if (roll < BROWSE_SHARE + SHARED_EDIT_SHARE) {
    collaborativeSession(data);
  } else {
    planningSession();
  }
}
