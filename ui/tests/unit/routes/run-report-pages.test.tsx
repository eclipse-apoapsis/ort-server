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
import { describe, expect, it, vi } from 'vitest';

import type { OrtRun } from '@/api';
import { Route as ReportsRoute } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/reports/index';
import { Route as SbomRoute } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/sbom/index';
import { createOrtRun } from '../fixtures/create-run';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  ortRun: undefined as OrtRun | undefined,
}));

vi.mock('@tanstack/react-query', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@tanstack/react-query')>();

  return {
    ...actual,
    useSuspenseQuery: () => ({ data: mocks.ortRun }),
  };
});

vi.mock('@/api/@tanstack/react-query.gen', () => ({
  getRepositoryRunOptions: () => ({ queryKey: ['repository-run'] }),
}));

vi.mock('@/hooks/use-authorization', () => ({
  useRepositoryPermission: () => ({ isAllowed: true }),
}));

vi.mock('@/components/theme-provider-context', () => ({
  useTheme: () => ({ mode: 'light' }),
}));

vi.mock('@/hooks/use-user', () => ({
  useUser: () => ({ user: undefined }),
}));

const runRoute =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex';
const runPath = '/organizations/1/products/2/repositories/3/runs/4';

const renderPage = (page: 'sbom' | 'reports', reportFilenames: string[]) => {
  mocks.ortRun = createOrtRun({
    id: 42,
    index: 4,
    status: 'FINISHED',
    jobs: {
      reporter: {
        id: 1,
        createdAt: '2026-01-01T00:00:00Z',
        status: 'FINISHED',
        reportFilenames,
      },
    },
  });

  return renderInteractiveWithRouter(null, {
    path: `${runPath}/${page}`,
    routes: [
      {
        path: `${runRoute}/sbom/`,
        component: SbomRoute.options.component,
      },
      {
        path: `${runRoute}/reports/`,
        component: ReportsRoute.options.component,
      },
    ],
  });
};

describe('run report pages', () => {
  it('says that a run has no SBOMs', async () => {
    renderPage('sbom', ['scan-report.html']);

    expect(
      await screen.findByText(/This run has no SBOMs\./)
    ).toHaveTextContent(
      'Select CycloneDX or SPDX in "Report formats" for the next run.'
    );
    expect(screen.queryByAltText('SPDX')).not.toBeInTheDocument();
  });

  it('says that a run has no reports other than SBOMs', async () => {
    renderPage('reports', ['bom.cyclonedx.json', 'bom.spdx.yml']);

    expect(
      await screen.findByText(/This run has no reports other than SBOMs\./)
    ).toBeInTheDocument();
    expect(screen.queryByRole('button')).not.toBeInTheDocument();
  });

  it('lists the reports that are no SBOMs', async () => {
    renderPage('reports', ['bom.cyclonedx.json', 'scan-report.html']);

    expect(
      await screen.findByRole('button', { name: /scan-report\.html/ })
    ).toBeInTheDocument();
    expect(screen.getAllByRole('button')).toHaveLength(1);
  });
});
