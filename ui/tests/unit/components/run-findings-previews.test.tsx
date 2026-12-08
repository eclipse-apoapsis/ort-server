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

import {
  RuleViolationsPreview,
  VulnerabilitiesPreview,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/-components/findings-previews';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { createOrtRun } from '../fixtures/create-run';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  data: undefined as unknown,
  isError: false,
}));

vi.mock('@tanstack/react-query', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@tanstack/react-query')>()),
  useQuery: () => ({ data: mocks.data, isError: mocks.isError }),
}));

const runPath = '/organizations/1/products/2/repositories/3/runs/4';
const params = { orgId: '1', productId: '2', repoId: '3', runIndex: '4' };

const renderPreview = (run: Parameters<typeof createOrtRun>[0] = {}) =>
  renderInteractiveWithRouter(
    <RuleViolationsPreview
      ortRun={createOrtRun({
        id: 42,
        index: 4,
        jobConfigs: { evaluator: {} },
        jobs: { evaluator: { id: 1, createdAt: '', status: 'FINISHED' } },
        ...run,
      })}
      params={params}
    />,
    {
      path: runPath,
      routes: [
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
          children: [{ path: 'rule-violations' }],
        },
      ],
    }
  );

describe('RuleViolationsPreview', () => {
  beforeEach(() => {
    mocks.data = undefined;
    mocks.isError = false;
    useUserSettingsStore.setState({ packageIdType: 'ORT_ID' });
  });

  it('links a rule violation to its rule and package, with its row opened', async () => {
    mocks.data = {
      data: [
        {
          rule: 'Strong copyleft license',
          severity: 'ERROR',
          id: {
            type: 'Maven',
            namespace: 'org.example',
            name: 'lib',
            version: '1.0',
          },
          message: '',
          howToFix: '',
        },
      ],
      pagination: { totalCount: 1, limit: 6, offset: 0 },
    };

    renderPreview();

    const link = await screen.findByRole('link', {
      name: 'ERROR rule violation Strong copyleft license in Maven:org.example:lib:1.0',
    });
    const search = new URL(link.getAttribute('href')!, 'http://localhost')
      .searchParams;

    expect(link.getAttribute('href')).toMatch(
      new RegExp(`^${runPath}/rule-violations\\?`)
    );
    expect(JSON.parse(search.get('rule')!)).toEqual([
      'Strong copyleft license',
    ]);
    expect(search.get('pkgId')).toBe('Maven:org.example:lib:1.0');
    expect(JSON.parse(search.get('marked')!)).toBe('0');
  });

  it('links a project by its identifier when packages are shown by PURL', async () => {
    useUserSettingsStore.setState({ packageIdType: 'PURL' });
    mocks.data = {
      data: [
        {
          rule: 'Missing license',
          severity: 'WARNING',
          id: { type: 'Gradle', namespace: '', name: 'app', version: '1.0' },
          message: '',
          howToFix: '',
        },
      ],
      pagination: { totalCount: 1, limit: 6, offset: 0 },
    };

    renderPreview();

    const link = await screen.findByRole('link', {
      name: 'WARNING rule violation Missing license in Gradle::app:1.0',
    });
    const search = new URL(link.getAttribute('href')!, 'http://localhost')
      .searchParams;

    expect(search.get('pkgId')).toBe('Gradle::app:1.0');
  });

  it('says when the rule violations could not be loaded', async () => {
    mocks.isError = true;

    renderPreview();

    expect(
      await screen.findByText('The rule violations could not be loaded.')
    ).toBeInTheDocument();
  });

  it('says when the evaluator was not part of the run', async () => {
    renderPreview({ jobConfigs: {}, jobs: {} });

    expect(
      await screen.findByText('The evaluator was not part of this run.')
    ).toBeInTheDocument();
  });

  it('counts an evaluator that the server added to the run', async () => {
    renderPreview({
      jobConfigs: {},
      resolvedJobConfigs: { evaluator: {} },
      jobs: { evaluator: { id: 1, createdAt: '', status: 'RUNNING' } },
    });

    expect(
      await screen.findByText('Waiting for the evaluator.')
    ).toBeInTheDocument();
  });

  it('does not present a failed evaluator without results as clean', async () => {
    mocks.data = {
      data: [],
      pagination: { totalCount: 0, limit: 6, offset: 0 },
    };

    renderPreview({
      jobs: { evaluator: { id: 1, createdAt: '', status: 'FAILED' } },
    });

    expect(
      await screen.findByText('The evaluator failed.')
    ).toBeInTheDocument();
    expect(
      screen.queryByText('No unresolved rule violations.')
    ).not.toBeInTheDocument();
  });

  it('says when the run failed before the evaluator finished', async () => {
    renderPreview({
      status: 'FAILED',
      jobConfigs: { evaluator: {} },
      jobs: {},
    });

    expect(
      await screen.findByText('The run failed before the evaluator finished.')
    ).toBeInTheDocument();
  });

  it('waits for the evaluator to finish', async () => {
    renderPreview({
      jobs: { evaluator: { id: 1, createdAt: '', status: 'RUNNING' } },
    });

    expect(
      await screen.findByText('Waiting for the evaluator.')
    ).toBeInTheDocument();
  });
});

describe('VulnerabilitiesPreview', () => {
  it('shows the EPSS score the vulnerabilities are sorted by', async () => {
    mocks.data = {
      data: [
        {
          vulnerability: {
            externalId: 'CVE-2022-1471',
            references: [
              {
                url: '',
                scoringSystem: 'CVSS:3.1',
                severity: 'CRITICAL',
                score: 9.8,
              },
              {
                url: '',
                scoringSystem: 'EPSS',
                severity: '',
                score: 0.93849,
                vector: '0.99',
              },
            ],
          },
          identifier: {
            type: 'Maven',
            namespace: 'org.yaml',
            name: 'snakeyaml',
            version: '1.30',
          },
          rating: 'CRITICAL',
          resolutions: [],
          unappliedResolutions: [],
          advisor: { name: 'VulnerableCode', capabilities: [] },
        },
      ],
      pagination: { totalCount: 1, limit: 6, offset: 0 },
    };

    renderInteractiveWithRouter(
      <VulnerabilitiesPreview
        ortRun={createOrtRun({
          id: 42,
          index: 4,
          jobConfigs: { advisor: {} },
          jobs: { advisor: { id: 1, createdAt: '', status: 'FINISHED' } },
        })}
        params={params}
      />,
      {
        path: runPath,
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
            children: [{ path: 'vulnerabilities' }],
          },
        ],
      }
    );

    const link = await screen.findByRole('link', {
      name: /CRITICAL vulnerability CVE-2022-1471/,
    });

    expect(link).toHaveTextContent('93.849% EPSS');
    expect(link).not.toHaveTextContent('CVSS');
  });
});
