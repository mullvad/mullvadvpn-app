import { type Colors, colors } from '../../../foundations';

// Return an array of gradient colors for the border beam segments, with the first segment fully transparent and the last fully colored.
export function getGradientColors(color: Colors, segments: number) {
  return Array.from({ length: segments }).map((_, i) => {
    const transparency = 1 - i / (segments - 1);
    return `color-mix(in srgb, ${colors[color]}, transparent ${transparency * 100}%)`;
  });
}
