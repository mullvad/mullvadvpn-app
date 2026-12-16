import { motion } from 'motion/react';
import styled from 'styled-components';

import { useMeasure } from '../../../hooks';
import { type Colors, RadiusTokens } from '../../foundations';
import { getGradientColors } from './utils';

export type BorderBeamProps = {
  // Color of the border beam, will transition from transparent to this color.
  color?: Colors;
  // Radius of the border beam's corners.
  radius?: RadiusTokens;
  // Width of the border beam stroke in pixels.
  strokeWidth?: number;
  // Length of the animated beam as a percentage of the total border length.
  beamLength?: number;
  // Amount of segments in the border beam, more segments result in a smoother gradient.
  segments?: number;
  // Speed of the border beam animation in pixels per second.
  speed?: number;
} & React.PropsWithChildren;

// Get the total length of the rectangle in pixels
function getPerimeter(width: number, height: number, radius: number) {
  const straightHorizontalLength = width * 2; // Top + bottom
  const straightVerticalLength = height * 2; // Left + right

  // Add up length of the corners
  //
  // Each side shares half of the corner with the other side, i.e.
  // the vertical side has 4 "corner pieces" and the horizontal side
  // also has 4 corner pieces, 2 corner pieces make up one whole corner.
  const cornerPiecesLength = 2 * 4 * radius;

  // Calculate the circumference of the corners (which together makes a circle)
  // Circumference = diameter * PI
  const roundedCornersDiameter = 2 * radius;
  const roundedCornersCircumference = roundedCornersDiameter * Math.PI;

  const totalStraightLength =
    // Top + bottom length
    straightHorizontalLength +
    // Left + right length
    straightVerticalLength -
    // Remove corners
    cornerPiecesLength;

  return totalStraightLength + roundedCornersCircumference;
}

export const StyledBorderBeam = styled.div`
  position: relative;
  display: inline-block;
  width: fit-content;
`;

export const StyledBeamSvg = styled.svg`
  position: absolute;
  inset: 0;
  width: 100%;
  height: 100%;
  overflow: visible;
  z-index: 20;
  pointer-events: none;
`;

export function BorderBeam({
  color = 'white',
  radius = RadiusTokens.radius8,
  strokeWidth = 2,
  beamLength = 25,
  segments = 10,
  speed = 40,
  children,
}: BorderBeamProps) {
  const [ref, size] = useMeasure<HTMLDivElement>();
  const { width, height } = size;

  const showBeamSvg = width > 0 && height > 0;

  const perimeter = getPerimeter(width, height, parseInt(radius));
  const duration = perimeter / speed;

  const beamLengthFraction = beamLength / 100;
  const segmentLengthFraction = beamLengthFraction / segments;

  const gradientColors = getGradientColors(color, segments);

  return (
    <StyledBorderBeam ref={ref}>
      {children}
      {/* Generate border beam segments */}
      {showBeamSvg && (
        <StyledBeamSvg viewBox={`0 0 ${width} ${height}`} aria-hidden>
          {Array.from({ length: segments }).map((_, i) => {
            // Offset by segment index.
            const segmentOffset = i * segmentLengthFraction;
            return (
              <motion.rect
                key={i}
                width={width - strokeWidth}
                height={height - strokeWidth}
                // Center the rectangle within the SVG.
                x={strokeWidth / 2}
                y={strokeWidth / 2}
                rx={radius}
                fill="none"
                stroke={gradientColors[i]}
                strokeWidth={strokeWidth}
                pathLength={segmentLengthFraction}
                initial={{
                  pathLength: segmentLengthFraction,
                  pathSpacing: 1 - segmentLengthFraction,
                  pathOffset: segmentOffset,
                }}
                animate={{
                  // Animate segment to move "one lap" around the border.
                  pathOffset: segmentOffset + 1,
                }}
                transition={{
                  duration,
                  ease: 'linear',
                  repeat: Infinity,
                }}
              />
            );
          })}
        </StyledBeamSvg>
      )}
    </StyledBorderBeam>
  );
}
