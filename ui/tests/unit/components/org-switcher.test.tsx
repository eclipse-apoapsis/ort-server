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

import { screen, waitFor } from '@testing-library/react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import { OrgSwitcher } from '@/components/org-switcher';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';
import { pageOf } from '../fixtures/table';

const mocks = vi.hoisted(() => ({
  getOrganization: vi.fn(),
  getOrganizations: vi.fn(),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  ...mocks,
}));

vi.mock('@/hooks/use-authorization', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/hooks/use-authorization')>()),
  useIsSuperuser: () => ({ isSuperuser: false, isPending: false, error: null }),
}));

const renderSwitcher = (path: string) =>
  renderInteractiveWithRouter(<OrgSwitcher />, {
    path,
    routes: [
      { path: '/organizations' },
      { path: '/organizations/$orgId' },
      { path: '/organizations/$orgId/products/$productId' },
    ],
    withQueryClient: true,
  });

beforeEach(() => {
  // The list asks for its next page when its end scrolls into view.
  vi.stubGlobal(
    'IntersectionObserver',
    class {
      observe() {}
      disconnect() {}
    }
  );
  mocks.getOrganization.mockResolvedValue({ data: { id: 1, name: 'Fast Oy' } });
  mocks.getOrganizations.mockResolvedValue(
    pageOf([
      { id: 1, name: 'Fast Oy' },
      { id: 2, name: 'Slow Ab' },
    ])
  );
});

afterEach(() => {
  vi.unstubAllGlobals();
});

describe('OrgSwitcher', () => {
  it('names the current organization', async () => {
    renderSwitcher('/organizations/1');

    expect(await screen.findByText('Fast Oy')).toBeInTheDocument();
  });

  it('names all organizations outside an organization', async () => {
    renderSwitcher('/organizations');

    expect(await screen.findByText('All organizations')).toBeInTheDocument();
  });

  it('opens the chosen organization', async () => {
    const { router, user } = renderSwitcher('/organizations/1');

    // The popover mounts its trigger anew once it learns of the custom anchor, so only look the
    // trigger up once the switcher has settled.
    await screen.findByText('Fast Oy');
    await user.click(
      screen.getByRole('button', { name: 'Switch organization' })
    );
    await user.click(await screen.findByRole('option', { name: /Slow Ab/ }));

    await waitFor(() =>
      expect(router.state.location.pathname).toBe('/organizations/2')
    );
  });

  it('leads back to the overview of the current organization', async () => {
    const { router, user } = renderSwitcher('/organizations/1/products/3');

    await user.click(await screen.findByRole('link', { name: /Fast Oy/ }));

    await waitFor(() =>
      expect(router.state.location.pathname).toBe('/organizations/1')
    );
  });
});
