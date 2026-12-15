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

import { act, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { PagedResponseUserWithSuperuserStatus } from '@/api';
import { Route } from '@/routes/admin/users';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  mutations: {
    putSuperuser: vi.fn(),
    deleteSuperuser: vi.fn(),
    deleteUser: vi.fn(),
  } as Record<string, ReturnType<typeof vi.fn>>,
  response: undefined as PagedResponseUserWithSuperuserStatus | undefined,
}));

vi.mock('@/api/@tanstack/react-query.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/@tanstack/react-query.gen')>()),
  putSuperuserMutation: () => ({ mutationKey: ['putSuperuser'] }),
  deleteSuperuserMutation: () => ({ mutationKey: ['deleteSuperuser'] }),
  deleteUserMutation: () => ({ mutationKey: ['deleteUser'] }),
}));

vi.mock('@tanstack/react-query', async (importOriginal) => {
  const original =
    await importOriginal<typeof import('@tanstack/react-query')>();

  return {
    ...original,
    useMutation: (options: { mutationKey: [string] }) => ({
      mutateAsync: mocks.mutations[options.mutationKey[0]],
    }),
    useQueryClient: () => ({ invalidateQueries: vi.fn() }),
    useSuspenseQuery: () => ({ data: mocks.response }),
  };
});

vi.mock('@/hooks/use-user', () => ({
  useUser: () => ({ username: 'admin' }),
}));

const UsersComponent = Route.options.component!;

const createUser = (username: string, isSuperuser: boolean) => ({
  isSuperuser,
  user: { username },
});

const renderUsers = () =>
  renderInteractiveWithRouter(<UsersComponent />, {
    path: '/admin/users',
    routes: [{ path: '/admin/users/' }],
  });

const getRow = (username: string) =>
  screen.getByRole('cell', { name: username }).closest('tr')!;

beforeEach(() => {
  Object.values(mocks.mutations).forEach((mutation) =>
    mutation.mockReset().mockResolvedValue(undefined)
  );
  mocks.response = {
    data: [
      createUser('admin', true),
      createUser('jdoe', false),
      createUser('root', true),
    ],
    pagination: { limit: 10, offset: 0, totalCount: 3, sortProperties: [] },
  };
});

describe('admin user actions', () => {
  it('makes a user a superuser only after confirming', async () => {
    const { user } = renderUsers();

    await user.click(
      within(await waitFor(() => getRow('jdoe'))).getByRole('button', {
        name: 'Make superuser',
      })
    );

    const dialog = screen.getByRole('alertdialog');
    expect(within(dialog).getByText('Make jdoe a superuser?')).toBeVisible();
    expect(mocks.mutations.putSuperuser).not.toHaveBeenCalled();

    await user.click(
      within(dialog).getByRole('button', { name: 'Make superuser' })
    );

    expect(mocks.mutations.putSuperuser).toHaveBeenCalledWith({
      path: { username: 'jdoe' },
    });
  });

  it('keeps the confirmation on its user and change when the listed users change', async () => {
    const { router, user } = renderUsers();

    await user.click(
      within(await waitFor(() => getRow('jdoe'))).getByRole('button', {
        name: 'Make superuser',
      })
    );

    // Another user takes the row of jdoe, as after a new search, and jdoe has meanwhile become
    // a superuser elsewhere.
    mocks.response = {
      ...mocks.response!,
      data: [
        createUser('admin', true),
        createUser('root', true),
        createUser('jdoe', true),
      ],
    };
    await act(() =>
      router.navigate({ to: '/admin/users', search: { search: 'o' } })
    );

    // The dialog hides the table from the accessibility tree.
    expect(
      screen
        .getAllByRole('row', { hidden: true })
        .slice(1)
        .map(
          (row) =>
            within(row).getAllByRole('cell', { hidden: true })[0]!.textContent
        )
    ).toEqual(['admin', 'root', 'jdoe']);
    const dialog = screen.getByRole('alertdialog');
    expect(within(dialog).getByText('Make jdoe a superuser?')).toBeVisible();

    await user.click(
      within(dialog).getByRole('button', { name: 'Make superuser' })
    );

    expect(mocks.mutations.putSuperuser).toHaveBeenCalledWith({
      path: { username: 'jdoe' },
    });
    expect(mocks.mutations.deleteSuperuser).not.toHaveBeenCalled();
  });

  it('removes the superuser role only after confirming', async () => {
    const { user } = renderUsers();

    await user.click(
      within(await waitFor(() => getRow('root'))).getByRole('button', {
        name: 'Remove superuser',
      })
    );
    await user.click(screen.getByRole('button', { name: 'Cancel' }));

    expect(mocks.mutations.deleteSuperuser).not.toHaveBeenCalled();

    await user.click(
      within(getRow('root')).getByRole('button', { name: 'Remove superuser' })
    );
    await user.click(
      screen.getByRole('button', { name: 'Remove superuser role' })
    );

    expect(mocks.mutations.deleteSuperuser).toHaveBeenCalledWith({
      path: { username: 'root' },
    });
  });

  it('keeps admins from changing or deleting their own account', async () => {
    renderUsers();

    const row = await waitFor(() => getRow('admin'));

    expect(
      within(row).getByRole('button', { name: 'Remove superuser' })
    ).toBeDisabled();
    expect(within(row).getByRole('button', { name: /delete/i })).toBeDisabled();
  });
});
