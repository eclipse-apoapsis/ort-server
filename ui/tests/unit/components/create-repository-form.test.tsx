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

import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { describe, expect, it, vi } from 'vitest';

import { HelpPanel } from '@/components/help/help-panel';
import { CreateRepositoryForm } from '@/routes/organizations/$orgId/products/$productId/create-repository';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

// The guard needs a router, which these tests of the form itself do without.
vi.mock('@/components/unsaved-changes-guard', () => ({
  UnsavedChangesGuard: () => null,
}));

const repositoryUrl = 'https://example.com/repository.git';
const passwordLabel = 'Password or Personal Access Token (PAT)';

describe('CreateRepositoryForm', () => {
  it('enables creating a repository only when the URL is valid', async () => {
    const user = userEvent.setup();

    render(<CreateRepositoryForm isPending={false} onSubmit={vi.fn()} />);

    const urlInput = screen.getByLabelText('URL');
    const createButton = screen.getByRole('button', { name: 'Add' });

    expect(createButton).toBeDisabled();

    for (const invalidUrl of ['not a URL', 's:', 'httttps:']) {
      await user.type(urlInput, invalidUrl);
      expect(createButton).toBeDisabled();
      await user.clear(urlInput);
    }

    await user.type(urlInput, repositoryUrl);
    expect(createButton).toBeEnabled();

    await user.clear(urlInput);
    expect(createButton).toBeDisabled();
  });

  it('requires a password or token when a username is entered', async () => {
    const user = userEvent.setup();

    render(<CreateRepositoryForm isPending={false} onSubmit={vi.fn()} />);

    const createButton = screen.getByRole('button', { name: 'Add' });
    const usernameInput = screen.getByLabelText('Username');
    const passwordInput = screen.getByLabelText(passwordLabel);

    await user.type(screen.getByLabelText('URL'), repositoryUrl);
    await user.type(usernameInput, 'jdoe');

    expect(createButton).toBeDisabled();
    expect(
      await screen.findByText(
        'A password or personal access token is required for the username.'
      )
    ).toBeVisible();

    await user.type(passwordInput, 'token');
    await waitFor(() => expect(createButton).toBeEnabled());

    await user.clear(passwordInput);
    expect(createButton).toBeDisabled();
    await user.clear(usernameInput);
    await waitFor(() => expect(createButton).toBeEnabled());
  });

  it('requires a username when a password or token is entered', async () => {
    const user = userEvent.setup();

    render(<CreateRepositoryForm isPending={false} onSubmit={vi.fn()} />);

    await user.type(screen.getByLabelText('URL'), repositoryUrl);
    await user.type(screen.getByLabelText(passwordLabel), 'token');

    expect(screen.getByRole('button', { name: 'Add' })).toBeDisabled();
    expect(
      await screen.findByText(
        'A username is required for the password or personal access token.'
      )
    ).toBeVisible();
  });

  it('shows and hides the password or token', async () => {
    const user = userEvent.setup();

    render(<CreateRepositoryForm isPending={false} onSubmit={vi.fn()} />);

    const passwordInput = screen.getByLabelText(passwordLabel);

    expect(passwordInput).toHaveAttribute('type', 'password');

    await user.click(screen.getByRole('button', { name: 'Show password' }));
    expect(passwordInput).toHaveAttribute('type', 'text');

    await user.click(screen.getByRole('button', { name: 'Hide password' }));
    expect(passwordInput).toHaveAttribute('type', 'password');
  });

  it('submits the repository with its credentials', async () => {
    const user = userEvent.setup();
    const onSubmit = vi.fn();

    render(<CreateRepositoryForm isPending={false} onSubmit={onSubmit} />);

    await user.type(screen.getByLabelText('URL'), repositoryUrl);
    await user.type(screen.getByLabelText('Username'), 'jdoe');
    await user.type(screen.getByLabelText(passwordLabel), 'token');
    await user.click(screen.getByRole('button', { name: 'Add' }));

    await waitFor(() => expect(onSubmit).toHaveBeenCalledOnce());
    expect(onSubmit.mock.calls[0]?.[0]).toEqual({
      description: '',
      name: '',
      password: 'token',
      type: 'GIT',
      url: repositoryUrl,
      username: 'jdoe',
    });
  });

  it('opens the help for the username and follows its link to the secrets', async () => {
    const { user } = renderInteractiveWithRouter(
      <>
        <CreateRepositoryForm isPending={false} onSubmit={vi.fn()} />
        <HelpPanel />
      </>,
      {
        path: '/organizations/1/products/2/create-repository',
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/create-repository',
          },
        ],
        withQueryClient: true,
      }
    );

    await user.click(
      await screen.findByRole('button', { name: 'Help: Username' })
    );

    const panel = await screen.findByRole('dialog', { name: 'Repositories' });
    await waitFor(() =>
      expect(
        screen.getByRole('heading', { name: 'Username' }).closest('section')
      ).toHaveAttribute('data-highlighted-section')
    );

    await user.click(within(panel).getByRole('button', { name: 'secrets' }));

    expect(
      await screen.findByRole('dialog', { name: 'Secrets' })
    ).toBeInTheDocument();
  });
});
