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

import { screen, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type { OrtRunStatistics, OrtRunSummary } from '@/api';
import { TooltipProvider } from '@/components/ui/tooltip';
import { CompareRunsButton } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components/run-comparison-dialog';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';
import { pageOf } from '../fixtures/table';

const mocks = vi.hoisted(() => ({
  runs: vi.fn(),
  run: vi.fn(),
  statistics: vi.fn(),
}));

vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRepositoryRuns: mocks.runs,
  getRepositoryRun: mocks.run,
  getRunStatistics: mocks.statistics,
}));

const finished = {
  id: 1,
  createdAt: '2026-01-01T00:00:00Z',
  status: 'FINISHED',
} as const;

const createRun = (index: number): OrtRunSummary => ({
  id: index + 100,
  index,
  organizationId: 1,
  productId: 2,
  repositoryId: 3,
  revision: 'main',
  createdAt: '2026-01-01T00:00:00Z',
  jobs: { analyzer: finished, advisor: finished },
  labels: {},
  status: 'FINISHED',
});

// The statistics of each run, by run ID.
const statistics: Record<number, OrtRunStatistics> = {
  101: { issuesCount: 4, vulnerabilitiesCount: 2, packagesCount: 10 },
  102: { issuesCount: 3, vulnerabilitiesCount: 2, packagesCount: 10 },
  103: { issuesCount: 5, vulnerabilitiesCount: 1, packagesCount: 12 },
};

const renderButton = () =>
  renderInteractiveWithRouter(
    <TooltipProvider>
      <CompareRunsButton repositoryId={3} />
    </TooltipProvider>,
    { path: '/runs', routes: [{ path: '/runs' }], withQueryClient: true }
  );

const openDialog = async () => {
  const rendered = renderButton();

  await rendered.user.click(
    await screen.findByRole('button', { name: 'Compare runs' })
  );

  return { ...rendered, dialog: await screen.findByRole('dialog') };
};

// The row of the findings table with the given category.
const rowOf = (dialog: HTMLElement, category: string) =>
  within(dialog).getByRole('rowheader', { name: category }).closest('tr')!;

// The cells of a row of the findings table as screen readers read them, without hidden text.
const cellsOf = (dialog: HTMLElement, category: string) =>
  within(rowOf(dialog, category))
    .getAllByRole('cell')
    .map((cell) => {
      const copy = cell.cloneNode(true) as HTMLElement;
      copy.querySelectorAll('[aria-hidden]').forEach((node) => node.remove());
      return copy.textContent;
    });

describe('CompareRunsButton', () => {
  beforeEach(() => {
    vi.clearAllMocks();
    mocks.runs.mockResolvedValue(
      pageOf([createRun(3), createRun(2), createRun(1)])
    );
    mocks.statistics.mockImplementation(
      ({ path }: { path: { runId: number } }) =>
        Promise.resolve({ data: statistics[path.runId] })
    );
    mocks.run.mockImplementation(
      ({ path }: { path: { ortRunIndex: number } }) =>
        Promise.resolve({
          data: {
            resolvedJobConfigs: {
              analyzer: { allowDynamicVersions: path.ortRunIndex > 2 },
            },
          },
        })
    );
  });

  it('is not shown for a repository with fewer than two runs', async () => {
    mocks.runs.mockResolvedValue(pageOf([createRun(1)]));
    renderButton();

    await vi.waitFor(() => expect(mocks.runs).toHaveBeenCalled());
    expect(
      screen.queryByRole('button', { name: 'Compare runs' })
    ).not.toBeInTheDocument();
  });

  it('compares the newest run with the run before it', async () => {
    const { dialog } = await openDialog();

    expect(
      within(dialog).getByRole('combobox', { name: 'Before' })
    ).toHaveTextContent('Run 2');
    expect(
      within(dialog).getByRole('combobox', { name: 'After' })
    ).toHaveTextContent('Run 3');
  });

  it('keeps comparing the same runs when a newer run starts', async () => {
    const { user, dialog, queryClient } = await openDialog();
    await within(dialog).findByRole('combobox', { name: 'After' });

    mocks.runs.mockResolvedValue(
      pageOf([createRun(4), createRun(3), createRun(2), createRun(1)])
    );
    await queryClient!.refetchQueries();

    // The newer run can be picked, but is not picked by itself.
    await user.click(within(dialog).getByRole('combobox', { name: 'Before' }));
    expect(
      await screen.findByRole('option', { name: /^Run 4/ })
    ).toBeInTheDocument();
    await user.keyboard('{Escape}');

    expect(
      within(dialog).getByRole('combobox', { name: 'Before' })
    ).toHaveTextContent('Run 2');
    expect(
      within(dialog).getByRole('combobox', { name: 'After' })
    ).toHaveTextContent('Run 3');
  });

  it('compares the newest runs again when it is opened again', async () => {
    const { user, dialog } = await openDialog();
    await within(dialog).findByRole('combobox', { name: 'After' });
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(dialog).not.toBeInTheDocument());

    mocks.runs.mockResolvedValue(
      pageOf([createRun(4), createRun(3), createRun(2), createRun(1)])
    );
    await user.click(screen.getByRole('button', { name: 'Compare runs' }));
    const reopened = await screen.findByRole('dialog');

    await vi.waitFor(() =>
      expect(
        within(reopened).getByRole('combobox', { name: 'After' })
      ).toHaveTextContent('Run 4')
    );
    expect(
      within(reopened).getByRole('combobox', { name: 'Before' })
    ).toHaveTextContent('Run 3');
  });

  it('compares the newest runs once they load after a failed refresh on reopening', async () => {
    const { user, dialog, queryClient } = await openDialog();
    await within(dialog).findByRole('combobox', { name: 'After' });
    await user.keyboard('{Escape}');
    await vi.waitFor(() => expect(dialog).not.toBeInTheDocument());

    // The button only asks for the number of runs; the dialog asks for the runs to pick from.
    mocks.runs.mockImplementation(({ query }: { query: { limit: number } }) =>
      query.limit === 1
        ? Promise.resolve(pageOf([createRun(3), createRun(2)]))
        : Promise.reject(new Error('Unavailable'))
    );
    await user.click(screen.getByRole('button', { name: 'Compare runs' }));
    const reopened = await screen.findByRole('dialog');

    expect(
      await within(reopened).findByText('Unable to load the runs.')
    ).toBeVisible();

    mocks.runs.mockResolvedValue(
      pageOf([createRun(4), createRun(3), createRun(2), createRun(1)])
    );
    await queryClient!.refetchQueries();

    await vi.waitFor(() =>
      expect(
        within(reopened).getByRole('combobox', { name: 'After' })
      ).toHaveTextContent('Run 4')
    );
  });

  it('says when the runs cannot be loaded', async () => {
    // The button only asks for the number of runs; the dialog asks for the runs to pick from.
    mocks.runs.mockImplementation(({ query }: { query: { limit: number } }) =>
      query.limit === 1
        ? Promise.resolve(pageOf([createRun(3), createRun(2)]))
        : Promise.reject(new Error('Unavailable'))
    );
    const { dialog } = await openDialog();

    expect(
      await within(dialog).findByText('Unable to load the runs.')
    ).toBeVisible();
  });

  it('shows the counts of both runs with the change', async () => {
    const { dialog } = await openDialog();

    await within(dialog).findByRole('rowheader', { name: 'Issues' });
    expect(cellsOf(dialog, 'Issues')).toEqual(['3', '5', '2 more than run 2']);
    expect(cellsOf(dialog, 'Vulnerabilities')).toEqual([
      '2',
      '1',
      '1 fewer than run 2',
    ]);
    expect(cellsOf(dialog, 'Packages')).toEqual([
      '10',
      '12',
      '2 more than run 2',
    ]);
  });

  it('marks more findings as worse, but not more packages', async () => {
    const { dialog } = await openDialog();

    await within(dialog).findByRole('rowheader', { name: 'Issues' });
    expect(within(rowOf(dialog, 'Issues')).getByText('+2')).toHaveClass(
      'text-err'
    );
    expect(
      within(rowOf(dialog, 'Vulnerabilities')).getByText('−1')
    ).toHaveClass('text-ok');
    expect(within(rowOf(dialog, 'Packages')).getByText('+2')).toHaveClass(
      'text-muted-foreground'
    );
  });

  it('shows no count for a job that did not finish', async () => {
    const { dialog } = await openDialog();

    await within(dialog).findByRole('rowheader', { name: 'Rule violations' });
    expect(cellsOf(dialog, 'Rule violations')).toEqual([
      'Not available',
      'Not available',
      'Not available',
    ]);
  });

  it('swaps the run before and the run after', async () => {
    const { user, dialog } = await openDialog();

    await user.click(
      within(dialog).getByRole('button', { name: 'Swap the runs' })
    );

    expect(
      within(dialog).getByRole('combobox', { name: 'Before' })
    ).toHaveTextContent('Run 3');
    expect(
      within(dialog).getByRole('combobox', { name: 'After' })
    ).toHaveTextContent('Run 2');
  });

  it('asks for two different runs when the same run is picked twice', async () => {
    const { user, dialog } = await openDialog();

    await user.click(within(dialog).getByRole('combobox', { name: 'Before' }));
    await user.click(await screen.findByRole('option', { name: /^Run 3/ }));

    expect(
      await within(dialog).findByText('Pick two different runs to compare.')
    ).toBeVisible();
  });

  it('shows how the resolved job configurations differ', async () => {
    const { dialog } = await openDialog();

    expect(
      await within(dialog).findByText('0 added, 0 removed, 1 modified')
    ).toBeVisible();
    expect(
      within(dialog).getByText('analyzer.allowDynamicVersions')
    ).toBeVisible();
  });

  it('says when a run has no resolved job configuration', async () => {
    mocks.run.mockResolvedValue({ data: {} });
    const { dialog } = await openDialog();

    expect(
      await within(dialog).findByText(
        'Resolved job configuration is not available for one of the selected runs.'
      )
    ).toBeVisible();
  });
});
