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

import { act, screen } from '@testing-library/react';
import { useState, type ReactNode } from 'react';
import { describe, expect, it, vi } from 'vitest';

import { Route } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/route';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

vi.mock('@/api/@tanstack/react-query.gen', () => ({
  getRepositoryRunOptions: () => ({
    queryKey: ['repository-run'],
    queryFn: () => ({ id: 1, status: 'FINISHED', jobs: {} }),
  }),
  getRunStatisticsOptions: () => ({
    queryKey: ['run-statistics'],
    queryFn: () => ({}),
  }),
}));

vi.mock('@/components/page-layout', () => ({
  PageLayout: ({ children }: { children: ReactNode }) => <>{children}</>,
}));

vi.mock(
  '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/-components/run-details-bar',
  () => ({ RunDetailsBar: () => null })
);

// A page that remembers a pick of its own, as the tabs of the dependency graphs do.
const PageWithPick = () => {
  const [picked, setPicked] = useState(false);

  return (
    <button onClick={() => setPicked(true)}>
      {picked ? 'Picked' : 'Pick'}
    </button>
  );
};

describe('run layout', () => {
  it('opens the page of another run afresh', async () => {
    const runRoute =
      '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex';
    const { router, user } = renderInteractiveWithRouter(null, {
      path: '/organizations/1/products/2/repositories/3/runs/2/dependencies',
      routes: [
        {
          path: runRoute,
          component: Route.options.component,
          children: [{ path: 'dependencies', component: PageWithPick }],
        },
      ],
      withQueryClient: true,
    });

    await user.click(await screen.findByRole('button', { name: 'Pick' }));
    expect(screen.getByRole('button', { name: 'Picked' })).toBeInTheDocument();

    await act(() =>
      router.navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/dependencies',
        params: { orgId: '1', productId: '2', repoId: '3', runIndex: '1' },
      })
    );

    expect(
      await screen.findByRole('button', { name: 'Pick' })
    ).toBeInTheDocument();
  });
});
