export const THINK = { scale: Number(__ENV.THINK_SCALE || 1) };

export function useThinkScale(defaultScale) {
  if (!__ENV.THINK_SCALE) {
    THINK.scale = defaultScale;
  }
}
