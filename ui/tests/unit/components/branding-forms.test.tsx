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

import { QueryClient, QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { getServerSettingByKeyQueryKey } from '@/api/@tanstack/react-query.gen';
import { getServerSettingByKey, setServerSettingByKey } from '@/api/sdk.gen';
import { ProductNameForm } from '@/routes/admin/content-management/branding/-components/product-name-form';

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getServerSettingByKey: vi.fn(),
  setServerSettingByKey: vi.fn(),
}));

// The guard needs a router, which these tests of the form itself do without.
vi.mock('@/components/unsaved-changes-guard', () => ({
  UnsavedChangesGuard: () => null,
}));

const productNameKey = getServerSettingByKeyQueryKey({
  path: { key: 'MAIN_PRODUCT_NAME' },
});

/** Render the form with the saved product name already loaded. */
const renderProductNameForm = (value: string) => {
  const queryClient = new QueryClient({
    defaultOptions: { queries: { retry: false, staleTime: Infinity } },
  });
  queryClient.setQueryData(productNameKey, { value, isEnabled: true });

  render(
    <QueryClientProvider client={queryClient}>
      <ProductNameForm />
    </QueryClientProvider>
  );

  return queryClient;
};

// The form takes the saved setting as `values` and resets to it, which React
// Hook Form reports as fragile under React Compiler.
describe('ProductNameForm', () => {
  beforeEach(() => {
    vi.mocked(getServerSettingByKey).mockReset();
    vi.mocked(setServerSettingByKey).mockReset();
  });

  it('restores the saved product name on reset', async () => {
    const user = userEvent.setup();
    renderProductNameForm('Saved Name');
    const input = screen.getByRole('textbox');

    await user.clear(input);
    await user.type(input, 'Edited Name');
    expect(input).toHaveValue('Edited Name');

    await user.click(screen.getByRole('button', { name: 'Reset' }));

    expect(input).toHaveValue('Saved Name');
  });

  it('shows a product name that was loaded again', async () => {
    const queryClient = renderProductNameForm('Saved Name');

    expect(screen.getByRole('textbox')).toHaveValue('Saved Name');

    queryClient.setQueryData(productNameKey, {
      value: 'Changed Name',
      isEnabled: true,
    });

    await waitFor(() =>
      expect(screen.getByRole('textbox')).toHaveValue('Changed Name')
    );
  });

  it('starts over from the saved product name, even when loading it again fails', async () => {
    const user = userEvent.setup();
    renderProductNameForm('Saved Name');
    const input = screen.getByRole('textbox');
    const reset = screen.getByRole('button', { name: 'Reset' });
    await user.type(input, ' edited');

    let answer: (value: unknown) => void = () => {};
    vi.mocked(setServerSettingByKey).mockReturnValue(
      new Promise<never>((resolve) => {
        answer = resolve as (value: unknown) => void;
      })
    );
    vi.mocked(getServerSettingByKey).mockRejectedValue(new Error('Offline'));
    await user.click(screen.getByRole('button', { name: 'Save' }));

    // The form starts over from the saved setting afterwards, which would replace edits made
    // or undone meanwhile.
    expect(input).toBeDisabled();
    expect(reset).toBeDisabled();

    answer({ data: undefined });

    await waitFor(() => expect(input).toBeEnabled());
    await waitFor(() => expect(getServerSettingByKey).toHaveBeenCalled());
    expect(input).toHaveValue('Saved Name edited');

    // Reset now goes back to the saved product name, not to the one before saving.
    await user.clear(input);
    await user.click(reset);

    expect(input).toHaveValue('Saved Name edited');
  });
});
