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
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { OrtRun } from '@/api';
import { RunDetailsBar } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/-components/run-details-bar';
import type { RunNeighbours } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/-components/run-neighbours';
import { createOrtRun } from '../fixtures/create-run';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  neighbours: { previous: 1, next: 5 } as RunNeighbours,
  canTriggerRun: true,
  ortRun: undefined as OrtRun | undefined,
}));

vi.mock('@tanstack/react-query', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@tanstack/react-query')>();

  return {
    ...actual,
    useQuery: () => ({ data: mocks.neighbours }),
    useSuspenseQuery: () => ({ data: mocks.ortRun }),
  };
});

vi.mock('@/api/@tanstack/react-query.gen', () => ({
  getRepositoryRunOptions: () => ({ queryKey: ['repository-run'] }),
  getRepositoryRunsQueryKey: () => [{ _id: 'getRepositoryRuns' }],
}));

vi.mock('@/hooks/use-authorization', () => ({
  useRepositoryPermission: () => ({ isAllowed: mocks.canTriggerRun }),
}));

vi.mock('@/hooks/use-user', () => ({
  useUser: () => ({ isSuperuser: false }),
}));

vi.mock('@/hooks/use-start-run', () => ({
  useStartRun: () => ({ startRun: vi.fn(), isStarting: false }),
}));

vi.mock('@/components/favorite-button', () => ({
  RunFavoriteButton: () => null,
}));

vi.mock('@/components/ort-run-job-status', () => ({
  OrtRunJobStatus: () => null,
}));

vi.mock('@/components/run-duration', () => ({
  RunDuration: () => null,
}));

vi.mock('@/components/sha1-component', () => ({
  Sha1Component: () => null,
}));

vi.mock('@/components/timestamp-with-utc', () => ({
  TimestampWithUTC: () => null,
}));

const runsRoute =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs';
const runRoute = `${runsRoute}/$runIndex`;
const runPath = '/organizations/1/products/2/repositories/3/runs';

const renderBar = (
  runIndex: number,
  suffix = '/config?tab=jobs',
  reportFilenames?: string[]
) => {
  mocks.ortRun = createOrtRun({
    createdAt: '2026-01-01T00:00:00Z',
    id: 42,
    index: runIndex,
    jobs: reportFilenames
      ? {
          reporter: {
            id: 1,
            createdAt: '2026-01-01T00:00:00Z',
            status: 'FINISHED',
            reportFilenames,
          },
        }
      : {},
    status: 'FINISHED',
  });

  return renderInteractiveWithRouter(<RunDetailsBar />, {
    path: `${runPath}/${runIndex}${suffix}`,
    routes: [
      { path: runsRoute },
      {
        path: runRoute,
        children: [{ path: 'config' }, { path: 'sbom' }, { path: 'reports' }],
      },
      {
        path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
      },
    ],
  });
};

describe('RunDetailsBar', () => {
  beforeEach(() => {
    mocks.neighbours = { previous: 1, next: 5 };
    mocks.canTriggerRun = true;
  });

  it('keeps the current page and search in previous and next links', async () => {
    const { container } = renderBar(3);

    expect(
      await screen.findByRole('link', { name: 'Previous run' })
    ).toHaveAttribute('href', `${runPath}/1/config?tab=jobs`);
    expect(screen.getByRole('link', { name: 'All runs' })).toHaveAttribute(
      'href',
      runPath
    );
    expect(screen.getByRole('link', { name: 'Next run' })).toHaveAttribute(
      'href',
      `${runPath}/5/config?tab=jobs`
    );
    expect(screen.getByRole('button', { name: 'Rerun' })).toBeEnabled();
    expect(container.querySelector('a button')).not.toBeInTheDocument();
  });

  it.each([
    { neighbours: { previous: null, next: 3 }, name: 'Previous run' },
    { neighbours: { previous: 3, next: null }, name: 'Next run' },
    { neighbours: undefined, name: 'Previous run' },
    { neighbours: undefined, name: 'Next run' },
  ])(
    'disables the $name link without a run to go to',
    async ({ neighbours, name }) => {
      mocks.neighbours = neighbours as RunNeighbours;

      renderBar(3, '');

      expect(await screen.findByLabelText(name)).toHaveAttribute(
        'aria-disabled',
        'true'
      );
    }
  );

  it('names the run and links to its SBOMs and other reports', async () => {
    renderBar(3, '', [
      'bom.cyclonedx.json',
      'bom.spdx.yml',
      'scan-report.html',
    ]);

    expect(
      await screen.findByRole('heading', { level: 1, name: 'Run 3' })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('link', { name: 'Download SBOMs' })
    ).toHaveAttribute('href', `${runPath}/3/sbom`);
    expect(
      screen.getByRole('link', { name: 'Download reports' })
    ).toHaveAttribute('href', `${runPath}/3/reports`);
  });

  it.each([
    { reportFilenames: ['bom.cyclonedx.json'], missing: 'Download reports' },
    { reportFilenames: ['scan-report.html'], missing: 'Download SBOMs' },
  ])(
    'leaves out "$missing" without reports of its kind',
    async ({ reportFilenames, missing }) => {
      renderBar(3, '', reportFilenames);

      expect(
        await screen.findByRole('heading', { level: 1, name: 'Run 3' })
      ).toBeInTheDocument();
      expect(
        screen.queryByRole('link', { name: missing })
      ).not.toBeInTheDocument();
    }
  );

  it('disables rerun without permission', async () => {
    mocks.canTriggerRun = false;

    renderBar(3, '');

    expect(await screen.findByRole('button', { name: 'Rerun' })).toBeDisabled();
  });
});
