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

import { act, cleanup, screen, waitFor, within } from '@testing-library/react';
import { useState } from 'react';
import { describe, expect, it, vi } from 'vitest';

import type {
  OrtRun,
  PreconfiguredPluginDescriptor,
  PreconfiguredPluginOption,
} from '@/api';
import { HelpPanel } from '@/components/help/help-panel';
import {
  CreateRunForm,
  type CreateRunFormProps,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/create-run-form';
import { getProjectSuggestions } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/project-suggestions';
import {
  createDefaultPlugins,
  createOrtRun,
  createPermissions,
  createPluginDescriptor,
  createPluginSecrets,
  createProject,
} from '../fixtures/create-run';
import { renderInteractiveWithRouter } from '../fixtures/render-interactive';

const advisorPlugin = createPluginDescriptor({
  id: 'OSV',
  type: 'ADVISOR',
  displayName: 'OSV',
  options: [
    {
      name: 'serverUrl',
      type: 'STRING',
      defaultValue: '',
      description: 'The OSV server URL.',
      isFixed: false,
      isNullable: false,
      isRequired: true,
    },
  ],
});

const scannerPlugin = createPluginDescriptor({
  id: 'ScanCode',
  type: 'SCANNER',
  displayName: 'ScanCode',
});
const packageManagerPlugins = [
  createPluginDescriptor({
    id: 'Maven',
    type: 'PACKAGE_MANAGER',
    displayName: 'Maven',
  }),
  createPluginDescriptor({
    id: 'NPM',
    type: 'PACKAGE_MANAGER',
    displayName: 'NPM',
  }),
  createPluginDescriptor({
    id: 'Gradle',
    type: 'PACKAGE_MANAGER',
    displayName: 'Gradle Legacy',
  }),
  // The 'Unmanaged' package manager is always enabled and must not be selectable.
  createPluginDescriptor({
    id: 'Unmanaged',
    type: 'PACKAGE_MANAGER',
    displayName: 'Unmanaged',
  }),
];
const defaultPlugins = createDefaultPlugins();
const permissions = createPermissions();
const rerun = createOrtRun({ revision: '', path: '', jobConfigs: {} });
const secrets = createPluginSecrets();
const createRunPath =
  '/organizations/1/products/2/repositories/3/create-run' as const;

const renderCreateRunForm = (
  onSubmit = vi.fn(),
  props: Partial<CreateRunFormProps> = {}
) => ({
  onSubmit,
  ...renderInteractiveWithRouter(
    <CreateRunForm
      defaultPlugins={defaultPlugins}
      isSubmitting={false}
      isSuperuser={false}
      onSubmit={onSubmit}
      permissions={permissions}
      plugins={[advisorPlugin, scannerPlugin, ...packageManagerPlugins]}
      rerun={rerun}
      secrets={secrets}
      {...props}
    />,
    {
      path: createRunPath,
      routes: [
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
        },
      ],
    }
  ),
});

const renderSwappableForm = (
  initial: PreconfiguredPluginDescriptor[],
  next: PreconfiguredPluginDescriptor[],
  onSubmit = vi.fn(),
  run: OrtRun | null = rerun,
  initiallyLoading = false,
  onConfigContextChange?: (context: string) => void
) => {
  const Harness = () => {
    const [plugins, setPlugins] = useState(initial);
    const [loading, setLoading] = useState(initiallyLoading);
    const [tick, setTick] = useState(0);
    return (
      <>
        <button
          onClick={() => {
            setPlugins(next);
            setLoading(false);
          }}
        >
          Swap plugins
        </button>
        <button onClick={() => setTick(tick + 1)}>Unrelated render</button>
        <CreateRunForm
          defaultPlugins={defaultPlugins}
          isSubmitting={false}
          isSuperuser={false}
          onSubmit={onSubmit}
          onConfigContextChange={onConfigContextChange}
          permissions={permissions}
          plugins={plugins}
          pluginsLoading={loading}
          rerun={run}
          secrets={secrets}
        />
      </>
    );
  };
  return {
    onSubmit,
    ...renderInteractiveWithRouter(<Harness />, {
      path: createRunPath,
      routes: [
        {
          path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
        },
      ],
    }),
  };
};

const enabledPackageManagers = ['Maven', 'NPM', 'Unmanaged'];

const showPayload = async (
  user: ReturnType<typeof renderCreateRunForm>['user']
) => {
  await user.click(await screen.findByRole('button', { name: 'View request' }));
  expect(screen.getByRole('region', { name: 'Request' })).toHaveFocus();
  return screen.getByLabelText(
    'You can copy this payload to use it when triggering runs via the API or CLI.'
  );
};

const preview = (payload: HTMLElement) => JSON.parse(payload.textContent);

const getJobSwitch = (job: string) => screen.getByRole('switch', { name: job });

describe('CreateRunForm', () => {
  // The form takes the plugin defaults as `values` and keeps dirty values when
  // they change, which React Hook Form reports as fragile under React Compiler.
  // The tests below run on the compiled form.

  it('opens the help about runs from the form without submitting it', async () => {
    const onSubmit = vi.fn();
    const { user } = renderInteractiveWithRouter(
      <>
        <CreateRunForm
          defaultPlugins={defaultPlugins}
          isSubmitting={false}
          isSuperuser={false}
          onSubmit={onSubmit}
          permissions={permissions}
          plugins={[advisorPlugin, scannerPlugin, ...packageManagerPlugins]}
          rerun={rerun}
          secrets={secrets}
        />
        <HelpPanel />
      </>,
      {
        path: createRunPath,
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
          },
        ],
        withQueryClient: true,
      }
    );

    for (const title of [
      'Runs',
      'Configuration Context',
      'Environment Configuration Path',
      'Rule Set',
      'Configuration Parameters',
      'ORT Labels',
      'Includes and Excludes',
      'Analyzer',
      'Advisor',
      'Scanner',
      'Evaluator',
      'Reporter',
      'Notifier',
    ]) {
      expect(
        await screen.findByRole('button', { name: `Help: ${title}` })
      ).toBeInTheDocument();
    }

    await user.click(screen.getByRole('button', { name: 'Help: Rule Set' }));

    expect(
      await screen.findByRole('dialog', { name: 'Runs' })
    ).toBeInTheDocument();
    await waitFor(() =>
      expect(
        screen.getByRole('heading', { name: 'Rule Set' }).closest('section')
      ).toHaveAttribute('data-highlighted-section')
    );
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('previews the complete defaults for new runs and reruns', async () => {
    const { user: newRunUser } = renderSwappableForm(
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      [],
      vi.fn(),
      null
    );
    const newRunPayload = await showPayload(newRunUser);
    expect(preview(newRunPayload)).toMatchObject({
      revision: '',
      path: '',
      jobConfigContext: '',
      jobConfigs: {
        analyzer: { enabledPackageManagers },
      },
    });

    cleanup();
    // Render a rerun with distinct defaults in the same harness.
    const run = createOrtRun({
      revision: 'release',
      path: 'module',
      jobConfigContext: 'config-ref',
    });
    const { user: rerunUser } = renderSwappableForm(
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      [],
      vi.fn(),
      run
    );
    const rerunPayload = await showPayload(rerunUser);
    expect(preview(rerunPayload)).toMatchObject({
      revision: 'release',
      path: 'module',
      jobConfigContext: 'config-ref',
      jobConfigs: { analyzer: { enabledPackageManagers } },
    });
  });

  it('updates the preview and clipboard for edited fields and nested values', async () => {
    const writeText = vi.spyOn(navigator.clipboard, 'writeText');
    const { user } = renderCreateRunForm();
    const payload = await showPayload(user);

    await user.type(screen.getByLabelText('Revision'), 'feature');
    await user.click(getJobSwitch('Advisor'));
    await user.type(screen.getByLabelText(/serverUrl/), 'https://osv.dev');
    await user.click(screen.getByRole('button', { name: 'Add parameter' }));
    await user.type(screen.getAllByLabelText('Key').at(-1)!, 'branch');
    await user.type(screen.getAllByLabelText('Value').at(-1)!, 'feature');
    await user.click(screen.getByRole('button', { name: 'Add label' }));
    await user.type(screen.getAllByLabelText('Key').at(-1)!, 'team');
    await user.type(screen.getAllByLabelText('Value').at(-1)!, 'ort');

    expect(preview(payload)).toMatchObject({
      revision: 'feature',
      labels: { team: 'ort' },
      jobConfigs: {
        parameters: { branch: 'feature' },
        advisor: {
          config: { OSV: { options: { serverUrl: 'https://osv.dev' } } },
        },
      },
    });
    await user.click(screen.getByRole('button', { name: 'Copy to clipboard' }));
    expect(writeText).toHaveBeenCalledWith(
      JSON.stringify(preview(payload), null, 2)
    );
  }, 10_000);

  it('previews refreshed plugin defaults while preserving edits and pruning removed plugins', async () => {
    const changedOsv = createPluginDescriptor({
      ...advisorPlugin,
      options: [
        { ...advisorPlugin.options[0], defaultValue: 'https://new.example' },
      ],
    });
    const { user } = renderSwappableForm(
      [advisorPlugin, scannerPlugin, packageManagerPlugins[0]!],
      [changedOsv, ...packageManagerPlugins]
    );
    const payload = await showPayload(user);
    await user.type(screen.getByLabelText('Revision'), 'feature');
    await user.click(getJobSwitch('Advisor'));
    await user.click(getJobSwitch('Scanner'));
    expect(preview(payload).jobConfigs.scanner.scanners).toEqual(['ScanCode']);

    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    await waitFor(() => {
      expect(preview(payload)).toMatchObject({
        revision: 'feature',
        jobConfigs: {
          analyzer: { enabledPackageManagers },
          advisor: { advisors: ['OSV'] },
          scanner: { skipConcluded: true },
        },
      });
    });
    expect(preview(payload).jobConfigs.scanner.scanners).toEqual([]);
    expect(preview(payload).jobConfigs.advisor).not.toHaveProperty('config');
    expect(screen.getByLabelText(/serverUrl/)).toHaveValue(
      'https://new.example'
    );
  });

  it('debounces configuration context changes, including after plugins reload', async () => {
    const onContextChange = vi.fn();
    const { user } = renderSwappableForm(
      [advisorPlugin, scannerPlugin],
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      vi.fn(),
      rerun,
      false,
      onContextChange
    );
    await waitFor(() => expect(onContextChange).toHaveBeenCalledWith(''));
    onContextChange.mockClear();

    await user.type(screen.getByLabelText('Configuration context'), 'first');
    await user.clear(screen.getByLabelText('Configuration context'));
    await user.type(screen.getByLabelText('Configuration context'), 'latest');
    expect(onContextChange).not.toHaveBeenCalled();
    await waitFor(() => expect(onContextChange).toHaveBeenCalledWith('latest'));
    expect(onContextChange).toHaveBeenCalledTimes(1);

    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    onContextChange.mockClear();
    await user.clear(screen.getByLabelText('Configuration context'));
    await user.type(
      screen.getByLabelText('Configuration context'),
      'after-reload'
    );
    expect(onContextChange).not.toHaveBeenCalled();
    await waitFor(() =>
      expect(onContextChange).toHaveBeenCalledWith('after-reload')
    );
    expect(onContextChange).toHaveBeenCalledTimes(1);
  });

  it('keeps basic inputs editable and blocks creation while plugins load', async () => {
    const loadedAdvisor = createPluginDescriptor({
      ...advisorPlugin,
      options: [
        { ...advisorPlugin.options[0], defaultValue: 'https://osv.dev' },
      ],
    });
    const { user, onSubmit } = renderSwappableForm(
      [],
      [loadedAdvisor, scannerPlugin, ...packageManagerPlugins],
      vi.fn(),
      rerun,
      true
    );
    const button = await screen.findByRole('button', {
      name: 'Loading available plugins...',
    });
    expect(button).toBeDisabled();
    expect(within(button).queryByText('Starting run...')).toBeNull();
    expect(screen.queryByRole('button', { name: 'Start run' })).toBeNull();
    expect(screen.queryByRole('switch', { name: 'Advisor' })).toBeNull();
    expect(screen.getByRole('button', { name: 'View request' })).toBeDisabled();

    await user.type(screen.getByLabelText('Revision'), 'feature');
    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    expect(screen.getByLabelText('Revision')).toHaveValue('feature');
    expect(screen.queryByText('Loading available plugins...')).toBeNull();
    expect(screen.getByRole('button', { name: 'Start run' })).toBeEnabled();
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        revision: 'feature',
        jobConfigs: expect.objectContaining({
          analyzer: expect.objectContaining({ enabledPackageManagers }),
        }),
      })
    );
  });

  it('blocks creation if the plugins could not be loaded', async () => {
    const onSubmit = vi.fn();
    const { user } = renderInteractiveWithRouter(
      <CreateRunForm
        defaultPlugins={defaultPlugins}
        isSubmitting={false}
        isSuperuser={false}
        onSubmit={onSubmit}
        permissions={permissions}
        plugins={[]}
        pluginsLoadFailed
        rerun={rerun}
        secrets={secrets}
      />,
      {
        path: createRunPath,
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
          },
        ],
      }
    );

    const button = await screen.findByRole('button', {
      name: 'The plugins could not be loaded',
    });
    expect(button).toBeDisabled();
    expect(screen.queryByRole('button', { name: 'Start run' })).toBeNull();
    expect(screen.queryByRole('switch', { name: 'Advisor' })).toBeNull();
    expect(screen.getByRole('button', { name: 'View request' })).toBeDisabled();

    await user.type(screen.getByLabelText('Revision'), 'feature');
    await user.click(button);
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('submits the payload produced from entered form values', async () => {
    const { onSubmit, user } = renderCreateRunForm();

    await user.type(await screen.findByLabelText('Revision'), 'main');
    await user.type(screen.getByLabelText('Path'), 'src');
    await user.click(getJobSwitch('Advisor'));
    await user.type(screen.getByLabelText(/serverUrl/), 'https://osv.dev');
    await user.click(getJobSwitch('Scanner'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    expect(onSubmit).toHaveBeenCalledOnce();
    expect(onSubmit).toHaveBeenCalledWith({
      revision: 'main',
      path: 'src',
      jobConfigs: {
        analyzer: {
          allowDynamicVersions: true,
          repositoryConfigPath: undefined,
          skipExcluded: true,
          enabledPackageManagers,
          packageManagerOptions: undefined,
          packageCurationProviders: [],
          keepAliveWorker: undefined,
          keepAlivePhases: undefined,
        },
        advisor: {
          skipExcluded: true,
          // Default plugins that are not available are not enabled.
          advisors: ['OSV'],
          config: {
            OSV: {
              options: { serverUrl: 'https://osv.dev' },
              secrets: {},
            },
          },
          keepAliveWorker: undefined,
        },
        scanner: {
          skipConcluded: true,
          skipExcluded: true,
          keepAliveWorker: undefined,
          scanners: ['ScanCode'],
          projectScanners: undefined,
          config: undefined,
        },
        evaluator: undefined,
        reporter: undefined,
        notifier: undefined,
        parameters: {},
      },
      labels: {},
      jobConfigContext: '',
      environmentConfigPath: '',
    });
  });

  it('creates a run only from the create button, not with Enter in a text field', async () => {
    const { onSubmit, user } = renderCreateRunForm();

    await user.type(await screen.findByLabelText('Revision'), 'main{Enter}');
    expect(onSubmit).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await waitFor(() => expect(onSubmit).toHaveBeenCalledOnce());
    expect(onSubmit.mock.calls[0]![0].revision).toBe('main');
  });

  it('lists the errors by the names the form shows and focuses the first one', async () => {
    const { onSubmit, user } = renderCreateRunForm();

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    await waitFor(() =>
      expect(screen.getByRole('textbox', { name: /serverUrl/ })).toHaveFocus()
    );
    expect(onSubmit).not.toHaveBeenCalled();

    await user.click(screen.getByRole('button', { name: '1 problem to fix' }));

    const list = await screen.findByRole('dialog', {
      name: 'Fix 1 problem to start the run',
    });
    expect(
      within(list).getByRole('link', { name: 'Advisor › OSV › serverUrl' })
    ).toBeInTheDocument();
    expect(list).toHaveTextContent(
      'Required option "serverUrl" is missing for "OSV".'
    );
  });

  it('names the run a rerun is based on next to the button that starts the run', async () => {
    renderCreateRunForm(vi.fn(), {
      rerun: createOrtRun({
        index: 12,
        revision: '',
        path: '',
        jobConfigs: {},
      }),
    });

    await screen.findByRole('button', { name: 'Start run' });

    expect(screen.getByText('Based on run 12')).toBeInTheDocument();
  });

  it('lists the errors of a section in the order the form shows them', async () => {
    const gradleInspectorPlugin = createPluginDescriptor({
      id: 'GradleInspector',
      type: 'PACKAGE_MANAGER',
      displayName: 'Gradle',
    });
    const { user } = renderCreateRunForm(vi.fn(), {
      plugins: [
        advisorPlugin,
        scannerPlugin,
        ...packageManagerPlugins,
        gradleInspectorPlugin,
      ],
    });

    await screen.findByRole('switch', { name: 'Analyzer' });
    await user.click(screen.getByLabelText('Enable Gradle Legacy'));
    await user.click(screen.getByLabelText('Enable Gradle'));
    await user.click(screen.getByRole('button', { name: 'More options' }));
    await user.click(
      screen.getByRole('button', { name: 'Add environment variable' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    // The first error is the conflict of the package managers, not the variable after it.
    const packageManagers = within(
      screen.getByRole('region', { name: 'Analyzer' })
    ).getAllByLabelText('Enable/disable all')[0];
    await waitFor(() => expect(packageManagers).toHaveFocus());

    await user.click(
      await screen.findByRole('button', { name: /problems to fix/ })
    );

    const links = within(await screen.findByRole('dialog')).getAllByRole(
      'link'
    );
    expect(links[0]).toHaveAccessibleName(
      'Analyzer › Enabled package managers'
    );
    expect(links.at(-1)).toHaveAccessibleName(
      /^Analyzer › Environment variables/
    );
  });

  it('lists the errors of reordered plugins in the order the form shows them', async () => {
    const provider = (id: string) =>
      createPluginDescriptor({
        id,
        type: 'PACKAGE_CONFIGURATION_PROVIDER',
        displayName: id,
        options: [
          {
            name: 'url',
            type: 'STRING',
            description: 'The URL.',
            isFixed: false,
            isNullable: false,
            isRequired: true,
          },
        ],
      });
    const { user } = renderCreateRunForm(vi.fn(), {
      plugins: [
        provider('Alpha'),
        provider('Gamma'),
        scannerPlugin,
        ...packageManagerPlugins,
      ],
      rerun: createOrtRun({
        revision: '',
        path: '',
        jobConfigs: {
          evaluator: {
            packageConfigurationProviders: [
              { type: 'Gamma', enabled: true },
              { type: 'Alpha', enabled: true },
            ],
          },
        },
      }),
    });

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    // The rerun shows Gamma before Alpha, though Alpha is the first available plugin.
    const urls = within(
      screen.getByRole('region', { name: 'Evaluator' })
    ).getAllByRole('textbox', { name: /url/ });
    await waitFor(() => expect(urls[0]).toHaveFocus());
    await user.click(
      await screen.findByRole('button', { name: /problems to fix/ })
    );
    const links = within(await screen.findByRole('dialog')).getAllByRole(
      'link'
    );
    expect(links.map((link) => link.textContent)).toEqual([
      'Evaluator › Package configuration providers › Gamma › url',
      'Evaluator › Package configuration providers › Alpha › url',
    ]);
  });

  it('lists the errors of the options of a plugin in the order the form shows them', async () => {
    const option = (
      name: string,
      type: PreconfiguredPluginOption['type']
    ): PreconfiguredPluginOption => ({
      name,
      type,
      description: `The ${name}.`,
      isFixed: false,
      isNullable: false,
      isRequired: true,
    });
    const mixedPlugin = createPluginDescriptor({
      id: 'Mixed',
      type: 'ADVISOR',
      displayName: 'Mixed',
      options: [
        option('first', 'STRING'),
        option('second', 'SECRET'),
        option('third', 'STRING'),
      ],
    });
    const { user } = renderCreateRunForm(vi.fn(), {
      plugins: [mixedPlugin, scannerPlugin, ...packageManagerPlugins],
    });

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByLabelText('Enable Mixed'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(
      await screen.findByRole('button', { name: /problems to fix/ })
    );

    const links = within(await screen.findByRole('dialog')).getAllByRole(
      'link'
    );
    expect(links.map((link) => link.textContent)).toEqual([
      'Advisor › Mixed › first',
      'Advisor › Mixed › second',
      'Advisor › Mixed › third',
    ]);
  });

  it('focuses the field of an error picked in the list of errors', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(screen.getByLabelText('Revision'));
    await user.click(
      await screen.findByRole('button', { name: '1 problem to fix' })
    );

    await user.click(
      await screen.findByRole('link', { name: 'Advisor › OSV › serverUrl' })
    );

    await waitFor(() =>
      expect(screen.getByRole('textbox', { name: /serverUrl/ })).toHaveFocus()
    );
    expect(screen.queryByRole('dialog')).toBeNull();
  });

  it('opens the rarely changed analyzer options to focus an error picked in them', async () => {
    const { user } = renderCreateRunForm();

    await user.click(
      await screen.findByRole('button', { name: 'More options' })
    );
    await user.click(
      screen.getByRole('button', { name: 'Add environment variable' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(screen.getByRole('button', { name: 'More options' }));
    await user.click(
      await screen.findByRole('button', { name: /problems? to fix/ })
    );

    await user.click(
      within(await screen.findByRole('dialog')).getAllByRole('link')[0]!
    );

    await waitFor(() =>
      expect(screen.getByRole('textbox', { name: 'Name' })).toHaveFocus()
    );
  });

  it('opens a plugin enabled with all others to focus an error picked in it', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByLabelText('Enable OSV'));
    await user.click(screen.getByRole('button', { name: 'More options' }));
    await user.click(
      screen.getByRole('button', { name: 'Add environment variable' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(
      within(screen.getByRole('region', { name: 'Advisor' })).getByLabelText(
        'Enable/disable all'
      )
    );
    await user.click(
      await screen.findByRole('button', { name: /problems? to fix/ })
    );

    await user.click(
      await screen.findByRole('link', { name: 'Advisor › OSV › serverUrl' })
    );

    await waitFor(() =>
      expect(screen.getByRole('textbox', { name: /serverUrl/ })).toHaveFocus()
    );
  });

  it('focuses the heading of the section when the invalid field cannot take the focus', async () => {
    const secretPlugin = createPluginDescriptor({
      id: 'Secured',
      type: 'ADVISOR',
      displayName: 'Secured',
      options: [
        {
          name: 'token',
          type: 'SECRET',
          description: 'The token.',
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const { user } = renderCreateRunForm(vi.fn(), {
      plugins: [secretPlugin, scannerPlugin, ...packageManagerPlugins],
      secrets: [],
    });

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByLabelText('Enable Secured'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    await waitFor(() =>
      expect(screen.getByRole('heading', { name: /^Advisor/ })).toHaveFocus()
    );
  });

  it('lists the sections with the jobs that are off and the sections with errors', async () => {
    const { user } = renderCreateRunForm();
    const nav = await screen.findByRole('navigation', {
      name: 'Form sections',
    });
    await screen.findByRole('button', { name: 'Start run' });

    expect(
      within(nav).getByRole('link', { name: 'Scanner, off' })
    ).toBeInTheDocument();

    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    expect(
      await within(nav).findByRole('link', { name: 'Advisor, has errors' })
    ).toBeInTheDocument();
    expect(
      within(nav).getByRole('link', { name: 'Source' })
    ).toBeInTheDocument();
  });

  it('moves to a section from the list of sections', async () => {
    const { user } = renderCreateRunForm();
    const nav = await screen.findByRole('navigation', {
      name: 'Form sections',
    });

    await user.click(within(nav).getByRole('link', { name: 'Notifier, off' }));

    expect(screen.getByRole('heading', { name: 'Notifier' })).toHaveFocus();
    expect(
      within(nav).getByRole('link', { name: 'Notifier, off' })
    ).toHaveAttribute('aria-current', 'location');
  });

  it.each<Pick<PreconfiguredPluginOption, 'type' | 'enumEntries'>>([
    { type: 'ENUM', enumEntries: ['low', 'high'] },
    { type: 'ENUM_LIST', enumEntries: ['low', 'high'] },
    { type: 'SECRET', enumEntries: null },
  ])(
    'focuses a missing required $type plugin option after a failed start',
    async ({ type, enumEntries }) => {
      const choicesPlugin = createPluginDescriptor({
        id: 'Choices',
        type: 'ADVISOR',
        displayName: 'Choices',
        options: [
          {
            name: 'choice',
            type,
            description: 'The choice.',
            enumEntries,
            isFixed: false,
            isNullable: false,
            isRequired: true,
          },
        ],
      });
      const { user } = renderCreateRunForm(vi.fn(), {
        plugins: [choicesPlugin, scannerPlugin, ...packageManagerPlugins],
      });

      await screen.findByRole('button', { name: 'Start run' });
      await user.click(getJobSwitch('Advisor'));
      await user.click(screen.getByLabelText('Enable Choices'));
      await user.click(screen.getByRole('button', { name: 'Start run' }));

      const optionItem = screen
        .getByText('choice', { selector: '[data-slot="form-label"]' })
        .closest<HTMLElement>('[data-slot="form-item"]');
      await waitFor(() =>
        expect(optionItem).toContainElement(
          document.activeElement as HTMLElement
        )
      );
    }
  );

  it('applies new plugin defaults without replacing user edits', async () => {
    const newAdvisor = createPluginDescriptor({
      id: 'NewAdvisor',
      type: 'ADVISOR',
      displayName: 'New Advisor',
      options: [
        {
          name: 'token',
          type: 'STRING',
          defaultValue: 'configured',
          description: '',
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const changedOsv = createPluginDescriptor({
      ...advisorPlugin,
      options: [
        { ...advisorPlugin.options[0], defaultValue: 'https://new.example' },
      ],
    });
    const { user, onSubmit } = renderSwappableForm(
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      [changedOsv, newAdvisor, scannerPlugin, ...packageManagerPlugins]
    );
    await user.type(await screen.findByLabelText('Revision'), 'feature');
    await user.type(screen.getByLabelText('Configuration context'), 'ctx');
    await user.click(screen.getByRole('button', { name: 'Add label' }));
    await user.type(screen.getAllByLabelText('Key').at(-1)!, 'team');
    await user.type(screen.getAllByLabelText('Value').at(-1)!, 'ort');
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    expect(screen.getByLabelText(/serverUrl/)).toHaveValue(
      'https://new.example'
    );
    await user.click(
      screen.getByRole('checkbox', { name: 'Enable New Advisor' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledOnce();
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        revision: 'feature',
        jobConfigContext: 'ctx',
        labels: { team: 'ort' },
        jobConfigs: expect.objectContaining({
          advisor: expect.objectContaining({
            advisors: expect.arrayContaining(['NewAdvisor']),
            config: undefined,
          }),
        }),
      })
    );
  });

  it('asks before leaving with an edit made before the plugin defaults arrived', async () => {
    const { router, user } = renderSwappableForm(
      [],
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      vi.fn(),
      rerun,
      true
    );
    await user.type(await screen.findByLabelText('Revision'), 'feature');
    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));

    act(() => {
      router.navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
        params: { orgId: '1', productId: '2', repoId: '4' },
      });
    });

    expect(
      await screen.findByRole('alertdialog', {
        name: 'Discard unsaved changes?',
      })
    ).toBeVisible();
  });

  it.each([
    { name: 'new run', run: null },
    {
      name: 'rerun',
      run: createOrtRun({
        revision: 'main',
        path: '',
        jobConfigs: {
          advisor: {
            advisors: ['OSV'],
            skipExcluded: true,
            config: {
              OSV: { options: { serverUrl: 'https://osv.dev' }, secrets: {} },
            },
          },
          scanner: { scanners: ['ScanCode'], skipConcluded: true },
        },
      }),
    },
  ])('leaves an untouched $name without asking', async ({ run }) => {
    const plugins = [advisorPlugin, scannerPlugin, ...packageManagerPlugins];
    const { router } = renderSwappableForm(plugins, plugins, vi.fn(), run);
    await screen.findByRole('switch', { name: 'Advisor' });

    act(() => {
      router.navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
        params: { orgId: '1', productId: '2', repoId: '4' },
      });
    });

    await waitFor(() =>
      expect(router.state.location.pathname).toBe(
        '/organizations/1/products/2/repositories/4/create-run'
      )
    );
    expect(screen.queryByRole('alertdialog')).toBeNull();
  });

  it.each([
    { name: 'a new run', run: null, expanded: 'false' },
    {
      name: 'a rerun with an environment variable',
      run: createOrtRun({
        revision: '',
        path: '',
        jobConfigs: {
          analyzer: {
            environmentConfig: {
              environmentVariables: [{ name: 'JAVA_HOME', value: '/opt/java' }],
            },
          },
        },
      }),
      expanded: 'true',
    },
  ])(
    'shows the rarely changed analyzer options from the start only on $name',
    async ({ run, expanded }) => {
      const plugins = [advisorPlugin, scannerPlugin, ...packageManagerPlugins];
      renderSwappableForm(plugins, plugins, vi.fn(), run);

      expect(
        await screen.findByRole('button', { name: 'More options' })
      ).toHaveAttribute('aria-expanded', expanded);
    }
  );

  it('keeps the rarely changed analyzer options open while their error is fixed', async () => {
    const { user } = renderCreateRunForm();

    await user.click(
      await screen.findByRole('button', { name: 'More options' })
    );
    await user.click(
      screen.getByRole('button', { name: 'Add environment variable' })
    );
    await user.click(screen.getByRole('button', { name: 'More options' }));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.type(await screen.findByRole('textbox', { name: 'Name' }), 'A');
    await user.type(screen.getByRole('textbox', { name: 'Value' }), 'b');

    expect(screen.getByRole('textbox', { name: 'Value' })).toHaveValue('b');
    expect(
      screen.getByRole('button', { name: 'More options' })
    ).toHaveAttribute('aria-expanded', 'true');

    // With an error back in them, the options can still be closed. The next start opens them
    // again.
    await user.clear(screen.getByRole('textbox', { name: 'Value' }));
    await user.click(screen.getByRole('button', { name: 'More options' }));
    expect(
      screen.getByRole('button', { name: 'More options' })
    ).toHaveAttribute('aria-expanded', 'false');
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(
      screen.getByRole('button', { name: 'More options' })
    ).toHaveAttribute('aria-expanded', 'true');
  });

  it('names the fields of each environment variable', async () => {
    const { user } = renderCreateRunForm();

    await user.click(
      await screen.findByRole('button', { name: 'More options' })
    );
    const add = screen.getByRole('button', {
      name: 'Add environment variable',
    });
    await user.click(add);
    await user.click(add);

    expect(screen.getByRole('textbox', { name: 'Name 2' })).toBeInTheDocument();
    expect(
      screen.getByRole('textbox', { name: 'Value 2' })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: 'Remove environment variable 2' })
    ).toBeInTheDocument();
  });

  it('sums up the values of the sections', async () => {
    const { user } = renderCreateRunForm();

    await user.type(await screen.findByLabelText('Revision'), 'feature');
    await user.click(getJobSwitch('Advisor'));

    // The summary is the first paragraph of a section, under its heading.
    const summary = (section: string) =>
      within(screen.getByRole('region', { name: section })).getAllByRole(
        'paragraph'
      )[0];
    expect(summary('Source and configuration')).toHaveTextContent('feature');
    expect(summary('Advisor')).toHaveTextContent('OSV');
    expect(summary('Scanner')).toHaveTextContent('Not included in this run');
  });

  it('drops the errors of a job that is switched off after a failed start', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(
      await screen.findByRole('textbox', { name: /serverUrl/ })
    ).toBeInTheDocument();
    expect(
      screen.getByRole('button', { name: '1 problem to fix' })
    ).toBeInTheDocument();

    await user.click(getJobSwitch('Advisor'));

    await waitFor(() =>
      expect(screen.queryByRole('button', { name: /to fix/ })).toBeNull()
    );
    expect(screen.queryByRole('textbox', { name: /serverUrl/ })).toBeNull();
  });

  it('drops the errors of a plugin that is deselected after a failed start', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('button', { name: 'Start run' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(
      await screen.findByRole('button', { name: '1 problem to fix' })
    ).toBeInTheDocument();

    await user.click(screen.getByLabelText('Enable OSV'));

    await waitFor(() =>
      expect(screen.queryByRole('button', { name: /to fix/ })).toBeNull()
    );
  });

  it('keeps typed option overrides and clears obsolete validation errors on a plugin change', async () => {
    const changed = createPluginDescriptor({
      ...advisorPlugin,
      options: [
        { ...advisorPlugin.options[0], defaultValue: 'https://new.example' },
      ],
    });
    const { user, onSubmit } = renderSwappableForm(
      [advisorPlugin, scannerPlugin],
      [changed, scannerPlugin]
    );
    await screen.findByRole('switch', { name: 'Advisor' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(
      await screen.findByRole('button', { name: '1 problem to fix' })
    );
    expect(
      await screen.findByText(
        'Required option "serverUrl" is missing for "OSV".'
      )
    ).toBeVisible();
    await user.keyboard('{Escape}');
    await user.click(screen.getByRole('button', { name: 'Unrelated render' }));
    expect(
      screen.getByRole('button', { name: '1 problem to fix' })
    ).toBeInTheDocument();
    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    expect(screen.queryByRole('button', { name: /to fix/ })).toBeNull();
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledOnce();
  });

  it('preserves a typed option when its plugin default changes', async () => {
    const changed = createPluginDescriptor({
      ...advisorPlugin,
      options: [
        { ...advisorPlugin.options[0], defaultValue: 'https://new.example' },
      ],
    });
    const { user, onSubmit } = renderSwappableForm(
      [advisorPlugin, scannerPlugin],
      [changed, scannerPlugin]
    );
    await screen.findByRole('switch', { name: 'Advisor' });
    await user.click(getJobSwitch('Advisor'));
    await user.type(
      screen.getByLabelText(/serverUrl/),
      'https://custom.example'
    );
    await user.click(screen.getByRole('button', { name: 'Swap plugins' }));
    expect(screen.getByRole('textbox', { name: /serverUrl/ })).toHaveValue(
      'https://custom.example'
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        jobConfigs: expect.objectContaining({
          advisor: expect.objectContaining({
            config: {
              OSV: {
                options: { serverUrl: 'https://custom.example' },
                secrets: {},
              },
            },
          }),
        }),
      })
    );
  });

  it('prunes unavailable base and dirty plugin selections and dependencies', async () => {
    const { user, onSubmit } = renderSwappableForm(
      [advisorPlugin, scannerPlugin, ...packageManagerPlugins],
      []
    );
    await screen.findByRole('switch', { name: 'Advisor' });
    await user.click(getJobSwitch('Advisor'));
    await user.click(getJobSwitch('Scanner'));
    await user.click(
      await screen.findByRole('button', { name: 'Swap plugins' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        jobConfigs: expect.objectContaining({
          analyzer: expect.objectContaining({
            enabledPackageManagers: ['Unmanaged'],
          }),
          advisor: expect.objectContaining({ advisors: [], config: undefined }),
          scanner: expect.objectContaining({
            scanners: [],
            config: undefined,
          }),
        }),
      })
    );
  });

  it('removes unavailable rerun plugins, scopes and package-manager dependencies', async () => {
    const provider = createPluginDescriptor({
      id: 'Curator',
      type: 'PACKAGE_CURATION_PROVIDER',
    });
    const configProvider = createPluginDescriptor({
      id: 'Config',
      type: 'PACKAGE_CONFIGURATION_PROVIDER',
    });
    const reporter = createPluginDescriptor({
      id: 'CycloneDX',
      type: 'REPORTER',
    });
    const extraScanner = createPluginDescriptor({
      id: 'ExtraScanner',
      type: 'SCANNER',
    });
    const run = createOrtRun({
      jobConfigs: {
        analyzer: {
          enabledPackageManagers: ['Maven', 'NPM'],
          packageManagerOptions: {
            Maven: { mustRunAfter: ['NPM'] },
            NPM: { mustRunAfter: ['Maven'] },
          },
          packageCurationProviders: [{ type: 'Curator' }],
        },
        advisor: {
          advisors: ['OSV'],
          config: { OSV: { options: { serverUrl: 'https://old.example' } } },
        },
        scanner: {
          scanners: ['ScanCode', 'ExtraScanner'],
          projectScanners: ['ExtraScanner'],
        },
        evaluator: { packageConfigurationProviders: [{ type: 'Config' }] },
        reporter: {
          formats: ['CycloneDX'],
          packageConfigurationProviders: [{ type: 'Config' }],
        },
      },
    });
    const { user, onSubmit } = renderSwappableForm(
      [
        advisorPlugin,
        scannerPlugin,
        extraScanner,
        reporter,
        provider,
        configProvider,
        ...packageManagerPlugins,
      ],
      [packageManagerPlugins[0]!],
      vi.fn(),
      run
    );
    await user.click(
      await screen.findByRole('button', { name: 'Swap plugins' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        jobConfigs: expect.objectContaining({
          analyzer: expect.objectContaining({
            enabledPackageManagers: ['Maven', 'Unmanaged'],
            packageCurationProviders: [],
            packageManagerOptions: undefined,
          }),
          advisor: expect.objectContaining({ advisors: [], config: undefined }),
          scanner: expect.objectContaining({
            scanners: [],
            projectScanners: undefined,
            config: undefined,
          }),
          evaluator: expect.objectContaining({
            packageConfigurationProviders: [],
          }),
          reporter: expect.objectContaining({
            formats: [],
            packageConfigurationProviders: undefined,
            config: undefined,
          }),
        }),
      })
    );
  });

  it('clears the Gradle conflict when the package managers are reset to the defaults', async () => {
    const gradleInspectorPlugin = createPluginDescriptor({
      id: 'GradleInspector',
      type: 'PACKAGE_MANAGER',
      displayName: 'Gradle',
    });
    const { onSubmit, user } = renderCreateRunForm(vi.fn(), {
      plugins: [
        advisorPlugin,
        scannerPlugin,
        ...packageManagerPlugins,
        gradleInspectorPlugin,
      ],
    });
    const conflict =
      '"Gradle Legacy" and "Gradle" cannot be enabled at the same time.';

    await screen.findByRole('switch', { name: 'Analyzer' });
    await user.click(screen.getByLabelText('Enable Gradle Legacy'));
    await user.click(screen.getByLabelText('Enable Gradle'));
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    expect(await screen.findByText(conflict)).toBeVisible();

    const packageManagers = screen
      .getByText('Enabled package managers')
      .closest<HTMLElement>('[data-slot="form-item"]')!;
    await user.click(
      within(packageManagers).getByRole('button', {
        name: 'Reset selection to defaults',
      })
    );

    await waitFor(() =>
      expect(screen.queryAllByText(conflict)).toHaveLength(0)
    );
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('does not offer the always enabled "Unmanaged" package manager for selection', async () => {
    renderCreateRunForm();

    await screen.findByRole('switch', { name: 'Analyzer' });

    const packageManagers = screen
      .getByText('Enabled package managers')
      .closest<HTMLElement>('[data-slot="form-item"]')!;

    expect(within(packageManagers).getByText('Maven')).toBeVisible();
    expect(within(packageManagers).queryByText('Unmanaged')).toBeNull();
  });

  it('submits a scope exclude added from a typed pattern', async () => {
    const { onSubmit, user } = renderCreateRunForm();

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));
    await user.type(
      screen.getByPlaceholderText(/type a regular expression/),
      'test.*'
    );
    await user.click(
      screen.getByRole('option', { name: 'Exclude scopes matching test.*' })
    );

    expect(screen.getByLabelText('Pattern')).toHaveValue('test.*');
    expect(screen.getByRole('heading', { name: /^Scopes/ })).toHaveTextContent(
      '1 excluded'
    );

    await user.click(screen.getByRole('button', { name: 'Start run' }));

    expect(onSubmit).toHaveBeenCalledWith(
      expect.objectContaining({
        scopes: {
          excludes: [{ pattern: 'test.*', reason: 'TEST_DEPENDENCY_OF' }],
          includes: [],
        },
      })
    );
  });

  it('shows the error of an invalid scope entry', async () => {
    const { onSubmit, user } = renderCreateRunForm();

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));
    await user.type(
      screen.getByPlaceholderText(/type a regular expression/),
      'runtime'
    );
    await user.click(
      screen.getByRole('option', { name: 'Exclude scopes matching runtime' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    expect(
      await within(screen.getByRole('group', { name: 'Scopes' })).findByText(
        'Choose a reason.'
      )
    ).toBeVisible();
    expect(onSubmit).not.toHaveBeenCalled();
  });

  it('focuses the secret of an environment variable picked in the list of errors', async () => {
    // The secret select reads the secrets with a query.
    const { user } = renderInteractiveWithRouter(
      <CreateRunForm
        defaultPlugins={defaultPlugins}
        isSubmitting={false}
        isSuperuser={false}
        onSubmit={vi.fn()}
        permissions={permissions}
        plugins={[advisorPlugin, scannerPlugin, ...packageManagerPlugins]}
        rerun={rerun}
        secrets={secrets}
      />,
      {
        path: createRunPath,
        routes: [
          {
            path: '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
          },
        ],
        withQueryClient: true,
      }
    );

    await user.click(
      await screen.findByRole('button', { name: 'More options' })
    );
    await user.click(
      screen.getByRole('button', { name: 'Add environment secret' })
    );
    await user.click(screen.getByRole('button', { name: 'Start run' }));
    await user.click(
      await screen.findByRole('button', { name: /problems to fix/ })
    );
    await user.click(
      within(screen.getByRole('dialog')).getByRole('link', { name: /Secret/ })
    );

    await waitFor(() =>
      expect(screen.getByRole('combobox', { name: /Secret/ })).toHaveFocus()
    );
  });

  it('focuses the reason picked in the list of errors, not another invalid field', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('heading', { name: /^Scopes/ });
    for (const pattern of ['[', 'runtime']) {
      await user.click(
        screen.getByRole('button', { name: 'Add scope pattern' })
      );
      await user.type(
        screen.getByPlaceholderText(/type a regular expression/),
        pattern.replace('[', '[[')
      );
      await user.click(
        screen.getByRole('option', {
          name: `Exclude scopes matching ${pattern}`,
        })
      );
    }
    await user.click(screen.getByRole('button', { name: 'Start run' }));

    await user.click(
      await screen.findByRole('button', { name: '3 problems to fix' })
    );
    await user.click(
      await screen.findByRole('link', {
        name: 'Includes and excludes › Scopes › Row 2 › Reason',
      })
    );

    const scopes = screen.getByRole('group', { name: 'Scopes' });
    await waitFor(() =>
      expect(
        within(scopes).getAllByRole('combobox', { name: 'Reason' })[1]
      ).toHaveFocus()
    );
  });

  it('offers a typed pattern as an include or exclude that no suggestion has', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));
    // The Maven and SBT suggestions exclude "test".
    await user.type(
      screen.getByPlaceholderText(/type a regular expression/),
      'test'
    );

    expect(
      screen.getByRole('option', { name: 'Include only scopes matching test' })
    ).toBeInTheDocument();
    expect(
      screen.queryByRole('option', { name: 'Exclude scopes matching test' })
    ).toBeNull();
  });

  it('adds a suggested pattern with its reason and removes it when picked again', async () => {
    const { user } = renderCreateRunForm();

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));
    const getPreset = () =>
      screen.getByRole('option', { name: /^Unit and instrumented tests/ });
    await user.click(getPreset());

    expect(screen.getByLabelText('Pattern')).toHaveValue(
      '.*(UnitTest|AndroidTest).*'
    );
    expect(screen.getByLabelText('Reason')).toHaveTextContent(
      'TEST_DEPENDENCY_OF'
    );

    // The list stays open, so that the same preset can be picked again to remove it.
    await user.click(getPreset());

    expect(screen.queryByLabelText('Pattern')).toBeNull();
  });

  it('suggests the presets and scopes of the projects of the last analyzed run first', async () => {
    const { user } = renderCreateRunForm(vi.fn(), {
      projectSuggestions: getProjectSuggestions({
        runIndex: 12,
        projects: [
          createProject({ type: 'NPM', scopeNames: ['devDependencies'] }),
        ],
        capped: false,
      }),
    });

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));

    const headings = Array.from(
      document.querySelectorAll('[cmdk-group-heading]'),
      (heading) => heading.textContent
    );
    expect(headings.slice(0, 2)).toEqual([
      'Suggested for NPM',
      'Scopes in run #12',
    ]);
  });

  it('warns when the excludes leave no scope of the last analyzed run', async () => {
    const { user } = renderCreateRunForm(vi.fn(), {
      projectSuggestions: getProjectSuggestions({
        runIndex: 12,
        projects: [
          createProject({ type: 'NPM', scopeNames: ['devDependencies'] }),
        ],
        capped: false,
      }),
    });

    await screen.findByRole('heading', { name: /^Scopes/ });
    await user.click(screen.getByRole('button', { name: 'Add scope pattern' }));
    // The first one is suggested for the NPM project found.
    await user.click(
      screen.getAllByRole('option', { name: /^Development dependencies/ })[0]!
    );

    expect(await screen.findByRole('alert')).toHaveTextContent(
      'This pattern would exclude the only scope found in run #12, leaving no dependencies to analyze.'
    );
  });
});
