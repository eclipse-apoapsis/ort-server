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

import type { OrtRun, PostRepositoryRun } from '@/api';
import { RerunButton } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components/rerun-button';
import { createOrtRun } from '../fixtures/create-run';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  run: undefined as OrtRun | undefined,
  runError: undefined as Error | undefined,
  postRun: vi.fn(),
}));

vi.mock('@/api/@tanstack/react-query.gen', () => ({
  getRepositoryRunOptions: () => ({
    queryKey: ['repository-run'],
    queryFn: () => {
      if (mocks.runError) throw mocks.runError;
      return mocks.run;
    },
  }),
  getOrganizationOptions: () => ({
    queryKey: ['organization'],
    queryFn: () => ({ id: 1, name: 'Org' }),
  }),
  getProductOptions: () => ({
    queryKey: ['product'],
    queryFn: () => ({ id: 2, name: 'Product' }),
  }),
  getRepositoryOptions: () => ({
    queryKey: ['repository'],
    queryFn: () => ({ id: 3, url: 'https://example.com/repo.git' }),
  }),
  postRepositoryRunMutation: () => ({ mutationFn: mocks.postRun }),
  getRepositoryRunsQueryKey: () => [{ _id: 'getRepositoryRuns' }],
}));

vi.mock('@/hooks/use-user', () => ({
  useUser: () => ({ isSuperuser: false }),
}));

const repoPath = '/organizations/1/products/2/repositories/3';
const repoRoute =
  '/organizations/$orgId/products/$productId/repositories/$repoId';

const renderButton = (canTriggerRun = true) =>
  renderInteractiveWithRouter(
    <RerunButton
      orgId='1'
      productId='2'
      repoId='3'
      runIndex={34}
      canTriggerRun={canTriggerRun}
    />,
    {
      path: `${repoPath}/runs`,
      withQueryClient: true,
      routes: [
        { path: `${repoRoute}/runs` },
        { path: `${repoRoute}/runs/$runIndex` },
        { path: `${repoRoute}/create-run` },
      ],
    }
  );

describe('RerunButton', () => {
  beforeEach(() => {
    mocks.run = createOrtRun({
      index: 34,
      repositoryId: 3,
      revision: 'develop',
      resolvedRevision: '0a945b8c3d',
      jobConfigs: { analyzer: { keepAliveWorker: true } },
    });
    mocks.runError = undefined;
    mocks.postRun.mockReset();
    mocks.postRun.mockResolvedValue({ id: 99, index: 35, repositoryId: 3 });
  });

  const sentRequest = () =>
    (mocks.postRun.mock.calls[0]?.[0] as { body: PostRepositoryRun }).body;

  it('starts the run on the latest commit and opens it', async () => {
    const { router, user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));
    await user.click(await screen.findByRole('button', { name: 'Start run' }));

    await vi.waitFor(() =>
      expect(router.state.location.pathname).toBe(`${repoPath}/runs/35`)
    );
    expect(sentRequest()).toEqual({
      revision: 'develop',
      labels: {},
      jobConfigs: { analyzer: {} },
    });
  });

  it('starts the run on the same commit when chosen', async () => {
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));
    await user.click(
      await screen.findByRole('radio', { name: /Same commit as run 34/ })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    await vi.waitFor(() => expect(mocks.postRun).toHaveBeenCalled());
    expect(sentRequest().revision).toBe('0a945b8c3d');
  });

  it('offers the latest commit again when opened again', async () => {
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));
    await user.click(
      await screen.findByRole('radio', { name: /Same commit as run 34/ })
    );
    await user.keyboard('{Escape}');
    await user.click(screen.getByRole('button', { name: 'Rerun' }));

    expect(
      await screen.findByRole('radio', { name: /Latest commit of develop/ })
    ).toBeChecked();
  });

  it('names the default branch for a run started without a revision', async () => {
    mocks.run = createOrtRun({
      index: 34,
      revision: '',
      resolvedRevision: null,
    });
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));

    expect(await screen.findByText(/Runs on/)).toHaveTextContent(
      'Runs on the default branch'
    );
  });

  it('starts the run from its loaded configuration when a refresh fails', async () => {
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));
    await screen.findByRole('radio', { name: /Latest commit of develop/ });
    await user.keyboard('{Escape}');
    mocks.runError = new Error('Unavailable');
    await user.click(screen.getByRole('button', { name: 'Rerun' }));

    await vi.waitFor(() =>
      expect(screen.getByRole('button', { name: 'Start run' })).toBeEnabled()
    );
  });

  it('offers no choice for a run on a commit', async () => {
    mocks.run = createOrtRun({
      index: 34,
      revision: '0a945b8c3d',
      resolvedRevision: '0a945b8c3d',
    });
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));

    expect(await screen.findByText(/Runs on commit/)).toHaveTextContent(
      'Runs on commit 0a945b8'
    );
    expect(screen.queryByRole('radio')).not.toBeInTheDocument();
  });

  it('links to the form to change the configuration first', async () => {
    const { user } = renderButton();

    await user.click(await screen.findByRole('button', { name: 'Rerun' }));

    expect(
      await screen.findByRole('link', { name: 'Change configuration…' })
    ).toHaveAttribute('href', `${repoPath}/create-run?rerunIndex=34`);
  });

  it('is disabled without permission', async () => {
    renderButton(false);

    expect(await screen.findByRole('button', { name: 'Rerun' })).toBeDisabled();
  });
});
