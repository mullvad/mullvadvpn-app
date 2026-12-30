import React from 'react';
import styled from 'styled-components';

import { useSelector } from '../../redux/store';

const StyledPreventWindowInitialFocus = styled.div`
  position: fixed;
  width: 0;
  height: 0;
  opacity: 0;
  pointer-events: none;
  outline: 0;
`;

// This component has one purpose, and that is to handle the Electron/Chromium
// behavior which calls the "AdvanceFocus" Blink method after the app window
// is opened.
//
// We prevent this by having a div HTML element high up in the DOM to be the first
// focusable element on the page, so when "AdvanceFocus" is looking for the
// element to receive initial focus, this element will receive focus, and then
// immediately yield it back to the HTML body element.
//
// However, immediately when the window has received focus we remove the div HTML
// element from being focusable, as by the time the useEffect will be called the
// focus has already been placed on the div HTML element if "AdvanceFocus" was
// called, and if it wasn't called we'll remove it either way.
//
// When the app loses focus, we'll make the div HTML element focusable again to
// prepare for the next time the app receives focus.
//
// On macOS when the app is pinned to the menu bar this process occurs every time
// the application is opened from the menu bar tray icon. This is due to the use of
// `app.dock.hide()` which causes macOS to treat the window differently. When in
// this mode, macOS resets the window's focus target when the app is hidden. When
// the app is shown again, this causes the initial focus to be delegated to the
// first focusable element.
export function PreventWindowInitialFocus() {
  const windowFocused = useSelector((state) => state.userInterface.windowFocused);

  const ref = React.useRef<HTMLDivElement>(null);

  const handleFocus = React.useCallback(() => {
    ref.current?.setAttribute('tabIndex', '-1');
    ref.current?.blur();
  }, []);

  React.useEffect(() => {
    if (!windowFocused) {
      ref.current?.setAttribute('tabIndex', '0');
      return;
    }

    // Set up listeners to detect when a user interacts with the app
    // and take the extra div HTML element out of the tab order.
    //
    // This is needed in case "AdvanceFocus" is never called, which is
    // the case on all platforms when using an unpinned window. When a
    // pinned window is used "AdvanceFocus" is only called on macOS.
    //
    // However, when the app is run in development mode with devtools
    // attached then "AdvanceFocus" will be called, regardless of platform
    // and whether the app is pinned or not.
    const removeFocusable = () => ref.current?.setAttribute('tabIndex', '-1');

    // We need to capture interactions to ensure we grab them before they can be prevented
    // in order to take the div HTML element out of the tab order before the focus can be
    // moved.
    window.addEventListener('pointerdown', removeFocusable, true);
    window.addEventListener('keydown', removeFocusable, true);

    return () => {
      window.removeEventListener('pointerdown', removeFocusable, true);
      window.removeEventListener('keydown', removeFocusable, true);
    };
  }, [windowFocused]);

  return (
    <StyledPreventWindowInitialFocus
      aria-hidden="true"
      ref={ref}
      onFocus={handleFocus}
      tabIndex={0}
    />
  );
}
