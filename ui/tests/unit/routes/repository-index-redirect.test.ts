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
import { QueryClient } from '@tanstack/react-query';
import { isRedirect } from '@tanstack/react-router';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { getRepositoryRunsQueryKey } from '@/api/@tanstack/react-query.gen';
import { getRepositoryRuns } from '@/api/sdk.gen';
import { Route } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/index';

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRepositoryRuns: vi.fn(),
}));

const params = { orgId: '1', productId: '2', repoId: '3' };

const runsResponse = (runs: { index: number }[]) => ({
  data: runs,
  pagination: { limit: 1, offset: 0, totalCount: runs.length },
});

const serveRuns = (runs: { index: number }[]) =>
  vi.mocked(getRepositoryRuns).mockResolvedValue({
    data: runsResponse(runs),
  } as unknown as Awaited<ReturnType<typeof getRepositoryRuns>>);

const redirectOf = async (queryClient: QueryClient) => {
  const loader = Route.options.loader as unknown as (
    options: unknown
  ) => Promise<void>;

  const thrown = await loader({ context: { queryClient }, params }).catch(
    (error: unknown) => error
  );

  expect(getRepositoryRuns).toHaveBeenCalledWith(
    expect.objectContaining({
      path: { repositoryId: 3 },
      query: { limit: 1, sort: '-index' },
    })
  );
  expect(isRedirect(thrown)).toBe(true);

  return (thrown as { options: Record<string, unknown> }).options;
};

const cachedRuns = (runs: { index: number }[]) => {
  const queryClient = new QueryClient();
  queryClient.setQueryData(
    getRepositoryRunsQueryKey({
      path: { repositoryId: 3 },
      query: { limit: 1, sort: '-index' },
    }),
    runsResponse(runs)
  );
  return queryClient;
};

describe('repository index loader', () => {
  beforeEach(() => {
    vi.mocked(getRepositoryRuns).mockReset();
  });

  it('opens the runs of a repository with runs', async () => {
    serveRuns([{ index: 7 }]);

    expect(await redirectOf(new QueryClient())).toMatchObject({
      to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs',
      params,
      replace: true,
    });
  });

  it('opens the form for the first run of a repository without runs', async () => {
    serveRuns([]);

    expect(await redirectOf(new QueryClient())).toMatchObject({
      to: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
      params,
      replace: true,
    });
  });

  it('opens the runs once the first run started, though no runs were cached', async () => {
    serveRuns([{ index: 1 }]);

    expect(await redirectOf(cachedRuns([]))).toMatchObject({
      to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs',
    });
  });

  it('opens the form once the last run was deleted, though runs were cached', async () => {
    serveRuns([]);

    expect(await redirectOf(cachedRuns([{ index: 7 }]))).toMatchObject({
      to: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
    });
  });
});
