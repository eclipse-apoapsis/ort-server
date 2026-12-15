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

import { QueryClientProvider } from '@tanstack/react-query';
import { render, screen, waitFor, within } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { PluginDescriptor } from '@/api';
import { TooltipProvider } from '@/components/ui/tooltip';
import { queryClient } from '@/lib/query-client';
import { Route } from '@/routes/admin/plugins/index';
import {
  createTestRouter,
  RouterTestProvider,
} from '../fixtures/router-harness';

const mocks = vi.hoisted(() => ({
  getInstalledPlugins: vi.fn(),
  enablePlugin: vi.fn(),
  restrictPlugin: vi.fn(),
  disablePlugin: vi.fn(),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  ...mocks,
}));

vi.mock('@/lib/toast', () => ({
  toast: { info: vi.fn(), error: vi.fn() },
  toastError: vi.fn(),
}));

const plugin: PluginDescriptor = {
  id: 'VulnerableCode',
  type: 'ADVISOR',
  displayName: 'VulnerableCode',
  summary: 'An advisor',
  availability: 'ENABLED',
  options: [],
};

// The page reads the plugins through the application's query client, so it is rendered with that
// client instead of one of its own.
const renderPlugins = async () => {
  const router = createTestRouter({
    path: '/admin/plugins',
    routes: [{ path: '/admin/plugins/', component: Route.options.component }],
  });
  const user = userEvent.setup();

  render(
    <QueryClientProvider client={queryClient}>
      <TooltipProvider>
        <RouterTestProvider router={router} />
      </TooltipProvider>
    </QueryClientProvider>
  );
  await user.click(await screen.findByRole('button', { name: /Advisors/ }));

  return { user };
};

describe('plugins page', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.getInstalledPlugins.mockResolvedValue({ data: [plugin] });
    mocks.restrictPlugin.mockResolvedValue({ data: undefined });
  });

  afterEach(() => {
    queryClient.clear();
  });

  it('changes the availability of a plugin only after confirming', async () => {
    const { user } = await renderPlugins();

    await user.click(screen.getByRole('radio', { name: /Restricted/ }));

    const dialog = await screen.findByRole('alertdialog');
    expect(
      within(dialog).getByText(
        'Change VulnerableCode from Enabled to Restricted?'
      )
    ).toBeVisible();
    expect(mocks.restrictPlugin).not.toHaveBeenCalled();

    await user.click(
      within(dialog).getByRole('button', { name: 'Set to Restricted' })
    );

    await waitFor(() =>
      expect(mocks.restrictPlugin).toHaveBeenCalledWith(
        expect.objectContaining({
          path: { pluginType: 'ADVISOR', pluginId: 'VulnerableCode' },
        })
      )
    );
  });

  it('keeps the availability when the change is cancelled', async () => {
    const { user } = await renderPlugins();

    await user.click(screen.getByRole('radio', { name: /Disabled/ }));
    await user.click(await screen.findByRole('button', { name: 'Cancel' }));

    expect(mocks.disablePlugin).not.toHaveBeenCalled();
    expect(screen.getByRole('radio', { name: /Enabled/ })).toBeChecked();
  });
});
