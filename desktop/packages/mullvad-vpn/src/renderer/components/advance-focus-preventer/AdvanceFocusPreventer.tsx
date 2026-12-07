import React from 'react';
import styled from 'styled-components';

import { useSelector } from '../../redux/store';

const StyledAdvanceFocusPreventer = styled.div`
  position: fixed;
  width: 0;
  height: 0;
  opacity: 0;
  pointer-events: none;
  outline: 0;
`;

// This component has one purpose, and that is to handle the Electron/Chromium
// behavior which calls the "AdvanceFocus" Blink method after the app window
// is opened. On macOS this occurrs every time the application is opened from
// the menu bar tray icon.
export function AdvanceFocusPreventer() {
  const windowFocused = useSelector((state) => state.userInterface.windowFocused);

  const ref = React.useRef<HTMLDivElement>(null);

  const handleFocus = React.useCallback(() => {
    console.log('handle focus');
    ref.current?.setAttribute('tabIndex', '-1');
    ref.current?.blur();
  }, []);

  React.useEffect(() => {
    if (!windowFocused && document.activeElement === document.body) {
      console.log('set tabIndex 0');
      ref.current?.setAttribute('tabIndex', '0');
    } else {
      console.log('set tabIndex -1');
      ref.current?.setAttribute('tabIndex', '-1');
    }
  }, [windowFocused]);

  return (
    <StyledAdvanceFocusPreventer aria-hidden="true" ref={ref} onFocus={handleFocus} tabIndex={0} />
  );
}
