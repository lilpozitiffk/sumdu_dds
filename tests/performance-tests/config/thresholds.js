export const TARGET_P95 = Number(__ENV.TARGET_P95 || 200);

export const LOAD_THRESHOLDS = {
  'http_req_duration': [`p(95)<${TARGET_P95}`],
  'http_req_duration{type:read}': [`p(95)<${TARGET_P95}`],
  'http_req_duration{type:write}': [`p(95)<${TARGET_P95}`],
  'http_req_failed': ['rate<0.01'],
  'checks': ['rate>0.95'],
  'version_conflicts': ['count>0'],
  'conflict_retry_success': ['rate>0.8'],
};

export const BREAKING_THRESHOLDS = {
  'http_req_duration': [`p(95)<${TARGET_P95}`],
  'http_req_failed': ['rate<0.01'],
  'version_conflicts': ['count>0'],
};

export function stageThresholds(stages, base) {
  const result = { ...base };
  for (const name of stages.map((s) => s.name)) {
    result[`http_req_duration{stage:${name}}`] = [`p(95)<${TARGET_P95}`];
    result[`http_req_failed{stage:${name}}`] = ['rate<0.01'];
  }
  return result;
}

export const SYSTEM_TAGS = ['status', 'method', 'name', 'group', 'check', 'error', 'error_code', 'scenario', 'expected_response'];
