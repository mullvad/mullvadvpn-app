import { execFile } from 'child_process';
import { shell } from 'electron';
import * as path from 'path';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { collectLogs, send, viewLog } from '../../src/main/problem-report';

vi.mock('child_process', () => ({
  execFile: vi.fn(),
}));

vi.mock('electron', () => ({
  app: {
    getPath: vi.fn(() => '/tmp/mullvad-test'),
  },
  shell: {
    openPath: vi.fn(() => Promise.resolve('')),
  },
}));

vi.mock('../../src/main/ipc-event-channel', () => ({
  IpcMainEventChannel: {
    problemReport: {
      handleCollectLogs: vi.fn(),
      handleSendReport: vi.fn(),
      handleViewLog: vi.fn(),
    },
  },
}));

vi.mock('../../src/main/proc', () => ({
  resolveBin: vi.fn((name: string) => `/bin/${name}`),
}));

vi.mock('../../src/shared/logging', () => ({
  default: {
    error: vi.fn(),
    info: vi.fn(),
    verbose: vi.fn(),
  },
}));

describe('Problem report', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    vi.mocked(execFile).mockImplementation(((
      _file: unknown,
      _args: unknown,
      _opts: unknown,
      cb: unknown,
    ) => {
      (cb as (error: null, stdout: string, stderr: string) => void)(null, '', '');
    }) as typeof execFile);
  });

  it('should reject viewing an uncollected or traversal report ID', async () => {
    await expect(viewLog('../../etc/passwd')).rejects.toThrow('Unknown problem report ID');
    await expect(viewLog('not-a-collected-id')).rejects.toThrow('Unknown problem report ID');
    expect(shell.openPath).not.toHaveBeenCalled();
  });

  it('should reject sending an uncollected or traversal report ID', async () => {
    await expect(send('a@example.com', 'msg', '../secret')).rejects.toThrow(
      'Unknown problem report ID',
    );
    expect(execFile).not.toHaveBeenCalled();
  });

  it('should allow viewing and sending a collected report ID', async () => {
    const id = await collectLogs();
    const expectedPath = path.join('/tmp/mullvad-test', `${id}.log`);

    await viewLog(id);
    expect(shell.openPath).toHaveBeenCalledWith(expectedPath);

    await send('a@example.com', 'hello', id);
    expect(execFile).toHaveBeenLastCalledWith(
      '/bin/mullvad-problem-report',
      ['send', '--email', 'a@example.com', '--message', 'hello', '--report', expectedPath],
      { windowsHide: true },
      expect.any(Function),
    );
  });
});
