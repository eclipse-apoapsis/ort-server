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

import { defaultParseSearch } from '@tanstack/react-router';
import { screen } from '@testing-library/react';
import type { ReactNode } from 'react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import { Identifier, ResolvedLicenses } from '@/api';
import { LicensesAccordion } from '@/components/licenses/licenses-accordion';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  queryState: {
    data: undefined as string[] | undefined,
    isPending: false,
  },
  getOptions: vi.fn(),
}));

vi.mock('@tanstack/react-query', () => ({
  useQuery: () => mocks.queryState,
}));

vi.mock('@/components/licenses/detected-expressions', () => ({
  getDetectedExpressionsOptions: mocks.getOptions,
}));

vi.mock('@/components/licenses', () => ({
  SpdxExpressionBadgeGroup: ({
    expression,
    suffix,
  }: {
    expression: string;
    suffix?: ReactNode;
  }) => (
    <span>
      {expression}
      {suffix}
    </span>
  ),
}));

vi.mock('@/components/loading-indicator', () => ({
  LoadingIndicator: () => <span>Loading data...</span>,
}));

const identifier: Identifier = {
  type: 'Maven',
  namespace: 'com.example',
  name: 'some library',
  version: '1.0/rc%1',
};

const runPath = '/organizations/1/products/2/repositories/3/runs/4' as const;

const renderAccordion = async (
  accordionIdentifier = identifier,
  runId = 42,
  declaredLicenses: string[] = [],
  resolvedLicenses?: ResolvedLicenses,
  hideConcludedLicense = false
) => {
  const result = renderInteractiveWithRouter(
    <LicensesAccordion
      runId={runId}
      identifier={accordionIdentifier}
      declaredLicenses={declaredLicenses}
      resolvedLicenses={resolvedLicenses}
      hideConcludedLicense={hideConcludedLicense}
    />,
    {
      path: runPath,
      routes: [
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
        },
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings',
        },
      ],
    }
  );

  await result.user.click(
    await screen.findByRole('button', { name: 'Licenses' })
  );

  return result;
};

const ALL_FINDINGS = 'Show all findings';

const toUrl = (link: HTMLElement) =>
  new URL(link.getAttribute('href')!, 'http://localhost');

/** The links of the detected licenses, without the link to all findings. */
const getLinkUrls = () =>
  screen
    .getAllByRole('link')
    .filter((link) => link.textContent !== ALL_FINDINGS)
    .map(toUrl);

describe('LicensesAccordion', () => {
  beforeEach(() => {
    mocks.queryState.data = undefined;
    mocks.queryState.isPending = false;
    mocks.getOptions.mockReset();
    mocks.getOptions.mockReturnValue({});
  });

  it('shows a loading indicator while licenses are loading', async () => {
    mocks.queryState.isPending = true;

    await renderAccordion();

    expect(screen.getByText('Loading data...')).toBeVisible();
  });

  it('shows messages when no licenses were declared or detected', async () => {
    mocks.queryState.data = [];

    await renderAccordion();

    expect(screen.getByText('No declared licenses.')).toBeVisible();
    expect(screen.getByText('No licenses detected.')).toBeVisible();
  });

  it('shows only the declared and detected licenses without resolved licenses', async () => {
    mocks.queryState.data = [];

    await renderAccordion();

    expect(screen.queryByText('Concluded:')).not.toBeInTheDocument();
    expect(screen.queryByText('Effective:')).not.toBeInTheDocument();
    expect(screen.queryByText('License Choices:')).not.toBeInTheDocument();
  });

  it('shows the concluded and effective licenses and the applied license choices', async () => {
    mocks.queryState.data = [];

    await renderAccordion(identifier, 42, [], {
      concludedLicense: 'BSD-3-Clause',
      effectiveLicense: 'MIT',
      appliedLicenseChoices: [
        {
          choice: 'MIT',
          comment: 'A comment.',
          source: 'REPOSITORY',
        },
      ],
    });

    expect(
      screen.getByText('Concluded:').parentElement?.nextElementSibling
    ).toHaveTextContent('BSD-3-Clause');
    expect(
      screen.getByText('Effective:').parentElement?.nextElementSibling
    ).toHaveTextContent('MIT');
    expect(
      screen.getByText('License Choices:').parentElement?.nextElementSibling
    ).toHaveTextContent('MIT(configured for the repository)A comment.');
  });

  it('offers help for the resolved licenses and the license choices', async () => {
    mocks.queryState.data = [];

    await renderAccordion(identifier, 42, [], {
      effectiveLicense: 'MIT',
      appliedLicenseChoices: [{ choice: 'MIT', source: 'PACKAGE' }],
    });

    for (const title of [
      'Concluded License',
      'Effective License',
      'License Choices',
    ]) {
      expect(
        screen.getByRole('button', { name: `Help: ${title}` })
      ).toBeVisible();
    }
  });

  it('shows messages when ORT resolved no concluded or effective license', async () => {
    mocks.queryState.data = [];

    await renderAccordion(identifier, 42, [], {});

    expect(screen.getByText('No concluded license.')).toBeVisible();
    expect(screen.getByText('No effective license.')).toBeVisible();
    expect(screen.queryByText('License Choices:')).not.toBeInTheDocument();
  });

  it('shows that the effective license was not determined although there are licenses', async () => {
    mocks.queryState.data = [];

    await renderAccordion(identifier, 42, [], { detectedLicense: 'MIT' });

    expect(screen.getByText('Not determined.')).toBeVisible();
    expect(screen.queryByText('No effective license.')).not.toBeInTheDocument();
  });

  it('hides the concluded license on request', async () => {
    mocks.queryState.data = [];

    await renderAccordion(
      identifier,
      42,
      [],
      { concludedLicense: 'MIT', effectiveLicense: 'MIT' },
      true
    );

    expect(screen.queryByText('Concluded:')).not.toBeInTheDocument();
    expect(screen.getByText('Effective:')).toBeVisible();
  });

  it('renders comma-separated declared and detected licenses in labeled rows', async () => {
    mocks.queryState.data = ['Apache-2.0', 'GPL-2.0-only'];

    const { container } = await renderAccordion(identifier, 42, [
      'MIT',
      'BSD-3-Clause',
    ]);

    expect(container).toHaveTextContent('Declared:');
    expect(container).toHaveTextContent(/MIT,.*BSD-3-Clause/);
    expect(container).toHaveTextContent('Detected:');
    expect(container).toHaveTextContent(/Apache-2\.0,.*GPL-2\.0-only/);
  });

  it('requests the detected expressions of the identifier', async () => {
    mocks.queryState.data = ['MIT'];

    await renderAccordion();

    expect(mocks.getOptions).toHaveBeenCalledWith(
      42,
      'Maven:com.example:some library:1.0/rc%1'
    );
  });

  it('renders one link for a detected license', async () => {
    mocks.queryState.data = ['Apache-2.0'];

    await renderAccordion();
    const links = getLinkUrls();

    expect(screen.getByRole('link', { name: 'Apache-2.0' })).toBeVisible();
    expect(links).toHaveLength(1);
    expect(links[0]?.pathname).toBe(`${runPath}/license-findings`);
  });

  it('uses a project ORT identifier in the query and deep link', async () => {
    const projectIdentifier: Identifier = {
      type: 'Gradle',
      namespace: '',
      name: 'example-project',
      version: '',
    };
    mocks.queryState.data = ['MIT'];

    await renderAccordion(projectIdentifier, 84);

    expect(mocks.getOptions).toHaveBeenCalledWith(
      84,
      'Gradle::example-project:'
    );
    expect(defaultParseSearch(getLinkUrls()[0]!.search)).toMatchObject({
      expression: 'MIT',
      pkg: 'Gradle::example-project:',
    });
  });

  it('keeps multiple expressions in independent exact links', async () => {
    mocks.queryState.data = ['MIT', 'MIT AND Apache-2.0'];

    await renderAccordion();
    const links = getLinkUrls();

    expect(links).toHaveLength(2);
    for (const [index, license] of mocks.queryState.data.entries()) {
      expect(defaultParseSearch(links[index]!.search)).toEqual({
        tab: 'expression',
        expression: license,
        pkg: 'Maven:com.example:some library:1.0/rc%1',
        showExcluded: true,
      });
    }
  });

  it.each([
    { name: 'with detected licenses', licenses: ['MIT'] },
    { name: 'without detected licenses', licenses: [] },
  ])('links to all findings of the package $name', async ({ licenses }) => {
    mocks.queryState.data = licenses;

    await renderAccordion();
    const url = toUrl(screen.getByRole('link', { name: ALL_FINDINGS }));

    expect(url.pathname).toBe(`${runPath}/license-findings`);
    expect(defaultParseSearch(url.search)).toEqual({
      tab: 'package',
      pkg: 'Maven:com.example:some library:1.0/rc%1',
      status: ['INCLUDED', 'CURATED', 'EXCLUDED', 'REMOVED'],
      showExcluded: true,
    });
  });
});
