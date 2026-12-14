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

import type { ReactNode } from 'react';
import { renderToStaticMarkup } from 'react-dom/server';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { OrtRunSummary } from '@/api';
import { formatTimestamp } from '@/lib/utils';
import { LastRunDate } from '@/routes/organizations/$orgId/products/$productId/-components/last-run-date';

const mocks = vi.hoisted(() => ({
  latestRun: undefined as OrtRunSummary | undefined,
  suspend: false,
  pendingPromise: new Promise<never>(() => undefined),
}));

vi.mock('@/hooks/use-latest-repository-run', () => ({
  useLatestRepositoryRun: () => {
    if (mocks.suspend) throw mocks.pendingPromise;

    return mocks.latestRun;
  },
}));

vi.mock('@tanstack/react-router', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@tanstack/react-router')>()),
  Link: ({
    params,
    children,
    ...props
  }: {
    params: Record<string, string>;
    children: ReactNode;
  }) => (
    <a
      href={`/organizations/${params.orgId}/products/${params.productId}/repositories/${params.repoId}/runs/${params.runIndex}`}
      {...props}
    >
      {children}
    </a>
  ),
}));

const runIds = {
  index: 7,
  organizationId: 1,
  productId: 2,
  repositoryId: 42,
};

const renderLastRunDate = () =>
  renderToStaticMarkup(<LastRunDate repoId={42} />);

describe('LastRunDate', () => {
  beforeEach(() => {
    mocks.latestRun = undefined;
    mocks.suspend = false;
  });

  it('renders the finish date as a link to the run, and the user', () => {
    mocks.latestRun = {
      ...runIds,
      finishedAt: '2026-07-31T08:00:00Z',
      createdAt: '2026-07-31T07:00:00Z',
      userDisplayName: {
        fullName: 'Example User',
        username: 'example',
      },
    } as OrtRunSummary;

    const markup = renderLastRunDate();

    expect(markup).toContain(
      `href="/organizations/1/products/2/repositories/42/runs/7"`
    );
    expect(markup).toContain(formatTimestamp('2026-07-31T08:00:00Z'));
    expect(markup).toContain('Example User');
  });

  it('renders the creation date of an unfinished run without a user', () => {
    mocks.latestRun = {
      ...runIds,
      finishedAt: null,
      createdAt: '2026-07-31T07:00:00Z',
    } as OrtRunSummary;

    const markup = renderLastRunDate();

    expect(markup).toContain(formatTimestamp('2026-07-31T07:00:00Z'));
    expect(markup).toContain('italic');
  });

  it('renders a skeleton while the latest run is loading', () => {
    mocks.suspend = true;

    const markup = renderLastRunDate();

    expect(markup).toContain('data-slot="skeleton"');
    expect(markup).toContain('Loading data...');
  });

  it('renders nothing when the repository has no runs', () => {
    const markup = renderLastRunDate();

    expect(markup.replace(/<[^>]*>/g, '')).toBe('');
    expect(markup).not.toContain('data-slot="skeleton"');
  });
});
