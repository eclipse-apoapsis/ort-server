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
import { render, screen } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { DetectedLicensesInfo, JobStatus } from '@/api';
import { DetectedLicensesStatisticsCard } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/-components/detected-licenses-statistics-card';

const mocks = vi.hoisted(() => ({
  info: vi.fn(),
  licenses: vi.fn(),
}));

// Keep the real generated query options and query cache; mock only the SDK boundary.
vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRunDetectedLicensesInfo: mocks.info,
  getRunDetectedLicenseSummaries: mocks.licenses,
}));

// Poll quickly, so that the test for an active run does not have to wait.
vi.mock('@/config', async (importOriginal) => {
  const original = await importOriginal<typeof import('@/config')>();
  return { config: { ...original.config, pollInterval: 50 } };
});

type Query = { uncategorized?: boolean; status?: string; limit?: number };

const setInfo = (state: DetectedLicensesInfo['state']) =>
  mocks.info.mockResolvedValue({ data: { state, categories: [] } });

const renderCard = (
  status: JobStatus | undefined,
  jobIncluded = true,
  runFinished = true
) =>
  render(
    <QueryClientProvider
      client={
        new QueryClient({ defaultOptions: { queries: { retry: false } } })
      }
    >
      <DetectedLicensesStatisticsCard
        runId={42}
        status={status}
        jobIncluded={jobIncluded}
        runFinished={runFinished}
      />
    </QueryClientProvider>
  );

beforeEach(() => {
  vi.clearAllMocks();
  setInfo('CONFIGURED');
  mocks.licenses.mockImplementation(({ query }: { query: Query }) =>
    Promise.resolve({
      status: 200,
      headers: {},
      data: {
        data: [],
        pagination: {
          limit: 1,
          offset: 0,
          totalCount: query.uncategorized ? 3 : 17,
        },
      },
    })
  );
});

describe('DetectedLicensesStatisticsCard', () => {
  it('shows the number of detected licenses and of those without a category', async () => {
    renderCard('FINISHED');

    expect(await screen.findByText('17')).toBeVisible();
    expect(await screen.findByText('3 without a category')).toBeVisible();
    // The numbers are those of the page for the detected licenses with its default filters.
    expect(mocks.licenses.mock.calls[0]![0].query).toMatchObject({
      status: 'INCLUDED,CURATED',
      includeExcluded: false,
      limit: 1,
    });
  });

  it('does not ask for the licenses without a category if the configuration was not applied', async () => {
    setInfo('RESOLVED');

    renderCard('FINISHED');

    expect(await screen.findByText('17')).toBeVisible();
    expect(mocks.licenses).toHaveBeenCalledOnce();
    expect(mocks.licenses.mock.calls[0]![0].query.status).toBeUndefined();
    expect(screen.queryByText(/without a category/)).not.toBeInTheDocument();
  });

  it('shows the uncategorized licenses when the configuration is applied while the run is active', async () => {
    setInfo('RESOLVED');

    renderCard('FINISHED', true, false);

    expect(await screen.findByText('17')).toBeVisible();
    expect(screen.queryByText(/without a category/)).not.toBeInTheDocument();

    setInfo('CONFIGURED');

    expect(await screen.findByText('3 without a category')).toBeVisible();
  });

  it('says that the detected licenses are not available', async () => {
    setInfo('NOT_AVAILABLE');

    renderCard('FINISHED');

    expect(await screen.findByText('Not available')).toBeVisible();
    expect(mocks.licenses).not.toHaveBeenCalled();
  });

  it('shows the state of the scanner job without requesting data until it has finished', () => {
    renderCard('RUNNING');

    expect(screen.getByText('Running')).toBeVisible();
    expect(mocks.info).not.toHaveBeenCalled();
  });

  it('shows that the scanner job is not part of the run', () => {
    renderCard(undefined, false);

    expect(screen.getByText('Skipped')).toBeVisible();
    expect(mocks.info).not.toHaveBeenCalled();
  });
});
