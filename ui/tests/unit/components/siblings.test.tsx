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

import { screen } from '@testing-library/react';
import { afterEach, beforeEach, expect, it, vi } from 'vitest';

import type { OrtRunSummary } from '@/api';
import { Siblings } from '@/components/siblings';
import { TooltipProvider } from '@/components/ui/tooltip';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';
import { pageOf } from '../fixtures/table';

const mocks = vi.hoisted(() => ({
  getRepositoryRuns: vi.fn(),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  ...mocks,
}));

beforeEach(() => {
  // The dropdown asks for its next page when its end scrolls into view.
  vi.stubGlobal(
    'IntersectionObserver',
    class {
      observe() {}
      disconnect() {}
    }
  );
});

afterEach(() => {
  vi.unstubAllGlobals();
});

const createRun = (
  index: number,
  status: OrtRunSummary['status']
): OrtRunSummary => ({
  id: index + 100,
  index,
  organizationId: 1,
  productId: 2,
  repositoryId: 3,
  revision: 'main',
  createdAt: '2026-01-01T00:00:00Z',
  jobs: {},
  labels: {},
  status,
});

it('shows the latest status of the runs each time the run dropdown opens', async () => {
  // The same endpoint answers the count behind the dropdown and the list in it.
  mocks.getRepositoryRuns.mockResolvedValue(
    pageOf([createRun(2, 'ACTIVE'), createRun(1, 'FAILED')])
  );

  const { user } = renderInteractiveWithRouter(
    <TooltipProvider>
      <Siblings entity='run' />
    </TooltipProvider>,
    {
      path: '/organizations/1/products/2/repositories/3/runs/2',
      routes: [
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
        },
      ],
      withQueryClient: true,
      context: { breadcrumbs: { run: 'Run 2' } },
    }
  );

  const trigger = await screen.findByRole('button', { name: 'Run 2' });
  await user.click(trigger);
  expect(await screen.findByText('ACTIVE')).toBeInTheDocument();
  await user.keyboard('{Escape}');

  // The server finishes the run while the dropdown is closed, which no action in the UI announces.
  mocks.getRepositoryRuns.mockResolvedValue(
    pageOf([createRun(2, 'FINISHED'), createRun(1, 'FAILED')])
  );

  await user.click(trigger);
  expect(await screen.findByText('FINISHED')).toBeInTheDocument();
  expect(screen.queryByText('ACTIVE')).not.toBeInTheDocument();
});

it('opens the same page of another run, with its filters but without its marked item', async () => {
  mocks.getRepositoryRuns.mockResolvedValue(
    pageOf([createRun(2, 'FINISHED'), createRun(1, 'FAILED')])
  );

  const runRoute =
    '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex';
  const { user } = renderInteractiveWithRouter(
    <TooltipProvider>
      <Siblings entity='run' />
    </TooltipProvider>,
    {
      path: '/organizations/1/products/2/repositories/3/runs/2/vulnerabilities?severity=HIGH&marked=7&page=3',
      routes: [{ path: runRoute, children: [{ path: 'vulnerabilities' }] }],
      withQueryClient: true,
      context: { breadcrumbs: { run: 'Run 2' } },
    }
  );

  await user.click(await screen.findByRole('button', { name: 'Run 2' }));

  const link = (await screen.findByText('FAILED')).closest('a');
  expect(link).toHaveAttribute(
    'href',
    '/organizations/1/products/2/repositories/3/runs/1/vulnerabilities?severity=HIGH'
  );
});

it('leaves out the rule violation that the detected licenses of a run are opened from', async () => {
  mocks.getRepositoryRuns.mockResolvedValue(
    pageOf([createRun(2, 'FINISHED'), createRun(1, 'FAILED')])
  );

  const runRoute =
    '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex';
  const { user } = renderInteractiveWithRouter(
    <TooltipProvider>
      <Siblings entity='run' />
    </TooltipProvider>,
    {
      path: '/organizations/1/products/2/repositories/3/runs/2/license-findings?license=MIT&violatedRule=NO_MIT',
      routes: [{ path: runRoute, children: [{ path: 'license-findings' }] }],
      withQueryClient: true,
      context: { breadcrumbs: { run: 'Run 2' } },
    }
  );

  await user.click(await screen.findByRole('button', { name: 'Run 2' }));

  const link = (await screen.findByText('FAILED')).closest('a');
  expect(link).toHaveAttribute(
    'href',
    '/organizations/1/products/2/repositories/3/runs/1/license-findings?license=MIT'
  );
});

it('leaves out the marked items and page numbers of each table of a page', async () => {
  mocks.getRepositoryRuns.mockResolvedValue(
    pageOf([createRun(2, 'FINISHED'), createRun(1, 'FAILED')])
  );

  const licenseTables = {
    MIT: {
      page: 3,
      pageSize: 20,
      packageId: 'Maven:org.example:lib:1.0',
      packageMarked: '12',
      packages: { 'Maven:org.example:lib:1.0': { page: 2, pageSize: 50 } },
    },
  };
  const runRoute =
    '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex';
  const { user } = renderInteractiveWithRouter(
    <TooltipProvider>
      <Siblings entity='run' />
    </TooltipProvider>,
    {
      path: `/organizations/1/products/2/repositories/3/runs/2/license-findings?licenseTables=${encodeURIComponent(JSON.stringify(licenseTables))}`,
      routes: [{ path: runRoute, children: [{ path: 'license-findings' }] }],
      withQueryClient: true,
      context: { breadcrumbs: { run: 'Run 2' } },
    }
  );

  await user.click(await screen.findByRole('button', { name: 'Run 2' }));

  const href = (await screen.findByText('FAILED'))
    .closest('a')!
    .getAttribute('href')!;
  const search = new URL(href, 'http://localhost').searchParams;
  expect(JSON.parse(search.get('licenseTables')!)).toEqual({
    MIT: {
      pageSize: 20,
      packageId: 'Maven:org.example:lib:1.0',
      packages: { 'Maven:org.example:lib:1.0': { pageSize: 50 } },
    },
  });
});
