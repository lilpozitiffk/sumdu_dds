import exec from 'k6/execution';

function seconds(duration) {
  const m = String(duration).match(/^(\d+)(s|m|h)$/);
  const n = Number(m[1]);
  return m[2] === 'h' ? n * 3600 : m[2] === 'm' ? n * 60 : n;
}

export function toK6Stages(stages) {
  return stages.map((s) => ({ duration: s.duration, target: s.target }));
}

export function tagStage(stages) {
  const elapsed = (Date.now() - exec.scenario.startTime) / 1000;
  let end = 0;
  let name = stages[stages.length - 1].name;
  for (const s of stages) {
    end += seconds(s.duration);
    if (elapsed < end) {
      name = s.name;
      break;
    }
  }
  exec.vu.metrics.tags.stage = name;
}
