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

import type {
  AdvisorHealthMetrics,
  GetRunHealthMetricsData,
  HealthMetric,
  PackageHealthMetrics,
} from '@/api';
import { identifierToString } from '@/helpers/identifier-conversion';
import { Route } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/health-metrics/index';
import { packageIdTypeSchema } from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { renderRunPage } from '../fixtures/finding-tables';
import { getLinkTarget, pageOf } from '../fixtures/table';

const mocks = vi.hoisted(() => ({
  run: vi.fn(),
  advisors: vi.fn(),
  healthMetrics: vi.fn(),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRepositoryRun: mocks.run,
  getRunHealthMetricAdvisors: mocks.advisors,
  getRunHealthMetrics: mocks.healthMetrics,
}));

type HealthMetricsQuery = NonNullable<GetRunHealthMetricsData['query']>;

const HealthMetricsComponent = Route.options.component!;
const identifier = {
  type: 'Maven',
  namespace: 'com.example',
  name: 'library',
  version: '1.0',
};
const id = identifierToString(identifier);
const purl = 'pkg:maven/com.example/library@1.0';

const metric = (name: string, fields: Partial<HealthMetric>) => ({
  name,
  minValue: 0,
  maxValue: 10,
  higherIsBetter: true,
  ...fields,
});

const scorecard: AdvisorHealthMetrics = {
  advisor: { name: 'Scorecard' },
  summary: {
    analyzedAt: '2024-01-01T00:00:00Z',
    analyzedRevision: '2f94b60a1b2c3d4e',
    overallScore: metric('Aggregate score', {
      value: 1.9,
      criticality: 'HIGH',
    }),
  },
  metrics: [
    metric('Maintained', {
      value: 0,
      criticality: 'CRITICAL',
      reason: 'No commits in the last 90 days',
    }),
    metric('Code-Review', {
      value: 4,
      criticality: 'MEDIUM',
      reason: 'Some changes are reviewed',
    }),
    metric('License', { value: 10, criticality: 'LOW' }),
    metric('Packaging', { reason: 'No published package detected' }),
  ],
};

const crossd: AdvisorHealthMetrics = {
  advisor: { name: 'CrOSSD' },
  metrics: [
    metric('Criticality Score', {
      value: 25,
      maxValue: 100,
      referenceValue: 58.04,
      criticality: 'HIGH',
    }),
  ],
};

const healthMetrics: PackageHealthMetrics = {
  identifier,
  purl,
  criticalityCounts: { CRITICAL: 1, HIGH: 1, MEDIUM: 1, LOW: 1 },
  advisorResults: [crossd, scorecard],
};

const lastHealthMetricsQuery = () =>
  mocks.healthMetrics.mock.calls.at(-1)?.[0].query as HealthMetricsQuery;

beforeEach(() => {
  vi.clearAllMocks();
  useUserSettingsStore.setState({
    packageIdType: packageIdTypeSchema.enum.PURL,
  });
  mocks.run.mockResolvedValue({
    data: { id: 42, createdAt: '2026-01-01T00:00:00Z', jobs: { advisor: {} } },
  });
  mocks.advisors.mockResolvedValue({ data: ['CrOSSD', 'Scorecard'] });
  mocks.healthMetrics.mockResolvedValue(pageOf([healthMetrics]));
});

const renderHealthMetrics = (search = '') =>
  renderRunPage(HealthMetricsComponent, 'health-metrics', search);

it.each([
  {
    purl,
    linkText: purl,
    table: 'packages',
    search: {
      pkgId: id,
      pkgIdType: 'ORT_ID',
      pkgIdMatchType: 'exact',
      marked: id,
    },
  },
  {
    purl: null,
    linkText: id,
    table: 'projects',
    search: { projectId: id, projectIdMatchType: 'exact', marked: id },
  },
])(
  'links health metrics with PURL $purl to $table',
  async ({ purl, linkText, table, search }) => {
    mocks.healthMetrics.mockResolvedValue(pageOf([{ ...healthMetrics, purl }]));

    renderHealthMetrics();

    expect(
      getLinkTarget(await screen.findByRole('link', { name: linkText }))
    ).toEqual({
      pathname: `/organizations/1/products/2/repositories/3/runs/4/${table}`,
      search,
    });
  }
);

it.each([
  { packageIdType: packageIdTypeSchema.enum.PURL, field: 'purl' },
  { packageIdType: packageIdTypeSchema.enum.ORT_ID, field: 'identifier' },
])(
  'filters by the $field when the package ID type is $packageIdType',
  async ({ packageIdType, field }) => {
    useUserSettingsStore.setState({ packageIdType });

    renderHealthMetrics('?pkgId=library');

    expect(await screen.findByText('Scorecard')).toBeVisible();
    const query = lastHealthMetricsQuery();
    expect(query).toMatchObject({ [field]: 'library' });
    expect(query).not.toHaveProperty(field === 'purl' ? 'identifier' : 'purl');
  }
);

it('applies the advisors, the sorting and the page from the URL', async () => {
  const { router } = renderHealthMetrics();

  expect(await screen.findByText('Scorecard')).toBeVisible();

  await act(() =>
    router.navigate({
      to: '.',
      search: {
        advisor: ['Scorecard', 'CrOSSD'],
        sortBy: [
          { id: 'overallScore', desc: false },
          { id: 'criticalityCounts', desc: true },
        ],
        page: 2,
      },
    })
  );

  await waitFor(() =>
    expect(lastHealthMetricsQuery()).toMatchObject({
      advisors: 'Scorecard,CrOSSD',
      sort: 'overallScore,-criticalityCounts',
      limit: 10,
      offset: 10,
    })
  );
});

it('explains that there are no health metrics without an advisor job', async () => {
  mocks.run.mockResolvedValue({
    data: { id: 42, createdAt: '2026-01-01T00:00:00Z', jobs: {} },
  });
  mocks.healthMetrics.mockResolvedValue(pageOf([]));

  renderHealthMetrics();

  expect(
    await screen.findByText(/the advisor job was not enabled for this run/)
  ).toBeVisible();
});

it('expands the package marked in the URL by its identifier', async () => {
  const other = { ...identifier, name: 'other' };
  mocks.healthMetrics.mockResolvedValue(
    pageOf([
      healthMetrics,
      {
        ...healthMetrics,
        identifier: other,
        purl: 'pkg:maven/com.example/other@1.0',
        advisorResults: [crossd],
      },
    ])
  );

  renderHealthMetrics(
    `?marked=${encodeURIComponent(identifierToString(other))}`
  );

  expect(
    await screen.findByRole('heading', { level: 3, name: 'CrOSSD' })
  ).toBeVisible();
  expect(
    screen.queryByRole('heading', { level: 3, name: /Scorecard/ })
  ).not.toBeInTheDocument();
});

describe('the details of a package', () => {
  const renderExpanded = async () => {
    const { user } = renderHealthMetrics();

    const link = await screen.findByRole('link', { name: purl });
    await user.click(within(link.closest('tr')!).getAllByRole('button')[0]!);

    return {
      scorecard: (
        await screen.findByRole('heading', { name: /Scorecard/ })
      ).closest('section')!,
      crossd: screen
        .getByRole('heading', { name: /CrOSSD/ })
        .closest('section')!,
    };
  };

  it('show the advisor with the most metrics first', async () => {
    await renderExpanded();

    expect(
      screen.getAllByRole('heading', { level: 3 }).map((h) => h.textContent)
    ).toEqual(['Scorecard1.9/10', 'CrOSSD']);
  });

  it('group the metrics that need attention by their criticality', async () => {
    const { scorecard } = await renderExpanded();

    expect(scorecard).toHaveTextContent(
      '2 of 3 metrics need attention, 1 not computed'
    );
    const text = scorecard.textContent;
    expect(text.indexOf('CRITICAL')).toBeLessThan(text.indexOf('Maintained'));
    expect(text.indexOf('Maintained')).toBeLessThan(text.indexOf('MEDIUM'));
    expect(text.indexOf('MEDIUM')).toBeLessThan(text.indexOf('Code-Review'));
    expect(scorecard).toHaveTextContent('No commits in the last 90 days');
  });

  it('list the metrics of low criticality and the ones not computed separately', async () => {
    const { scorecard } = await renderExpanded();

    const low = within(scorecard)
      .getByText('Low criticality or not rated')
      .closest('div')!;
    expect(low).toHaveTextContent('License10/10');
    expect(low).not.toHaveTextContent('Packaging');

    const notComputed = within(scorecard)
      .getByText('Not computed by the advisor')
      .closest('div')!;
    expect(notComputed).toHaveTextContent(
      'PackagingNo published package detected'
    );
  });

  it('describe a value with its scale and its reference value', async () => {
    const { crossd } = await renderExpanded();

    expect(
      within(crossd).getByRole('button', {
        name: '25 on a scale from 0 to 100, rated against a reference value of 58.04. Higher values are better.',
      })
    ).toBeVisible();
  });

  it('point out an analysis made more than a year before the run', async () => {
    const { scorecard } = await renderExpanded();

    expect(scorecard).toHaveTextContent('at revision 2f94b60');
    expect(scorecard).toHaveTextContent('(more than a year before this run)');
  });
});
