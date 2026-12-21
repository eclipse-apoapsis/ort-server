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

import { defaultStringifySearch } from '@tanstack/react-router';
import { act, screen, waitFor, within } from '@testing-library/react';
import { beforeEach, describe, expect, it, vi } from 'vitest';

import type {
  DetectedLicenseFinding,
  DetectedLicensesInfo,
  Identifier,
} from '@/api';
import { HelpPanel } from '@/components/help/help-panel';
import { buildSwhContentUrl } from '@/lib/software-heritage';
import { DetectedLicensesView } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/-components/detected-licenses-view';
import { detectedLicensesSearchParameterSchema } from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const mocks = vi.hoisted(() => ({
  run: vi.fn(),
  info: vi.fn(),
  licenses: vi.fn(),
  expressions: vi.fn(),
  packages: vi.fn(),
  findings: vi.fn(),
  copyrights: vi.fn(),
}));

// Keep the real generated query options and query cache; mock only the SDK boundary.
vi.mock('@/api/sdk.gen', async (importOriginal) => ({
  ...(await importOriginal<typeof import('@/api/sdk.gen')>()),
  getRepositoryRun: mocks.run,
  getRunDetectedLicensesInfo: mocks.info,
  getRunDetectedLicenseSummaries: mocks.licenses,
  getRunDetectedLicenseExpressionSummaries: mocks.expressions,
  getRunDetectedLicensePackageSummaries: mocks.packages,
  getRunLicenseFindings: mocks.findings,
  getRunCopyrightFindings: mocks.copyrights,
}));

// Poll quickly, so that the tests for an active run do not have to wait.
vi.mock('@/config', async (importOriginal) => {
  const original = await importOriginal<typeof import('@/config')>();
  return { config: { ...original.config, pollInterval: 50 } };
});

const routePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/';
const runPath =
  '/organizations/1/products/2/repositories/3/runs/4/license-findings';

const identifier: Identifier = {
  type: 'Maven',
  namespace: 'com.example',
  name: 'lib',
  version: '1.0',
};

const finding: DetectedLicenseFinding = {
  identifier,
  path: 'LICENSE',
  startLine: 1,
  endLine: 20,
  score: 100,
  scanner: {
    name: 'ScanCode',
    version: '32.4.1',
    configuration: '--copyright --license',
  },
  provenance: {
    vcs: {
      type: 'GIT',
      url: 'https://example.com/lib.git',
      revision: '0123456789abcdef0123456789abcdef01234567',
      path: '',
    },
  },
  expression: 'Apache-2.0 OR MIT',
  detectedExpression: 'Apache-2.0 OR MIT',
  status: 'INCLUDED',
  licenses: ['Apache-2.0', 'MIT'],
  notChosenLicenses: ['Apache-2.0'],
  pathExcludes: [],
};

const page = <T,>(data: T[], totalCount = data.length) => ({
  status: 200,
  headers: {},
  data: { data, pagination: { limit: 10, offset: 0, totalCount } },
});

// By default, the findings are from a single scanner, so that there is no filter for the scanner.
const setInfo = (
  info: Omit<DetectedLicensesInfo, 'scanners'> & { scanners?: string[] }
) =>
  mocks.info.mockResolvedValue({ data: { scanners: ['ScanCode'], ...info } });

const renderView = (search: Record<string, unknown> = {}) =>
  renderInteractiveWithRouter(
    <>
      <DetectedLicensesView />
      <HelpPanel />
    </>,
    {
      path: runPath + defaultStringifySearch(search),
      routes: [
        {
          path: routePath,
          validateSearch: detectedLicensesSearchParameterSchema.parse,
        },
      ],
      withQueryClient: true,
    }
  );

const lastQuery = (mock: typeof mocks.findings) =>
  mock.mock.calls.at(-1)![0].query;

beforeEach(() => {
  vi.clearAllMocks();
  useUserSettingsStore.setState({ packageIdType: 'ORT_ID' });
  mocks.run.mockResolvedValue({ data: { id: 42, status: 'FINISHED' } });
  setInfo({
    state: 'CONFIGURED',
    categories: [{ name: 'permissive', description: 'Permissive licenses.' }],
  });
  mocks.licenses.mockResolvedValue(
    page([
      {
        license: 'MIT',
        categories: ['permissive'],
        findingCount: 3,
        packageCount: 2,
      },
      {
        license: 'LicenseRef-unknown',
        categories: [],
        findingCount: 1,
        packageCount: 1,
      },
    ])
  );
  mocks.expressions.mockResolvedValue(page([], 5));
  mocks.packages.mockResolvedValue(page([], 7));
  mocks.copyrights.mockResolvedValue(page([], 9));
  mocks.findings.mockResolvedValue(page([finding]));
});

describe('DetectedLicensesView', () => {
  it('shows the licenses, the counts of the tabs, and the findings', async () => {
    renderView();

    expect(await screen.findByText('LicenseRef-unknown')).toBeVisible();
    await waitFor(() => {
      for (const [name, count] of [
        [/Licenses/, '2'],
        [/Expressions/, '5'],
        [/Packages/, '7'],
        [/Copyrights/, '9'],
      ] as const) {
        expect(screen.getByRole('tab', { name })).toHaveTextContent(count);
      }
    });

    expect(screen.getByText('Uncategorized')).toBeVisible();
    expect(await screen.findByText('Findings (1)')).toBeVisible();
    expect(screen.getByText('Maven:com.example:lib:1.0')).toBeVisible();
    // The license that a license choice did not select is struck through.
    expect(screen.getByText('Apache-2.0')).toHaveClass('line-through');

    expect(lastQuery(mocks.licenses)).toMatchObject({
      status: 'INCLUDED,CURATED',
      includeExcluded: false,
      limit: 10,
      offset: 0,
      sort: '-packageCount,license',
    });
    // The lists of the other tabs are only requested for their counts.
    expect(lastQuery(mocks.expressions)).toMatchObject({ limit: 1 });
    expect(mocks.licenses.mock.calls[0]![0].headers).toEqual({
      Prefer: 'respond-async',
    });
  });

  it('filters the findings by the selected license and keeps it in the URL', async () => {
    const { user, router } = renderView();

    const row = (await screen.findByText('LicenseRef-unknown')).closest('tr')!;
    await user.click(row);

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({
        license: 'LicenseRef-unknown',
      })
    );
    expect(router.state.location.search).toMatchObject({
      license: 'LicenseRef-unknown',
    });
    expect(screen.getByText('License: LicenseRef-unknown')).toBeVisible();

    await user.click(
      screen.getByRole('button', {
        name: 'Remove filter License: LicenseRef-unknown',
      })
    );

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('license')
    );
  });

  it('names the rule violation the findings are filtered for', async () => {
    const pkg = 'NPM::dom-query:3.7.1';
    const { user, router } = renderView({
      tab: 'license',
      license: 'GPL-2.0-only',
      pkg,
      showExcluded: true,
      violatedRule: 'NO_STRONG_COPYLEFT',
    });

    const line = await screen.findByText(/which violates the rule/);
    expect(line).toHaveTextContent(
      `Showing where GPL-2.0-only was detected in ${pkg}, which violates the rule NO_STRONG_COPYLEFT.`
    );
    expect(
      screen.getByRole('link', { name: 'Back to rule violations' })
    ).toBeVisible();

    // The copyrights of the license keep the license and the package selected, so the rule is still named.
    await user.click(
      within(
        screen.getByRole('complementary', { name: 'Selected license' })
      ).getByRole('button', { name: 'Copyrights' })
    );

    await waitFor(() =>
      expect(router.state.location.search).toMatchObject({ tab: 'copyright' })
    );
    expect(screen.getByText(/which violates the rule/)).toBeVisible();

    await user.click(
      screen.getByRole('button', { name: `Remove filter Package: ${pkg}` })
    );

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('violatedRule')
    );
    expect(screen.queryByText(/which violates the rule/)).toBeNull();
  });

  it('offers filter presets with the number of entries each shows', async () => {
    setInfo({
      state: 'CONFIGURED',
      categories: [
        { name: 'copyleft-strong', description: '' },
        { name: 'commercial', description: '' },
        { name: 'property:non-commercial', description: '' },
        { name: 'permissive', description: '' },
      ],
    });
    type Query = Record<string, unknown>;
    const counts =
      (byFilter: (query: Query) => number | undefined, fallback: number) =>
      ({ query }: { query: Query }) =>
        Promise.resolve(page([], byFilter(query) ?? fallback));
    mocks.licenses.mockImplementation(
      counts(
        (q) =>
          q.category === 'copyleft-strong'
            ? 3
            : q.category === 'commercial,property:non-commercial'
              ? 4
              : q.uncategorized
                ? 1
                : q.status === 'CURATED,EXCLUDED,REMOVED'
                  ? 6
                  : undefined,
        2
      )
    );
    mocks.copyrights.mockImplementation(
      counts((q) => (q.status === 'UNMATCHED,GARBAGE' ? 8 : undefined), 9)
    );
    const { user, router } = renderView();

    const preset = (name: string) =>
      screen.getByRole('radio', { name: new RegExp(`^${name}`) });
    await waitFor(() => expect(preset('Copyleft')).toHaveTextContent('3'));
    expect(preset('Not open source')).toHaveTextContent('4');
    expect(preset('Not classified')).toHaveTextContent('1');
    expect(preset('Changed by configuration')).toHaveTextContent('6');
    expect(preset('Missing from NOTICE files')).toHaveTextContent('8');

    await user.click(preset('Not open source'));

    await waitFor(() =>
      expect(router.state.location.search).toMatchObject({
        categories: ['commercial', 'property:non-commercial'],
      })
    );
    expect(preset('Not open source')).toBeChecked();

    await user.click(preset('Not open source'));

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('categories')
    );
    expect(preset('Not open source')).not.toBeChecked();
  });

  it('shows the expressions and packages of the selected license beside the table', async () => {
    mocks.expressions.mockResolvedValue(
      page(
        [
          {
            expression: 'Apache-2.0 OR MIT',
            licenses: ['Apache-2.0', 'MIT'],
            findingCount: 2,
            packageCount: 1,
          },
        ],
        4
      )
    );
    mocks.packages.mockResolvedValue(
      page(
        [
          {
            identifier,
            isProject: false,
            excluded: false,
            findingCount: 2,
            expressionCount: 1,
          },
        ],
        6
      )
    );
    const { user, router } = renderView();

    const row = (await screen.findByText('MIT', { selector: 'td' })).closest(
      'tr'
    )!;
    await user.click(row);

    const panel = await screen.findByRole('complementary', {
      name: 'Selected license',
    });
    expect(
      await within(panel).findByRole('button', {
        name: 'Apache-2.0 OR MIT, 2 findings',
      })
    ).toBeVisible();
    expect(
      within(panel).getByRole('button', {
        name: 'Maven:com.example:lib:1.0, 2 findings',
      })
    ).toBeVisible();
    expect(within(panel).getByText('1 finding in 6 packages')).toBeVisible();
    expect(mocks.packages).toHaveBeenCalledWith(
      expect.objectContaining({
        query: expect.objectContaining({
          license: 'MIT',
          limit: 5,
          sort: '-findingCount',
        }),
      })
    );

    await user.click(
      within(panel).getByRole('button', {
        name: 'Apache-2.0 OR MIT, 2 findings',
      })
    );

    await waitFor(() =>
      expect(router.state.location.search).toMatchObject({
        license: 'MIT',
        expression: 'Apache-2.0 OR MIT',
      })
    );

    await user.click(
      within(panel).getByRole('button', { name: 'Clear the selected license' })
    );

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('license')
    );
    expect(
      screen.queryByRole('complementary', { name: 'Selected license' })
    ).not.toBeInTheDocument();
  });

  it('shows the findings changed by package configurations when that is chosen', async () => {
    const { user, router } = renderView();
    await screen.findByText('LicenseRef-unknown');

    await user.click(
      screen.getByRole('button', { name: 'Findings: In the result' })
    );
    await user.click(
      await screen.findByRole('menuitemradio', {
        name: /Changed by package configurations/,
      })
    );

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({
        status: 'CURATED,EXCLUDED,REMOVED',
      })
    );
    expect(router.state.location.search).toMatchObject({
      status: ['CURATED', 'EXCLUDED', 'REMOVED'],
    });

    // The choice of findings has no badge, but clearing the filters returns it to the default.
    await user.click(screen.getByRole('button', { name: 'Clear 1 filter' }));

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('status')
    );
    expect(
      screen.getByRole('button', { name: 'Findings: In the result' })
    ).toBeInTheDocument();
  });

  it('searches the table of the open tab by name', async () => {
    const { user, router } = renderView();

    await user.type(
      await screen.findByRole('searchbox', { name: 'Search licenses' }),
      'mi'
    );

    await waitFor(() =>
      expect(router.state.location.search).toMatchObject({ search: 'mi' })
    );
    expect(mocks.licenses).toHaveBeenCalledWith(
      expect.objectContaining({
        query: expect.objectContaining({ search: 'mi' }),
      })
    );
    expect(lastQuery(mocks.findings)).not.toHaveProperty('search');

    await user.click(screen.getByRole('tab', { name: /^Expressions/ }));

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('search')
    );
    expect(
      screen.getByRole('searchbox', { name: 'Search expressions' })
    ).toHaveValue('');

    await user.click(screen.getByRole('tab', { name: /^Copyrights/ }));
    await user.type(
      screen.getByRole('searchbox', { name: 'Search copyrights' }),
      'acme'
    );

    await waitFor(() =>
      expect(lastQuery(mocks.copyrights)).toMatchObject({ search: 'acme' })
    );
  });

  it('shows statuses that match no choice as a custom choice', async () => {
    const { user } = renderView({ status: ['INCLUDED', 'REMOVED'] });
    await screen.findByText('LicenseRef-unknown');

    await user.click(screen.getByRole('button', { name: 'Findings: Custom' }));

    expect(
      await screen.findByRole('menuitemcheckbox', { name: 'Included' })
    ).toBeChecked();
    expect(
      screen.getByRole('menuitemcheckbox', { name: 'Removed' })
    ).toBeChecked();
    expect(
      screen.getByRole('menuitemcheckbox', { name: 'Curated' })
    ).not.toBeChecked();
  });

  it('lists the categories for properties apart and shows the selected ones as badges', async () => {
    setInfo({
      state: 'CONFIGURED',
      categories: [
        { name: 'permissive', description: 'Permissive licenses.' },
        { name: 'property:patent-clause', description: '' },
      ],
    });
    const { user, router } = renderView();
    await screen.findByText('LicenseRef-unknown');

    await user.click(screen.getByRole('button', { name: 'Categories' }));
    const properties = await screen.findByRole('group', { name: 'Properties' });
    expect(
      within(properties).getByRole('option', { name: 'property:patent-clause' })
    ).toBeVisible();

    await user.click(screen.getByRole('option', { name: /^permissive/ }));
    await user.click(
      screen.getByRole('option', { name: /^\(uncategorized\)/ })
    );

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({
        category: 'permissive',
        uncategorized: true,
      })
    );
    await user.keyboard('{Escape}');

    await user.click(
      screen.getByRole('button', {
        name: 'Remove filter Category: permissive',
      })
    );

    await waitFor(() =>
      expect(router.state.location.search).toMatchObject({ categories: [] })
    );
    expect(lastQuery(mocks.findings).category).toBeUndefined();
  });

  it('shows the filters set in the menu of more filters as badges', async () => {
    const { user, router } = renderView();
    await screen.findByText('LicenseRef-unknown');

    await user.click(screen.getByRole('button', { name: 'More filters' }));
    await user.click(
      await screen.findByRole('switch', {
        name: 'Include excluded packages and projects',
      })
    );

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({ includeExcluded: true })
    );
    await user.keyboard('{Escape}');

    await user.click(
      screen.getByRole('button', {
        name: 'Remove filter With excluded packages and projects',
      })
    );

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('showExcluded')
    );
    expect(lastQuery(mocks.findings)).toMatchObject({ includeExcluded: false });
  });

  it('clears the filters of the other tabs too', async () => {
    setInfo({ state: 'RESOLVED', categories: [] });
    const { user, router } = renderView({
      tab: 'copyright',
      hideNotChosen: true,
      license: 'MIT',
      showExcluded: true,
    });

    // Neither applying the license choices nor the license filter the copyrights here, so they have no badge.
    await user.click(
      await screen.findByRole('button', { name: 'Clear 1 filter' })
    );

    await waitFor(() =>
      expect(router.state.location.search).not.toHaveProperty('showExcluded')
    );
    expect(router.state.location.search).not.toHaveProperty('hideNotChosen');
    expect(router.state.location.search).not.toHaveProperty('license');
  });

  it('shows only the findings of projects or of packages', async () => {
    const { user, router } = renderView();
    await screen.findByText('LicenseRef-unknown');
    await user.click(screen.getByRole('button', { name: 'More filters' }));

    await user.click(screen.getByRole('radio', { name: 'Projects' }));

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({ isProject: true })
    );
    expect(lastQuery(mocks.licenses)).toMatchObject({ isProject: true });
    expect(lastQuery(mocks.copyrights)).toMatchObject({ isProject: true });
    expect(router.state.location.search).toMatchObject({ subject: 'project' });

    await user.click(screen.getByRole('radio', { name: 'Packages' }));

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({ isProject: false })
    );

    await user.click(screen.getByRole('radio', { name: 'All' }));

    await waitFor(() =>
      expect(lastQuery(mocks.findings).isProject).toBeUndefined()
    );
    expect(router.state.location.search).not.toHaveProperty('subject');
  });

  it('shows only the findings of a scanner', async () => {
    setInfo({
      state: 'CONFIGURED',
      categories: [],
      scanners: ['Provenant', 'ScanCode'],
    });

    const { user, router } = renderView();
    await screen.findByText('LicenseRef-unknown');
    await user.click(screen.getByRole('button', { name: 'More filters' }));

    await user.click(await screen.findByRole('radio', { name: 'Provenant' }));

    await waitFor(() =>
      expect(lastQuery(mocks.findings)).toMatchObject({ scanner: 'Provenant' })
    );
    expect(lastQuery(mocks.licenses)).toMatchObject({ scanner: 'Provenant' });
    expect(lastQuery(mocks.copyrights)).toMatchObject({ scanner: 'Provenant' });
    expect(router.state.location.search).toMatchObject({
      scanner: 'Provenant',
    });

    await user.click(screen.getByRole('radio', { name: 'All scanners' }));

    await waitFor(() =>
      expect(lastQuery(mocks.findings).scanner).toBeUndefined()
    );
    expect(router.state.location.search).not.toHaveProperty('scanner');
  });

  it('has no filter for the scanner if all findings are from the same scanner', async () => {
    const { user } = renderView();
    await screen.findByText('LicenseRef-unknown');
    await user.click(screen.getByRole('button', { name: 'More filters' }));

    expect(
      await screen.findByRole('radiogroup', { name: 'Packages and projects' })
    ).toBeVisible();

    expect(screen.queryByRole('radiogroup', { name: 'Scanner' })).toBeNull();
    expect(lastQuery(mocks.findings).scanner).toBeUndefined();
  });

  it('shows and sorts packages by their package URL if that is set by the user', async () => {
    const purl = 'pkg:maven/com.example/lib@1.0';
    const project = { ...identifier, type: 'Gradle', name: 'project' };
    useUserSettingsStore.setState({ packageIdType: 'PURL' });
    mocks.findings.mockResolvedValue(page([{ ...finding, purl }]));
    mocks.packages.mockResolvedValue(
      page([
        {
          identifier,
          purl,
          isProject: false,
          excluded: false,
          findingCount: 1,
          expressionCount: 1,
        },
        {
          identifier: project,
          isProject: true,
          excluded: false,
          findingCount: 1,
          expressionCount: 1,
        },
      ])
    );

    const { user } = renderView({
      tab: 'package',
      pkg: 'Maven:com.example:lib:1.0',
    });

    // The package is shown with its package URL in the table, in the findings, in the panel of the selection, and as
    // the selected package.
    expect(await screen.findAllByText(purl)).toHaveLength(3);
    expect(screen.getByText(`Package: ${purl}`)).toBeVisible();
    expect(screen.queryByText('Maven:com.example:lib:1.0')).toBeNull();

    // Projects have no package URL.
    expect(screen.getByText('Gradle:com.example:project:1.0')).toBeVisible();

    expect(lastQuery(mocks.packages).sort).toBe('-findingCount,purl');
    expect(lastQuery(mocks.findings).sort).toBe('purl,path');

    // The package is still selected by its identifier.
    await user.click(screen.getByRole('button', { name: purl }));
    expect(lastQuery(mocks.findings).identifier).toBe(
      'Maven:com.example:lib:1.0'
    );
  });

  it('shows the copyrights of a license on the copyrights tab', async () => {
    const { user, router } = renderView();

    const row = (await screen.findByText('MIT', { selector: 'td' })).closest(
      'tr'
    )!;
    await user.click(
      within(row).getByRole('button', { name: 'Copyrights for MIT' })
    );

    await waitFor(() =>
      expect(lastQuery(mocks.copyrights)).toMatchObject({
        license: 'MIT',
        status: 'MATCHED',
        sort: 'identifier,path',
      })
    );
    expect(router.state.location.search).toMatchObject({
      tab: 'copyright',
      license: 'MIT',
    });
    expect(screen.queryByText(/^Findings/)).not.toBeInTheDocument();
  });

  it('explains that the configuration was not applied and disables the filters that need it', async () => {
    setInfo({ state: 'RESOLVED', categories: [] });

    const { user } = renderView({ status: ['REMOVED'], hideNotChosen: true });

    expect(
      await screen.findByText('The configuration was not applied')
    ).toBeVisible();
    expect(screen.getByRole('button', { name: /^Findings:/ })).toBeDisabled();
    // The presets need the configuration, as they filter by categories and statuses.
    expect(
      screen.getByRole('radio', { name: 'Not classified' })
    ).toBeDisabled();
    expect(screen.getByRole('button', { name: 'Categories' })).toBeDisabled();
    await user.click(screen.getByRole('button', { name: 'More filters' }));
    expect(
      await screen.findByRole('switch', { name: 'Apply license choices' })
    ).toBeDisabled();

    await waitFor(() => expect(mocks.findings).toHaveBeenCalled());
    const query = lastQuery(mocks.findings);
    expect(query.status).toBeUndefined();
    expect(query.hideNotChosen).toBeUndefined();
  });

  it('shows the table as the panel of the selected tab', async () => {
    renderView();

    const panel = await screen.findByRole('tabpanel', { name: /Licenses/ });

    expect(await within(panel).findByText('LicenseRef-unknown')).toBeVisible();
  });

  it('links the file of a finding to Software Heritage by its content', async () => {
    const sha1git = '8baef1b4abc478178b004d62031cf7fe6db6f903';
    mocks.findings.mockResolvedValue(
      page([
        { ...finding, sha1git },
        { ...finding, path: 'NOTICE' },
      ])
    );

    renderView();

    const links = await screen.findAllByRole('link', {
      name: 'Software Heritage',
    });

    // The finding without a Git blob ID has no link.
    expect(links).toHaveLength(1);
    expect(links[0]).toHaveAttribute(
      'href',
      buildSwhContentUrl(sha1git, 'LICENSE', 1, 20)
    );
  });

  it('shows the scanner and the scanned repository of a finding', async () => {
    const { user } = renderView();

    await user.click(
      await screen.findByRole('button', {
        name: 'Scanner and provenance: ScanCode 32.4.1',
      })
    );

    expect(await screen.findByText('--copyright --license')).toBeVisible();
    expect(screen.getByText('Scanned repository')).toBeVisible();
    expect(screen.getByText('https://example.com/lib.git')).toBeVisible();
    expect(
      screen.getByText('0123456789abcdef0123456789abcdef01234567')
    ).toBeVisible();
    expect(screen.queryByText('Sub-repository')).toBeNull();
  });

  it('shows the scanned source artifact and the sub-repository of a finding', async () => {
    mocks.findings.mockResolvedValue(
      page([
        {
          ...finding,
          provenance: {
            sourceArtifact: {
              url: 'https://example.com/lib-sources.jar',
              hashValue: 'da39a3ee5e6b4b0d3255bfef95601890afd80709',
              hashAlgorithm: 'SHA-1',
            },
          },
        },
        {
          ...finding,
          path: 'sub/NOTICE',
          scanner: { ...finding.scanner, name: 'Provenant', version: '1.0.16' },
          provenance: { ...finding.provenance, subRepositoryPath: 'sub' },
        },
      ])
    );

    const { user } = renderView();

    await user.click(
      await screen.findByRole('button', {
        name: 'Scanner and provenance: ScanCode 32.4.1',
      })
    );

    expect(await screen.findByText('Scanned source artifact')).toBeVisible();
    expect(
      screen.getByText('https://example.com/lib-sources.jar')
    ).toBeVisible();
    expect(screen.getByText('SHA-1')).toBeVisible();

    await user.keyboard('{Escape}');
    await user.click(
      screen.getByRole('button', {
        name: 'Scanner and provenance: Provenant 1.0.16',
      })
    );

    expect(await screen.findByText('Sub-repository')).toBeVisible();
    expect(screen.getByText('sub')).toBeVisible();
  });

  it('shows unknown lines of a finding as unknown', async () => {
    mocks.findings.mockResolvedValue(
      page([{ ...finding, startLine: -1, endLine: -1 }])
    );

    renderView();

    expect(await screen.findByText('UNKNOWN')).toBeVisible();
  });

  it('explains a not chosen license when its marker is focused with the keyboard', async () => {
    renderView();

    const marker = (await screen.findByText('Apache-2.0')).closest<HTMLElement>(
      '[tabindex="0"]'
    );
    expect(marker).not.toBeNull();

    act(() => marker!.focus());

    expect(await screen.findByRole('tooltip')).toHaveTextContent(/Not chosen/);
  });

  it('shows the detected licenses when they become available while the run is active', async () => {
    mocks.run.mockResolvedValue({ data: { id: 42, status: 'ACTIVE' } });
    setInfo({ state: 'NOT_AVAILABLE', categories: [] });

    renderView();

    expect(
      await screen.findByText('No detected licenses available')
    ).toBeVisible();

    setInfo({ state: 'CONFIGURED', categories: [] });

    expect(await screen.findByText('LicenseRef-unknown')).toBeVisible();
  });

  it('reads the lists again when the configuration is applied while the run is active', async () => {
    mocks.run.mockResolvedValue({ data: { id: 42, status: 'ACTIVE' } });
    setInfo({ state: 'RESOLVED', categories: [] });

    renderView();

    await screen.findByText('The configuration was not applied');
    await waitFor(() => expect(mocks.packages).toHaveBeenCalled());
    const calls = mocks.packages.mock.calls.length;

    setInfo({ state: 'CONFIGURED', categories: [] });

    await waitFor(() =>
      expect(mocks.packages.mock.calls.length).toBeGreaterThan(calls)
    );
    expect(
      screen.queryByText('The configuration was not applied')
    ).not.toBeInTheDocument();
  });

  it('says that the detected licenses are not available', async () => {
    setInfo({ state: 'NOT_AVAILABLE', categories: [] });

    renderView();

    expect(
      await screen.findByText('No detected licenses available')
    ).toBeVisible();
    expect(mocks.licenses).not.toHaveBeenCalled();
    expect(mocks.findings).not.toHaveBeenCalled();
  });
});
