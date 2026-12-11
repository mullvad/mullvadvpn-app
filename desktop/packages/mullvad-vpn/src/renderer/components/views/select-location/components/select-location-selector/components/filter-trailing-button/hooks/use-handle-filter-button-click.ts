import React from 'react';

import { RoutePath } from '../../../../../../../../../shared/routes';
import { useHistory } from '../../../../../../../../lib/history';
import { useFilterTrailingButtonContext } from '../FilterTrailingButtonContext';

export function useHandleFilterButtonClick() {
  const { type } = useFilterTrailingButtonContext();
  const history = useHistory();
  const { location } = history;
  const { state } = location;

  const handleFilterButtonClick = React.useCallback(() => {
    const locationType = type === 'automaticEntry' ? 'entry' : type;

    // Add option to current location to start on the correct location type
    // when going back to this view.
    history.replace(location, {
      ...state,
      options: [
        {
          type: 'select-location-view-location-type',
          locationType,
        },
      ],
    });
    history.push(RoutePath.filter, {
      options: [
        {
          type: 'filter-view-location-type',
          locationType,
        },
      ],
    });
  }, [history, location, state, type]);

  return handleFilterButtonClick;
}
