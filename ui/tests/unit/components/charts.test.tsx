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
import { act, fireEvent, render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import type { ReactNode } from 'react';
import { afterEach, beforeEach, describe, expect, it, vi } from 'vitest';

import type { OrtRunSummary, Vulnerability } from '@/api';
import { getRepositoryRuns } from '@/api/sdk.gen';
import { Cvss4VectorCard } from '@/components/charts/cvss4-vector-card';
import { EpssChart } from '@/components/charts/epss-chart';
import { JobDurations } from '@/components/charts/job-durations';
import { VulnerabilityMetrics } from '@/components/charts/vulnerability-metrics';
import { ChartContainer } from '@/components/ui/chart';
import { TooltipProvider } from '@/components/ui/tooltip';
import { toastError } from '@/lib/toast';

// A link to a run shows where it leads, as the router is not set up here.
vi.mock('@tanstack/react-router', () => ({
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

vi.mock('@/lib/toast', () => ({ toastError: vi.fn() }));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRepositoryRuns: vi.fn(),
}));

// Recharts draws bars only after measuring the page and running its
// animations, neither of which jsdom does. Show the data a bar chart receives
// instead, with a button per bar that clicks it.
vi.mock('recharts', async (importOriginal) => ({
  ...(await importOriginal<typeof import('recharts')>()),
  BarChart: ({
    data,
    onClick,
  }: {
    data?: Record<string, unknown>[];
    onClick?: (state: { activeLabel: string }) => void;
  }) => (
    <ul>
      {data?.map((entry) => (
        <li key={JSON.stringify(entry)}>
          <button
            onClick={() => onClick?.({ activeLabel: String(entry.runId) })}
          >
            {JSON.stringify(entry)}
          </button>
        </li>
      ))}
    </ul>
  ),
}));

const vulnerability = (vector: string, epss?: number): Vulnerability => ({
  externalId: 'CVE-2026-0001',
  references: [
    { url: 'https://example.com/cvss', score: 9.0, vector },
    ...(epss === undefined
      ? []
      : [
          {
            url: 'https://example.com/epss',
            scoringSystem: 'EPSS',
            score: epss,
            vector: String(epss),
          },
        ]),
  ],
});

const CVSS_31 = 'CVSS:3.1/AV:N/AC:L/PR:N/UI:N/S:U/C:H/I:H/A:H';
const CVSS_40 =
  'CVSS:4.0/AV:N/AC:L/AT:N/PR:N/UI:N/VC:H/VI:H/VA:H/SC:N/SI:N/SA:N';

// `ResponsiveContainer` draws the chart only once it has measured a size,
// which jsdom always reports as zero. Recharts measures the client size since
// 3.11.3 and the bounding rectangle before that.
beforeEach(() => {
  vi.spyOn(HTMLElement.prototype, 'clientWidth', 'get').mockReturnValue(400);
  vi.spyOn(HTMLElement.prototype, 'clientHeight', 'get').mockReturnValue(200);
  vi.spyOn(HTMLElement.prototype, 'getBoundingClientRect').mockReturnValue({
    width: 400,
    height: 200,
  } as DOMRect);
});

afterEach(() => {
  vi.restoreAllMocks();
});

describe('VulnerabilityMetrics', () => {
  it('shows the metrics of a new vulnerability', async () => {
    const user = userEvent.setup();
    const { rerender } = render(
      <TooltipProvider>
        <VulnerabilityMetrics vulnerability={vulnerability(CVSS_31, 0.2)} />
      </TooltipProvider>
    );

    expect(screen.getByText(/CVSS 3\.1 Severity Radar/)).toBeInTheDocument();
    expect(screen.getByText(/"score":20/)).toBeInTheDocument();

    rerender(
      <TooltipProvider>
        <VulnerabilityMetrics vulnerability={vulnerability(CVSS_40, 0.7)} />
      </TooltipProvider>
    );

    expect(screen.queryByText(/CVSS 3\.1 Severity Radar/)).toBeNull();
    expect(screen.getByText(/4\.0 Severity Radar/)).toBeInTheDocument();
    expect(screen.getByText(/"score":70/)).toBeInTheDocument();
    expect(screen.getByText(/"percentile":70/)).toBeInTheDocument();

    await user.click(screen.getByRole('tab', { name: 'Macrovector' }));

    expect(screen.getByText('000200')).toBeInTheDocument();
  });
});

describe('Cvss4VectorCard', () => {
  it('shows a new macro vector', () => {
    const macroVector = {
      name: '000000',
      exploitability: 'High',
      complexity: 'High',
      vulnerableSystem: 'High',
      subsequentSystem: 'High',
      exploitation: 'High',
      sequrityRequirements: 'High',
    };
    const { rerender } = render(
      <TooltipProvider>
        <Cvss4VectorCard macroVector={macroVector} />
      </TooltipProvider>
    );

    expect(screen.getAllByText('High')).toHaveLength(6);

    rerender(
      <TooltipProvider>
        <Cvss4VectorCard
          macroVector={{ ...macroVector, name: '111111', complexity: 'Low' }}
        />
      </TooltipProvider>
    );

    expect(screen.getByText('111111')).toBeInTheDocument();
    expect(screen.getAllByText('High')).toHaveLength(5);
    expect(screen.getByText('Low')).toBeInTheDocument();
  });
});

describe('EpssChart', () => {
  it('shows new EPSS data', () => {
    const { rerender } = render(
      <EpssChart epssData={{ score: 0.1, percentile: 0.4 }} />
    );

    expect(screen.getByText(/"percentile":40/)).toBeInTheDocument();

    rerender(<EpssChart epssData={{ score: 0.1, percentile: 0.9 }} />);

    expect(screen.getByText(/"percentile":90/)).toBeInTheDocument();
    expect(screen.queryByText(/"percentile":40/)).toBeNull();
  });
});

describe('ChartContainer', () => {
  it('passes the colors of a new configuration to the chart style', () => {
    const chart = (color: string) => (
      <ChartContainer id='test' config={{ score: { color } }}>
        <div />
      </ChartContainer>
    );
    const { container, rerender } = render(chart('red'));
    const style = () => container.querySelector('style')?.textContent;

    expect(style()).toContain('--color-score: red;');

    rerender(chart('blue'));

    expect(style()).toContain('--color-score: blue;');
    expect(style()).not.toContain('red');
  });
});

describe('JobDurations', () => {
  const run = (index: number): OrtRunSummary =>
    ({
      id: index,
      index,
      organizationId: 1,
      productId: 2,
      repositoryId: 3,
      createdAt: '2026-01-01T00:00:00Z',
      finishedAt: '2026-01-01T00:10:00Z',
      revision: 'main',
      status: 'FINISHED',
      labels: {},
      jobs: {
        analyzer: {
          id: index,
          createdAt: '2026-01-01T00:00:00Z',
          startedAt: '2026-01-01T00:01:00Z',
          finishedAt: '2026-01-01T00:05:00Z',
          status: 'FINISHED',
        },
      },
    }) as OrtRunSummary;

  const respondWithRuns = (...runs: OrtRunSummary[]) =>
    vi.mocked(getRepositoryRuns).mockResolvedValue({
      data: {
        data: runs,
        pagination: { limit: 10, offset: 0, totalCount: runs.length },
      },
    } as Awaited<ReturnType<typeof getRepositoryRuns>>);

  const renderJobDurations = () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const wrapper = ({ children }: { children: ReactNode }) => (
      <QueryClientProvider client={queryClient}>{children}</QueryClientProvider>
    );
    render(<JobDurations repoId='3' pageIndex={0} pageSize={10} />, {
      wrapper,
    });

    return queryClient;
  };

  const row = (runIndex: number) =>
    screen.findByRole('link', { name: `Run ${runIndex}, 4m` });

  it('shows the durations of newly loaded runs', async () => {
    respondWithRuns(run(1));
    const queryClient = renderJobDurations();

    expect(await row(1)).toBeInTheDocument();

    respondWithRuns(run(1), run(2));
    await queryClient.refetchQueries();

    expect(await row(2)).toBeInTheDocument();
  });

  it('links each row to its run', async () => {
    respondWithRuns(run(1), run(2));
    renderJobDurations();

    expect(await row(2)).toHaveAttribute(
      'href',
      '/organizations/1/products/2/repositories/3/runs/2'
    );
  });

  it('includes the time spent on infrastructure when asked to', async () => {
    const user = userEvent.setup();
    respondWithRuns(run(1));
    renderJobDurations();

    await user.click(
      await screen.findByLabelText('Include infrastructure durations')
    );

    expect(
      screen.getByRole('link', { name: 'Run 1, 10m' })
    ).toBeInTheDocument();
  });

  it('shows the time a run took before its first job when infrastructure is included', async () => {
    const user = userEvent.setup();
    respondWithRuns({ ...run(1), status: 'FAILED', jobs: {} });
    renderJobDurations();

    expect(
      await screen.findByRole('link', { name: 'Run 1, no job has started' })
    ).toBeInTheDocument();

    await user.click(screen.getByLabelText('Include infrastructure durations'));

    expect(
      screen.getByRole('link', { name: 'Run 1, 10m' })
    ).toBeInTheDocument();
  });

  it('fades out at the bottom while more runs follow below', async () => {
    // Every element is 200px high here; the runs take 1000px.
    vi.spyOn(HTMLElement.prototype, 'scrollHeight', 'get').mockReturnValue(
      1000
    );
    respondWithRuns(run(1));
    renderJobDurations();
    await row(1);
    const list = screen.getByRole('list', { name: 'Run durations' });

    expect(list).toHaveAttribute('data-more-below');

    list.scrollTop = 800;
    fireEvent.scroll(list);

    expect(list).not.toHaveAttribute('data-more-below');
  });

  it('shares the runs of the page with the runs list, which asks for one more', async () => {
    respondWithRuns(...Array.from({ length: 11 }, (_, i) => run(11 - i)));
    renderJobDurations();

    expect(await row(11)).toBeInTheDocument();
    expect(screen.queryByRole('link', { name: /^Run 1,/ })).toBeNull();
    expect(vi.mocked(getRepositoryRuns)).toHaveBeenCalledWith(
      expect.objectContaining({
        query: { limit: 11, offset: 0, sort: '-index' },
      })
    );
  });

  it('keeps the durations of running jobs growing between polls', async () => {
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(Date.parse('2026-01-01T00:02:00Z'));
    try {
      const running = run(1);
      respondWithRuns({
        ...running,
        finishedAt: undefined,
        status: 'ACTIVE',
        jobs: {
          analyzer: {
            ...running.jobs.analyzer!,
            finishedAt: undefined,
            status: 'RUNNING',
          },
        },
      });
      renderJobDurations();

      expect(
        await screen.findByRole('link', { name: 'Run 1, 1m' })
      ).toBeInTheDocument();

      act(() => vi.advanceTimersByTime(120_000));

      expect(
        screen.getByRole('link', { name: 'Run 1, 3m' })
      ).toBeInTheDocument();
    } finally {
      vi.useRealTimers();
    }
  });

  // A refresh fails while a run is active, so that the clock keeps rendering the chart.
  const failRefreshWhileRunning = async (customRuns: boolean) => {
    vi.useFakeTimers({ toFake: ['Date', 'setInterval', 'clearInterval'] });
    vi.setSystemTime(Date.parse('2026-01-01T00:02:00Z'));
    vi.mocked(toastError).mockClear();
    respondWithRuns({ ...run(1), finishedAt: undefined, status: 'ACTIVE' });
    const queryClient = renderJobDurations();
    await screen.findByRole('link', { name: /^Run 1,/ });

    if (customRuns) {
      await userEvent.setup().click(screen.getAllByRole('radio')[1]!);
      await screen.findByRole('link', { name: /^Run 1,/ });
    }

    vi.mocked(getRepositoryRuns).mockRejectedValue(new Error('Unavailable'));
    await queryClient.refetchQueries();
    act(() => vi.advanceTimersByTime(5_000));
  };

  it('tells once that the runs it asked for could not be refreshed', async () => {
    try {
      await failRefreshWhileRunning(true);

      expect(toastError).toHaveBeenCalledTimes(1);
    } finally {
      vi.useRealTimers();
    }
  });

  it('leaves telling about the runs on the page to the runs list', async () => {
    try {
      await failRefreshWhileRunning(false);

      expect(toastError).not.toHaveBeenCalled();
    } finally {
      vi.useRealTimers();
    }
  });
});
