/*
 * Copyright (C) 2026 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
 *
 * Licensed under the Apache License, Version 2.0 (the "License");
 * you may not use this file except in compliance with the License.
 * You may obtain a copy of the License at
 *
 *     https://www.apache.org/licenses/LICENSE-2.0
 *
 * Unless required by applicable law or agreed to in writing, software
 * distributed under the License is distributed on an "AS IS" BASIS,
 * WITHOUT WARRANTIES OR CONDITIONS OF ANY KIND, either express or implied.
 * See the License for the specific language governing permissions and
 * limitations under the License.
 *
 * SPDX-License-Identifier: Apache-2.0
 * License-Filename: LICENSE
 */

// @vitest-environment jsdom

import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';

import { ConfirmDialog } from '@/components/confirm-dialog';

const ConfirmDialogHarness = ({
  onConfirm,
}: {
  onConfirm: () => Promise<void>;
}) => {
  const [open, setOpen] = useState(true);

  return (
    <ConfirmDialog
      open={open}
      onOpenChange={setOpen}
      title='Change the role?'
      confirmLabel='Change role'
      onConfirm={onConfirm}
    />
  );
};

describe('ConfirmDialog', () => {
  it('stays open while the change is made and closes when it succeeds', async () => {
    const user = userEvent.setup();
    let finish: () => void = () => {};
    const onConfirm = vi.fn(
      () => new Promise<void>((resolve) => (finish = resolve))
    );
    render(<ConfirmDialogHarness onConfirm={onConfirm} />);

    await user.click(screen.getByRole('button', { name: 'Change role' }));

    expect(onConfirm).toHaveBeenCalledOnce();
    expect(screen.getByRole('alertdialog')).toBeVisible();
    expect(screen.getByRole('button', { name: 'Change role' })).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Cancel' })).toBeDisabled();

    finish();

    await waitFor(() =>
      expect(screen.queryByRole('alertdialog')).not.toBeInTheDocument()
    );
  });

  it('stays open when the change fails', async () => {
    const user = userEvent.setup();
    const onConfirm = vi.fn().mockRejectedValue(new Error('Failed'));
    render(<ConfirmDialogHarness onConfirm={onConfirm} />);

    await user.click(screen.getByRole('button', { name: 'Change role' }));

    await waitFor(() =>
      expect(screen.getByRole('button', { name: 'Change role' })).toBeEnabled()
    );
    expect(screen.getByRole('alertdialog')).toBeVisible();
  });
});
