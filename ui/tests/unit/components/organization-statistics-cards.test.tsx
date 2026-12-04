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

import { renderToStaticMarkup } from 'react-dom/server';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { StatisticsCard } from '@/components/statistics-card';
import { OrganizationVulnerabilitiesStatisticsCard } from '@/routes/organizations/$orgId/-components/organization-vulnerabilities-statistics-card';

type StatisticsCardProps = Parameters<typeof StatisticsCard>[0];

const mocks = vi.hoisted(() => ({
  statisticsCardProps: [] as StatisticsCardProps[],
  useSuspenseQuery: vi.fn(),
}));

vi.mock('@tanstack/react-query', async (importOriginal) => {
  const actual = await importOriginal<typeof import('@tanstack/react-query')>();

  return {
    ...actual,
    useSuspenseQuery: mocks.useSuspenseQuery,
  };
});

vi.mock('@/components/statistics-card', () => ({
  StatisticsCard: (props: StatisticsCardProps) => {
    mocks.statisticsCardProps.push(props);
    return null;
  },
}));

const renderCard = () =>
  renderToStaticMarkup(
    <OrganizationVulnerabilitiesStatisticsCard organizationId={42} />
  );

describe('OrganizationVulnerabilitiesStatisticsCard', () => {
  beforeEach(() => {
    mocks.statisticsCardProps = [];
    mocks.useSuspenseQuery.mockReset();
  });

  it('shows a count of zero as 0', () => {
    mocks.useSuspenseQuery.mockReturnValue({
      data: { vulnerabilitiesCount: 0, vulnerabilitiesCountTotal: 0 },
    });

    renderCard();

    expect(mocks.statisticsCardProps[0]?.value).toBe(0);
  });

  it('shows a missing count as a dash', () => {
    mocks.useSuspenseQuery.mockReturnValue({ data: {} });

    renderCard();

    expect(mocks.statisticsCardProps[0]?.value).toBe('-');
  });
});
