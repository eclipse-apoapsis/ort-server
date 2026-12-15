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
import { describe, expect, it, vi } from 'vitest';

import { HelpPanel } from '@/components/help/help-panel';
import { EditRepositoryForm } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/settings/-components/edit-repository-form';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

// The guard needs a router, which these tests of the form itself do without.
vi.mock('@/components/unsaved-changes-guard', () => ({
  UnsavedChangesGuard: () => null,
}));

const defaultValues = {
  description: '',
  name: '',
  type: 'GIT' as const,
  url: 'https://example.com/repository.git',
};

describe('EditRepositoryForm', () => {
  // The form reads `formState.isValid` during render, on the compiled form.

  it('enables submitting only when the URL is valid', async () => {
    const user = userEvent.setup();

    render(
      <EditRepositoryForm
        defaultValues={{
          description: '',
          name: '',
          type: 'GIT',
          url: 'https://example.com/repository.git',
        }}
        isPending={false}
        onSubmit={vi.fn()}
      />
    );

    const urlInput = screen.getByLabelText('URL');
    const submitButton = screen.getByRole('button', { name: 'Save' });

    await waitFor(() => expect(submitButton).toBeEnabled());

    for (const invalidUrl of ['not a URL', 's:', 'httttps:']) {
      await user.clear(urlInput);
      await user.type(urlInput, invalidUrl);
      expect(submitButton).toBeDisabled();
    }

    await user.clear(urlInput);
    await user.type(urlInput, 'https://example.com/updated-repository.git');
    expect(submitButton).toBeEnabled();
  });

  it('opens the same help for the URL as the create form', async () => {
    const { user } = renderInteractiveWithRouter(
      <>
        <EditRepositoryForm
          defaultValues={{
            description: '',
            name: '',
            type: 'GIT',
            url: 'https://example.com/repository.git',
          }}
          isPending={false}
          onSubmit={vi.fn()}
        />
        <HelpPanel />
      </>,
      {
        path: '/organizations/1/products/2/repositories/3/settings',
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/repositories/$repoId/settings',
          },
        ],
        withQueryClient: true,
      }
    );

    await user.click(await screen.findByRole('button', { name: 'Help: URL' }));

    await screen.findByRole('dialog', { name: 'Repositories' });
    await waitFor(() =>
      expect(
        screen.getByRole('heading', { name: 'URL' }).closest('section')
      ).toHaveAttribute('data-highlighted-section')
    );
  });

  it('starts over from the saved values after saving', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn(async (values) => ({
      ...values,
      url: 'https://example.com/saved.git',
    }));
    render(
      <EditRepositoryForm
        defaultValues={defaultValues}
        isPending={false}
        onSubmit={onSubmit}
      />
    );

    const urlInput = screen.getByLabelText('URL');
    await user.clear(urlInput);
    await user.type(urlInput, 'https://example.com/changed.git');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() =>
      expect(urlInput).toHaveValue('https://example.com/saved.git')
    );
    expect(screen.getByRole('button', { name: 'Reset' })).toBeDisabled();
  });

  it('keeps the changes when saving fails', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn().mockRejectedValue(new Error('Failed'));
    render(
      <EditRepositoryForm
        defaultValues={defaultValues}
        isPending={false}
        onSubmit={onSubmit}
      />
    );

    const urlInput = screen.getByLabelText('URL');
    await user.clear(urlInput);
    await user.type(urlInput, 'https://example.com/changed.git');
    await user.click(screen.getByRole('button', { name: 'Save' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalledOnce());
    expect(urlInput).toHaveValue('https://example.com/changed.git');
    expect(screen.getByRole('button', { name: 'Reset' })).toBeEnabled();
  });

  it('undoes the changes with Reset', async () => {
    const user = userEvent.setup();
    render(
      <EditRepositoryForm
        defaultValues={defaultValues}
        isPending={false}
        onSubmit={vi.fn()}
      />
    );

    const urlInput = screen.getByLabelText('URL');
    const resetButton = screen.getByRole('button', { name: 'Reset' });
    expect(resetButton).toBeDisabled();

    await user.type(urlInput, '-changed');
    await user.click(screen.getByRole('combobox', { name: 'Type' }));
    await user.click(await screen.findByRole('option', { name: 'Subversion' }));
    await user.click(resetButton);

    expect(urlInput).toHaveValue(defaultValues.url);
    expect(screen.getByRole('combobox', { name: 'Type' })).toHaveTextContent(
      'Git'
    );
    expect(resetButton).toBeDisabled();
  });
});
