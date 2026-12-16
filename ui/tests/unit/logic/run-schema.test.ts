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

import { createRunFormSchema } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/run-schema';
import {
  createFormDefaultValues,
  createPluginDescriptor,
} from '../fixtures/create-run';

const packageConfigurationProviderPlugin = createPluginDescriptor({
  id: 'Dir',
  type: 'PACKAGE_CONFIGURATION_PROVIDER',
  options: [
    {
      name: 'path',
      description: 'Provider path.',
      type: 'STRING',
      isFixed: false,
      isNullable: false,
      isRequired: true,
    },
  ],
});

function createValidFormData() {
  const formData = createFormDefaultValues({
    plugins: {
      packageConfigurationProviderPlugins: [packageConfigurationProviderPlugin],
    },
  });

  formData.revision = 'main';
  formData.jobConfigs.evaluator.packageConfigurationProviders = ['Dir'];
  formData.jobConfigs.evaluator.packageConfigurationProviderConfig = {
    Dir: {
      options: {
        path: 'evaluator-package-configurations',
      },
      secrets: {},
    },
  };
  formData.jobConfigs.reporter.packageConfigurationProviders = ['Dir'];
  formData.jobConfigs.reporter.packageConfigurationProviderConfig = {
    Dir: {
      options: {},
      secrets: {},
    },
  };

  return formData;
}

describe('createRunFormSchema', () => {
  it('ignores reporter package configuration providers when evaluator is enabled', () => {
    const schema = createRunFormSchema(
      [],
      [],
      [],
      [],
      [packageConfigurationProviderPlugin],
      []
    );

    const result = schema.safeParse(createValidFormData());

    expect(result.success).toBe(true);
  });

  it('accepts enum list plugin options', () => {
    const scannerPlugin = createPluginDescriptor({
      id: 'Scanner',
      options: [
        {
          name: 'rules',
          description: 'Enabled rules.',
          type: 'ENUM_LIST',
          enumEntries: ['copyright', 'license'],
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const schema = createRunFormSchema([], [scannerPlugin], [], [], [], []);
    const formData = createValidFormData();
    formData.jobConfigs.scanner.scanners = ['Scanner'];
    formData.jobConfigs.scanner.config = {
      Scanner: {
        options: {
          rules: 'copyright, license',
        },
        secrets: {},
      },
    };

    const result = schema.safeParse(formData);

    expect(result.success).toBe(true);
    const parsedConfig = result.data?.jobConfigs.scanner.config as
      Record<string, { options?: Record<string, unknown> }> | undefined;
    expect(parsedConfig?.Scanner?.options?.rules).toEqual([
      'copyright',
      'license',
    ]);
  });

  it('rejects an empty required enum list plugin option', () => {
    const scannerPlugin = createPluginDescriptor({
      id: 'Scanner',
      options: [
        {
          name: 'rules',
          description: 'Enabled rules.',
          type: 'ENUM_LIST',
          enumEntries: ['copyright', 'license'],
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const schema = createRunFormSchema([], [scannerPlugin], [], [], [], []);
    const formData = createValidFormData();
    formData.jobConfigs.scanner.scanners = ['Scanner'];
    formData.jobConfigs.scanner.config = {
      Scanner: {
        options: {
          rules: [] as unknown as string,
        },
        secrets: {},
      },
    };

    const result = schema.safeParse(formData);

    expect(result.success).toBe(false);
    expect(result.error?.issues.map((issue) => issue.path)).toContainEqual([
      'jobConfigs',
      'scanner',
      'config',
      'Scanner',
      'options',
      'rules',
    ]);
  });

  it('validates the required plugin options of a job only while the job is enabled', () => {
    const advisorPlugin = createPluginDescriptor({
      id: 'OSV',
      type: 'ADVISOR',
      options: [
        {
          name: 'serverUrl',
          description: 'The OSV server URL.',
          type: 'STRING',
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const schema = createRunFormSchema([advisorPlugin], [], [], [], [], []);
    const formData = createValidFormData();
    formData.jobConfigs.advisor.advisors = ['OSV'];
    formData.jobConfigs.advisor.config = {
      OSV: { options: {}, secrets: {} },
    };

    formData.jobConfigs.advisor.enabled = false;
    expect(schema.safeParse(formData).success).toBe(true);

    formData.jobConfigs.advisor.enabled = true;
    expect(schema.safeParse(formData).success).toBe(false);
  });

  it('validates reporter package configuration providers when evaluator is disabled', () => {
    const schema = createRunFormSchema(
      [],
      [],
      [],
      [],
      [packageConfigurationProviderPlugin],
      []
    );
    const formData = createValidFormData();
    formData.jobConfigs.evaluator.enabled = false;

    const result = schema.safeParse(formData);

    expect(result.success).toBe(false);
    expect(result.error?.issues.map((issue) => issue.path)).toContainEqual([
      'jobConfigs',
      'reporter',
      'packageConfigurationProviderConfig',
      'Dir',
      'options',
      'path',
    ]);
  });

  it('rejects selecting both Gradle and GradleInspector', () => {
    const gradlePlugins = [
      createPluginDescriptor({ id: 'Gradle', type: 'PACKAGE_MANAGER' }),
      createPluginDescriptor({
        id: 'GradleInspector',
        type: 'PACKAGE_MANAGER',
      }),
    ];
    const schema = createRunFormSchema(
      [],
      [],
      [],
      [],
      [packageConfigurationProviderPlugin],
      gradlePlugins
    );
    const formData = createValidFormData();
    formData.jobConfigs.analyzer.packageManagers = [
      'Gradle',
      'GradleInspector',
    ];

    const result = schema.safeParse(formData);

    expect(result.success).toBe(false);
    expect(result.error?.issues.map((issue) => issue.path)).toContainEqual([
      'jobConfigs',
      'analyzer',
      'packageManagers',
    ]);
  });

  it('validates required options of selected package managers', () => {
    const packageManagerPlugin = createPluginDescriptor({
      id: 'Maven',
      type: 'PACKAGE_MANAGER',
      options: [
        {
          name: 'sbtVersion',
          description: 'The SBT version.',
          type: 'STRING',
          isFixed: false,
          isNullable: false,
          isRequired: true,
        },
      ],
    });
    const schema = createRunFormSchema(
      [],
      [],
      [],
      [],
      [packageConfigurationProviderPlugin],
      [packageManagerPlugin]
    );
    const formData = createValidFormData();
    formData.jobConfigs.analyzer.packageManagers = ['Maven'];
    formData.jobConfigs.analyzer.packageManagerConfig = {
      Maven: { options: { sbtVersion: '' }, secrets: {} },
    };

    const result = schema.safeParse(formData);

    expect(result.success).toBe(false);
    expect(result.error?.issues.map((issue) => issue.path)).toContainEqual([
      'jobConfigs',
      'analyzer',
      'packageManagerConfig',
      'Maven',
      'options',
      'sbtVersion',
    ]);
  });

  describe('includes and excludes', () => {
    const schema = createRunFormSchema(
      [],
      [],
      [],
      [],
      [packageConfigurationProviderPlugin],
      []
    );

    const issuePaths = (formData: ReturnType<typeof createValidFormData>) =>
      schema.safeParse(formData).error?.issues.map((issue) => issue.path);

    it('accepts valid entries', () => {
      const formData = createValidFormData();
      formData.scopes = [
        {
          type: 'exclude',
          pattern: 'test.*',
          reason: 'TEST_DEPENDENCY_OF',
          comment: '',
        },
        {
          type: 'include',
          pattern: 'test.*',
          reason: 'SOURCE_OF',
          comment: '',
        },
      ];
      formData.paths = [
        {
          type: 'exclude',
          pattern: '[docs/**',
          reason: 'OTHER',
          comment: '',
        },
      ];

      expect(schema.safeParse(formData).success).toBe(true);
    });

    it('rejects a scope pattern that is not a valid regular expression', () => {
      const formData = createValidFormData();
      formData.scopes = [
        {
          type: 'exclude',
          pattern: 'test(',
          reason: 'TEST_DEPENDENCY_OF',
          comment: '',
        },
      ];

      expect(issuePaths(formData)).toContainEqual(['scopes', 0, 'pattern']);
    });

    it('accepts Java flags at the start of a scope pattern', () => {
      const formData = createValidFormData();
      formData.scopes = [
        {
          type: 'exclude',
          pattern: '(?i)test.*',
          reason: 'TEST_DEPENDENCY_OF',
          comment: '',
        },
      ];

      expect(schema.safeParse(formData).success).toBe(true);
    });

    it('rejects an empty pattern', () => {
      const formData = createValidFormData();
      formData.paths = [
        { type: 'exclude', pattern: ' ', reason: 'OTHER', comment: '' },
      ];

      expect(issuePaths(formData)).toContainEqual(['paths', 0, 'pattern']);
    });

    it('rejects a pattern that is already in the list', () => {
      const formData = createValidFormData();
      formData.paths = [
        {
          type: 'exclude',
          pattern: 'docs/**',
          reason: 'OTHER',
          comment: '',
        },
        {
          type: 'exclude',
          pattern: 'docs/** ',
          reason: 'DOCUMENTATION_OF',
          comment: '',
        },
      ];

      expect(issuePaths(formData)).toEqual([['paths', 1, 'pattern']]);
    });

    it('rejects a scope exclude without a reason', () => {
      const formData = createValidFormData();
      formData.scopes = [
        { type: 'exclude', pattern: 'runtime', reason: '', comment: '' },
      ];

      expect(issuePaths(formData)).toContainEqual(['scopes', 0, 'reason']);
    });
  });
});
