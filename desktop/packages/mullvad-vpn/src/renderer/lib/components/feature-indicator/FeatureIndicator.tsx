import styled, { css, keyframes } from 'styled-components';

import { colors, Radius } from '../../foundations';
import { BorderBeam } from '../border-beam';
import { FeatureIndicatorIcon, FeatureIndicatorText } from './components';
import { FeatureIndicatorProvider } from './FeatureIndicatorContext';

export type FeatureIndicatorProps = {
  variant?: 'primary' | 'transparent';
  status?: 'loading' | 'loaded';
} & React.ComponentPropsWithRef<'button'>;

const styles = {
  radius: Radius.radius4,
  variants: {
    primary: {
      backgroundColor: colors.blue10,
      borderColor: colors.blue,
      borderColorHover: colors.whiteAlpha80,
      borderColorPressed: colors.white,
    },
    transparent: {
      backgroundColor: 'transparent',
      borderColor: 'transparent',
      borderColorHover: 'transparent',
      borderColorPressed: 'transparent',
    },
  },
};

const StyledFeatureIndicator = styled.div`
  --border-radius: ${Radius.radius8};
  --z-index: 5;
  --z-index-border: 4;
  --gradient-colors: transparent, rgba(84, 113, 143, 1);
  --gradient: conic-gradient(from var(--gradient-angle), var(--gradient-colors));

  position: relative;
  display: flex;
  width: fit-content;

  border-radius: var(--border-radius);
`;

const highlight = keyframes`
  0%   { box-shadow: var(--inset-border); }
  10%  { box-shadow: var(--inset-border-highlight); }
  55%  { box-shadow: var(--inset-border-highlight); }
  100%  { box-shadow: var(--inset-border); }
`;

const StyledButton = styled.button<{
  $variant: FeatureIndicatorProps['variant'];
  $clickable?: boolean;
  $status?: FeatureIndicatorProps['status'];
}>`
  ${({ $variant: variantProp = 'primary', $clickable, $status }) => {
    const variant = styles.variants[variantProp];
    return css`
      --border-width: 1px;
      --inset-border: inset 0 0 0 0 transparent;
      --inset-border-highlight: inset 0 0 0 2px ${colors.white};

      z-index: var(--z-index);
      display: flex;
      align-items: center;
      gap: 2px;

      padding: 2px 8px;

      background: ${variant.backgroundColor};
      box-shadow: var(--inset-border);

      &&:not(:disabled) {
        border: var(--border-width) solid ${variant.borderColor};

        ${() => {
          if ($status === 'loaded') {
            return css`
              // Highlight once, then revert.
              animation: ${highlight} 1.3s linear 1 alternate;
            `;
          }
          return null;
        }}
      }

      border-radius: var(--border-radius);

      ${() => {
        if ($clickable) {
          return css`
            &&:not(:disabled):hover {
              border-color: ${variant.borderColorHover};
            }
            &&:not(:disabled):active {
              border-color: ${variant.borderColorPressed};
            }
          `;
        }
        return null;
      }}

      &&:focus-visible {
        outline: 2px solid ${colors.white};
        outline-offset: -2px;
      }
    `;
  }}
`;

function FeatureIndicator({
  ref,
  variant,
  children,
  disabled,
  status,
  style,
  onClick,
  ...props
}: FeatureIndicatorProps) {
  const clickable = !disabled && !!onClick;

  const indicator = (
    <StyledFeatureIndicator>
      <StyledButton
        ref={ref}
        $variant={variant}
        $clickable={clickable}
        $status={status}
        disabled={disabled}
        onClick={onClick}
        {...props}>
        {children}
      </StyledButton>
    </StyledFeatureIndicator>
  );
  return (
    <FeatureIndicatorProvider disabled={disabled}>
      {status === 'loading' ? (
        <BorderBeam duration={3} beamLength={100} segments={40}>
          {indicator}
        </BorderBeam>
      ) : (
        indicator
      )}
    </FeatureIndicatorProvider>
  );
}

const FeatureIndicatorNamespace = Object.assign(FeatureIndicator, {
  Icon: FeatureIndicatorIcon,
  Text: FeatureIndicatorText,
});

export { FeatureIndicatorNamespace as FeatureIndicator };
