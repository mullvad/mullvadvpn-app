import React from 'react';

import { LocationType } from '../../../features/locations/types';
import type { LocationSelectorItemType } from '../../../lib/components/location-selector/types';
import { useHistory } from '../../../lib/history';
import { useLocationInvalidReason } from './hooks';

type TransitionState = 'idle' | 'transitioningOut' | 'transitioningIn';

type SelectLocationViewContextProps = Omit<SelectLocationViewProviderProps, 'children'> & {
  locationType: LocationType;
  setLocationType: (locationType: LocationType) => void;
  searchTerm: string;
  setSearchTerm: (value: string) => void;
  isolatedItem: LocationSelectorItemType | undefined;
  setIsolatedItem: (value: LocationSelectorItemType | undefined) => void;
  isLocationSelectorExpanded: boolean;
  setIsLocationSelectorExpanded: (value: boolean) => void;
  transitionState: TransitionState;
  setTransitionState: (value: TransitionState) => void;
  invalidReason: {
    entry: string | undefined;
    exit: string | undefined;
  };
};

const SelectLocationViewContext = React.createContext<SelectLocationViewContextProps | undefined>(
  undefined,
);

export const useSelectLocationViewContext = (): SelectLocationViewContextProps => {
  const context = React.useContext(SelectLocationViewContext);
  if (!context) {
    throw new Error(
      'useSelectLocationViewContext must be used within a SelectLocationViewProvider',
    );
  }
  return context;
};

type SelectLocationViewProviderProps = React.PropsWithChildren;

export function SelectLocationViewProvider({ children }: SelectLocationViewProviderProps) {
  const history = useHistory();
  const initialLocationType = history.location.state.options?.find(
    (option) => option.type === 'select-location-view-location-type',
  );

  const [locationTypeState, setLocationTypeState] = React.useState<LocationType>(
    initialLocationType?.locationType ?? 'exit',
  );

  const [isolatedItem, setIsolatedItem] = React.useState<LocationSelectorItemType | undefined>(
    undefined,
  );

  const [searchTerm, stateSetSearchTerm] = React.useState('');
  const setSearchTerm = React.useCallback((value: string) => {
    React.startTransition(() => {
      stateSetSearchTerm(value);
    });
  }, []);

  const [isLocationSelectorExpanded, setIsLocationSelectorExpanded] = React.useState(true);
  const [transitionState, setTransitionState] = React.useState<TransitionState>('idle');

  const setLocationType = React.useCallback(
    (value: LocationType) => {
      React.startTransition(() => {
        setLocationTypeState(value);
      });
    },
    [setLocationTypeState],
  );

  const invalidReasonEntry = useLocationInvalidReason('entry');
  const invalidReasonExit = useLocationInvalidReason('exit');

  const value = React.useMemo(
    () => ({
      locationType: locationTypeState,
      setLocationType,
      searchTerm,
      setSearchTerm,
      isolatedItem,
      setIsolatedItem,
      isLocationSelectorExpanded,
      setIsLocationSelectorExpanded,
      transitionState,
      setTransitionState,
      invalidReason: {
        entry: invalidReasonEntry,
        exit: invalidReasonExit,
      },
    }),
    [
      locationTypeState,
      setLocationType,
      searchTerm,
      setSearchTerm,
      isolatedItem,
      isLocationSelectorExpanded,
      transitionState,
      invalidReasonEntry,
      invalidReasonExit,
    ],
  );

  return (
    <SelectLocationViewContext.Provider value={value}>
      {children}
    </SelectLocationViewContext.Provider>
  );
}
