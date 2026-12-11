/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { describe, expect, it } from 'vitest';

import { formValuesToPayload } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/payload';
import type { CreateRunFormValues } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/run-schema';
import {
  createFormDefaultValues,
  createPluginDescriptor,
} from '../fixtures/create-run';

function createFormValues(): CreateRunFormValues {
  return {
    ...createFormDefaultValues(),
    revision: 'main',
    path: '',
  };
}

describe('formValuesToPayload', () => {
  it('sends the rule set entered in the form', () => {
    const values = createFormValues();
    values.jobConfigs.ruleSet = 'strict';

    expect(formValuesToPayload(values, []).jobConfigs.ruleSet).toBe('strict');
  });

  it('sends no rule set when the field is empty', () => {
    const values = createFormValues();
    values.jobConfigs.ruleSet = '';

    expect(formValuesToPayload(values, []).jobConfigs.ruleSet).toBeUndefined();
  });

  it('adds selected evaluator package configuration providers', () => {
    const values = createFormValues();
    values.jobConfigs.evaluator.packageConfigurationProviders = ['OrtConfig'];
    values.jobConfigs.evaluator.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: {
          path: 'evaluator-package-configurations.yml',
        },
        secrets: {
          token: 'evaluator-token',
        },
      },
      File: {
        options: {
          path: 'ignored-package-configurations.yml',
        },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.evaluator?.packageConfigurationProviders).toEqual(
      [
        {
          type: 'OrtConfig',
          id: 'OrtConfig',
          enabled: true,
          options: {
            path: 'evaluator-package-configurations.yml',
          },
          secrets: {
            token: 'evaluator-token',
          },
        },
      ]
    );
  });

  it('uses the plugin type to resolve descriptors with duplicate IDs', () => {
    const values = createFormValues();
    values.jobConfigs.evaluator.packageConfigurationProviders = ['OrtConfig'];
    values.jobConfigs.evaluator.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: { path: 'curation-default.yml' },
        secrets: {},
      },
    };

    const option = {
      name: 'path',
      description: 'The path to the configuration file.',
      type: 'STRING' as const,
      isFixed: false,
      isNullable: false,
      isRequired: false,
    };
    const payload = formValuesToPayload(values, [
      createPluginDescriptor({
        id: 'OrtConfig',
        type: 'PACKAGE_CONFIGURATION_PROVIDER',
        options: [{ ...option, defaultValue: 'configuration-default.yml' }],
      }),
      createPluginDescriptor({
        id: 'OrtConfig',
        type: 'PACKAGE_CURATION_PROVIDER',
        options: [{ ...option, defaultValue: 'curation-default.yml' }],
      }),
    ]);

    expect(payload.jobConfigs.evaluator?.packageConfigurationProviders).toEqual(
      [
        {
          type: 'OrtConfig',
          id: 'OrtConfig',
          enabled: true,
          options: { path: 'curation-default.yml' },
        },
      ]
    );
  });

  it('adds selected package curation providers', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.packageCurationProviders = ['ClearlyDefined'];
    values.jobConfigs.analyzer.packageCurationProviderConfig = {
      ClearlyDefined: {
        options: {
          serverUrl: 'https://api.clearlydefined.io',
        },
        secrets: {
          token: 'clearly-defined-token',
        },
      },
      File: {
        options: {
          path: 'curations.yml',
        },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.analyzer?.packageCurationProviders).toEqual([
      {
        type: 'ClearlyDefined',
        id: 'ClearlyDefined',
        enabled: true,
        options: {
          serverUrl: 'https://api.clearlydefined.io',
        },
        secrets: {
          token: 'clearly-defined-token',
        },
      },
    ]);
  });

  it('adds selected reporter package configuration providers when evaluator is disabled', () => {
    const values = createFormValues();
    values.jobConfigs.evaluator.enabled = false;
    values.jobConfigs.reporter.packageConfigurationProviders = ['OrtConfig'];
    values.jobConfigs.reporter.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: {
          path: 'reporter-package-configurations.yml',
        },
        secrets: {
          token: 'reporter-token',
        },
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.evaluator).toBeUndefined();
    expect(payload.jobConfigs.reporter?.packageConfigurationProviders).toEqual([
      {
        type: 'OrtConfig',
        id: 'OrtConfig',
        enabled: true,
        options: {
          path: 'reporter-package-configurations.yml',
        },
        secrets: {
          token: 'reporter-token',
        },
      },
    ]);
  });

  it('sends an empty list of package configuration providers if none are selected', () => {
    const values = createFormValues();
    values.jobConfigs.evaluator.packageConfigurationProviders = [];
    values.jobConfigs.evaluator.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: {
          path: 'evaluator-package-configurations.yml',
        },
        secrets: {},
      },
    };
    values.jobConfigs.reporter.packageConfigurationProviders = [];
    values.jobConfigs.reporter.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: {
          path: 'reporter-package-configurations.yml',
        },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.evaluator?.packageConfigurationProviders).toEqual(
      []
    );
    // The reporter uses the providers of the evaluator.
    expect(
      payload.jobConfigs.reporter?.packageConfigurationProviders
    ).toBeUndefined();
  });

  it('sends an empty list of package curation providers if none are selected', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.packageCurationProviders = [];
    values.jobConfigs.analyzer.packageCurationProviderConfig = {
      ClearlyDefined: {
        options: {
          serverUrl: 'https://api.clearlydefined.io',
        },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.analyzer?.packageCurationProviders).toEqual([]);
  });

  it('omits reporter package configuration providers when evaluator is enabled', () => {
    const values = createFormValues();
    values.jobConfigs.evaluator.packageConfigurationProviders = ['OrtConfig'];
    values.jobConfigs.evaluator.packageConfigurationProviderConfig = {
      OrtConfig: {
        options: {
          path: 'evaluator-package-configurations.yml',
        },
        secrets: {},
      },
    };
    values.jobConfigs.reporter.packageConfigurationProviders = ['File'];
    values.jobConfigs.reporter.packageConfigurationProviderConfig = {
      File: {
        options: {
          path: 'reporter-package-configurations.yml',
        },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.evaluator?.packageConfigurationProviders).toEqual(
      [
        {
          type: 'OrtConfig',
          id: 'OrtConfig',
          enabled: true,
          options: {
            path: 'evaluator-package-configurations.yml',
          },
        },
      ]
    );
    expect(
      payload.jobConfigs.reporter?.packageConfigurationProviders
    ).toBeUndefined();
  });

  it('omits the environment config when no environment settings are configured', () => {
    const values = createFormValues();

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.analyzer?.environmentConfig).toBeUndefined();
  });

  it('preserves multiple environment definitions for the same ecosystem', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.environmentDefinitions = {
      maven: [
        {
          service: 'service-a',
          id: 'repository-a',
          mirrorOf: '',
        },
        {
          service: 'service-b',
          id: 'repository-b',
          mirrorOf: 'central',
        },
      ],
    };

    const payload = formValuesToPayload(values, []);

    expect(
      payload.jobConfigs.analyzer?.environmentConfig?.environmentDefinitions
    ).toEqual(values.jobConfigs.analyzer.environmentDefinitions);
  });

  it('builds package manager configurations from options and mustRunAfter', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.packageManagers = ['Maven', 'NPM'];
    values.jobConfigs.analyzer.packageManagerConfig = {
      Maven: {
        options: { sbtVersion: '1.9.0' },
        secrets: {},
      },
      NPM: {
        options: {},
        secrets: {},
      },
    };
    values.jobConfigs.analyzer.packageManagerMustRunAfter = {
      NPM: ['Maven'],
    };

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.analyzer?.enabledPackageManagers).toEqual([
      'Maven',
      'NPM',
      'Unmanaged',
    ]);
    expect(payload.jobConfigs.analyzer?.packageManagerOptions).toEqual({
      Maven: { options: { sbtVersion: '1.9.0' } },
      NPM: { mustRunAfter: ['Maven'] },
    });
  });

  it('omits default package manager options', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.packageManagers = ['Maven'];
    values.jobConfigs.analyzer.packageManagerConfig = {
      Maven: {
        options: { useMavenDepTree: true },
        secrets: {},
      },
    };

    const payload = formValuesToPayload(values, [
      createPluginDescriptor({
        id: 'Maven',
        type: 'PACKAGE_MANAGER',
        options: [
          {
            name: 'useMavenDepTree',
            description: 'Use the Maven dependency tree.',
            type: 'BOOLEAN',
            defaultValue: 'true',
            isFixed: false,
            isNullable: false,
            isRequired: false,
          },
        ],
      }),
    ]);

    expect(payload.jobConfigs.analyzer?.packageManagerOptions).toBeUndefined();
  });

  it('omits package manager configurations without options or mustRunAfter', () => {
    const values = createFormValues();
    values.jobConfigs.analyzer.packageManagers = ['Maven'];
    values.jobConfigs.analyzer.packageManagerConfig = {
      Maven: { options: {}, secrets: {} },
    };
    values.jobConfigs.analyzer.packageManagerMustRunAfter = {};

    const payload = formValuesToPayload(values, []);

    expect(payload.jobConfigs.analyzer?.packageManagerOptions).toBeUndefined();
  });

  it('splits includes and excludes and drops empty comments', () => {
    const values = createFormValues();
    values.scopes = [
      {
        type: 'exclude',
        pattern: ' test.* ',
        reason: 'TEST_DEPENDENCY_OF',
        comment: '',
      },
      {
        type: 'include',
        pattern: 'releaseRuntimeClasspath',
        reason: 'SOURCE_OF',
        comment: 'Only the shipped code',
      },
    ];
    values.paths = [
      {
        type: 'exclude',
        pattern: 'docs/**',
        reason: 'DOCUMENTATION_OF',
        comment: '',
      },
    ];

    const payload = formValuesToPayload(values, []);

    expect(payload.scopes).toEqual({
      excludes: [{ pattern: 'test.*', reason: 'TEST_DEPENDENCY_OF' }],
      includes: [
        {
          pattern: 'releaseRuntimeClasspath',
          reason: 'SOURCE_OF',
          comment: 'Only the shipped code',
        },
      ],
    });
    expect(payload.paths).toEqual({
      excludes: [{ pattern: 'docs/**', reason: 'DOCUMENTATION_OF' }],
      includes: [],
    });
  });

  it('omits includes and excludes when there are none', () => {
    const payload = formValuesToPayload(createFormValues(), []);

    expect(payload.scopes).toBeUndefined();
    expect(payload.paths).toBeUndefined();
  });
});
