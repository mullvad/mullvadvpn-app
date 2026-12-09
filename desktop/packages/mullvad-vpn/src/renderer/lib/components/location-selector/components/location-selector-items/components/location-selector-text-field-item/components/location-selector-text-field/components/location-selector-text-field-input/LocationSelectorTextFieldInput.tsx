import { motion } from 'motion/react';
import React from 'react';
import styled, { css } from 'styled-components';

import { colors } from '../../../../../../../../../../foundations';
import { TextField } from '../../../../../../../../../text-field';
import type { TextFieldInputProps } from '../../../../../../../../../text-field/components/text-field-input-group/components';
import { useLocationSelectorContext } from '../../../../../../../../LocationSelectorContext';
import { useIsLocationSelected } from '../../../../../../hooks';
import { useLocationSelectorTextFieldItemContext } from '../../../../LocationSelectorTextFieldItemContext';
import { LocationSelectorInputIcon } from './components';

export type LocationSelectorTextFieldInputProps = TextFieldInputProps;

export const StyledLocationSelectorTextFieldInput = styled.div`
  display: flex;
  flex: 1;
`;

export const StyledLocationSelectorTextFieldInputInput = styled(TextField.InputGroup.Input)<{
  $selected: boolean;
}>`
  ${({ $selected }) => {
    return css`
      background-color: ${colors.darkerBlue10};

      ${() => {
        if ($selected) {
          return css`
            background-color: ${colors.blue40};
          `;
        }
        return null;
      }}
    `;
  }}
`;

export const StyledInputAnimationContainer = styled(motion.div)`
  display: flex;
  flex: 1;
`;

export function LocationSelectorTextFieldInput({
  onFocus,
  ...props
}: LocationSelectorTextFieldInputProps) {
  const { inputRef, id, focusInsideTrigger } = useLocationSelectorTextFieldItemContext();
  const { onSelectedItemChange } = useLocationSelectorContext();

  const handleFocus = React.useCallback(
    (event: React.FocusEvent<HTMLInputElement>) => {
      onSelectedItemChange?.(id);
      onFocus?.(event);
      // We use `event.currentTarget` here since ref
      // will be `null` when this is triggered via autofocus.
      event.currentTarget.select();
    },
    [id, onFocus, onSelectedItemChange],
  );

  const selected = useIsLocationSelected(id);
  const tabIndex = focusInsideTrigger ? 0 : -1;

  // Hide input from screen readers until focused. If not hidden, screen
  // readers will automatically focus the input when navigating through the page,
  // triggering the change from showing entry and exit locations.
  const ariaHidden = !focusInsideTrigger;

  return (
    <StyledLocationSelectorTextFieldInput>
      <LocationSelectorInputIcon />
      <StyledLocationSelectorTextFieldInputInput
        ref={inputRef}
        onFocus={handleFocus}
        tabIndex={tabIndex}
        $selected={selected}
        aria-hidden={ariaHidden}
        autoFocus={selected}
        {...props}
      />
    </StyledLocationSelectorTextFieldInput>
  );
}
