import { useCallback } from 'react';

import { messages } from '../../shared/gettext';
import { useAppContext } from '../context';
import { Button } from '../lib/components';

export function LogoutButton() {
  const { logout } = useAppContext();

  const onLogout = useCallback(async () => {
    await logout('gui-logout-button');
  }, [logout]);

  return (
    <Button color="destructive" onClick={onLogout}>
      <Button.Text>
        {
          // TRANSLATORS: Button label for logging out.
          messages.pgettext('account-view', 'Log out')
        }
      </Button.Text>
    </Button>
  );
}
