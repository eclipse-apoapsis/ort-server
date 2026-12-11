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

import {
  AdvisorJobConfiguration,
  AnalyzerJobConfiguration,
  EvaluatorJobConfiguration,
  NotifierJobConfiguration,
  PathIncludesExcludes,
  PostRepositoryRun,
  PreconfiguredPluginDescriptor,
  ReporterJobConfiguration,
  ScannerJobConfiguration,
  ScopeIncludesExcludes,
} from '@/api';
import { convertArrayToMap } from './form-primitives';
import { formEntriesToIncludesExcludes } from './includes-excludes';
import {
  createPackageManagerPayload,
  createPluginPayload,
  createProviderPluginPayload,
  UNMANAGED_PACKAGE_MANAGER_ID,
} from './plugin-utils';
import type { CreateRunFormValues } from './run-schema';

/**
 * Due to API schema and requirements for the form schema, the form values can't be directly passed
 * to the API. This function converts form values to correct payload to create an ORT run.
 */
export function formValuesToPayload(
  values: CreateRunFormValues,
  plugins: PreconfiguredPluginDescriptor[]
): PostRepositoryRun {
  //
  // Analyzer configuration
  //

  // In ORT Server, running or not running a job for and ORT Run is decided
  // based on the presence or absence of the corresponding job configuration
  // in the request body. If a job is disabled in the UI, we pass "undefined"
  // as the configuration for that job in the request body, in effect leaving
  // it empty, and thus disabling the job.
  const allDefinitions = values.jobConfigs.analyzer.environmentDefinitions;
  const filteredDefinitions: NonNullable<typeof allDefinitions> = {};
  for (const [packageManager, entries] of Object.entries(
    allDefinitions ?? {}
  )) {
    if (entries.length > 0) {
      filteredDefinitions[packageManager] = entries;
    }
  }
  const environmentDefinitions =
    Object.keys(filteredDefinitions).length > 0
      ? filteredDefinitions
      : undefined;

  const environmentVariables =
    values.jobConfigs.analyzer.environmentVariables &&
    values.jobConfigs.analyzer.environmentVariables.length > 0
      ? values.jobConfigs.analyzer.environmentVariables
      : undefined;

  const environmentConfig =
    environmentDefinitions || environmentVariables
      ? {
          ...(environmentDefinitions ? { environmentDefinitions } : {}),
          ...(environmentVariables ? { environmentVariables } : {}),
        }
      : undefined;

  const analyzerConfig: AnalyzerJobConfiguration = {
    allowDynamicVersions: values.jobConfigs.analyzer.allowDynamicVersions,
    repositoryConfigPath:
      values.jobConfigs.analyzer.repositoryConfigPath || undefined,
    skipExcluded: values.jobConfigs.analyzer.skipExcluded,
    ...(environmentConfig ? { environmentConfig } : {}),
    // Determine the enabled package managers by filtering the packageManagers object
    // and finding those for which 'enabled' is true.
    enabledPackageManagers: [
      ...values.jobConfigs.analyzer.packageManagers,
      UNMANAGED_PACKAGE_MANAGER_ID,
    ],
    // Construct packageManagerOptions by including options for enabled package managers
    // that have options set in the form.
    packageManagerOptions: createPackageManagerPayload(
      values.jobConfigs.analyzer.packageManagerConfig,
      values.jobConfigs.analyzer.packageManagerMustRunAfter,
      values.jobConfigs.analyzer.packageManagers,
      plugins
    ),
    packageCurationProviders: createProviderPluginPayload(
      values.jobConfigs.analyzer.packageCurationProviderConfig,
      values.jobConfigs.analyzer.packageCurationProviders,
      plugins,
      'PACKAGE_CURATION_PROVIDER'
    ),
    keepAliveWorker: values.jobConfigs.analyzer.keepAliveWorker || undefined,
    keepAlivePhases:
      values.jobConfigs.analyzer.keepAliveWorker &&
      values.jobConfigs.analyzer.keepAlivePhases?.length
        ? values.jobConfigs.analyzer.keepAlivePhases
        : undefined,
  };

  //
  // Advisor configuration
  //

  const advisorConfig: AdvisorJobConfiguration | undefined = values.jobConfigs
    .advisor.enabled
    ? {
        skipExcluded: values.jobConfigs.advisor.skipExcluded,
        advisors: values.jobConfigs.advisor.advisors,
        config: createPluginPayload(
          values.jobConfigs.advisor.config,
          values.jobConfigs.advisor.advisors,
          plugins,
          'ADVISOR'
        ),
        keepAliveWorker: values.jobConfigs.advisor.keepAliveWorker || undefined,
      }
    : undefined;

  //
  // Scanner configuration
  //

  const scannerConfig = values.jobConfigs.scanner.enabled
    ? ((): ScannerJobConfiguration => {
        const allScanners = values.jobConfigs.scanner.scanners;
        const scopes = values.jobConfigs.scanner.scannerScopes;
        // When any scanner is set to 'packages' or 'projects', both lists must be
        // populated explicitly (because an unset projectScanners means "all scanners
        // scan everything"). Scanners set to 'both' (or with no explicit scope) must
        // therefore appear in *both* lists whenever the override is active.
        const hasProjectScannerOverride = allScanners.some(
          (s) => scopes[s] === 'projects' || scopes[s] === 'packages'
        );
        // 'both' / undefined / 'packages' → goes into scanners (package scanning)
        const packageScanners = allScanners.filter(
          (s) => !scopes[s] || scopes[s] === 'both' || scopes[s] === 'packages'
        );
        // 'both' / undefined / 'projects' → goes into projectScanners (project scanning)
        // Only populated when the override is active; otherwise omitted so that the
        // backend treats every scanner in `scanners` as scanning both.
        const projectScanners = hasProjectScannerOverride
          ? allScanners.filter(
              (s) =>
                !scopes[s] || scopes[s] === 'both' || scopes[s] === 'projects'
            )
          : undefined;
        return {
          skipConcluded: values.jobConfigs.scanner.skipConcluded,
          skipExcluded: values.jobConfigs.scanner.skipExcluded,
          keepAliveWorker:
            values.jobConfigs.scanner.keepAliveWorker || undefined,
          // Always send the package scanners, even if the list is empty, because the
          // backend applies the default scanners if the field is absent.
          scanners: packageScanners,
          projectScanners,
          config: createPluginPayload(
            values.jobConfigs.scanner.config,
            allScanners,
            plugins,
            'SCANNER'
          ),
        };
      })()
    : undefined;

  //
  // Evaluator configuration
  //

  const evaluatorConfig: EvaluatorJobConfiguration | undefined = values
    .jobConfigs.evaluator.enabled
    ? {
        packageConfigurationProviders: createProviderPluginPayload(
          values.jobConfigs.evaluator.packageConfigurationProviderConfig,
          values.jobConfigs.evaluator.packageConfigurationProviders,
          plugins,
          'PACKAGE_CONFIGURATION_PROVIDER'
        ),
        keepAliveWorker:
          values.jobConfigs.evaluator.keepAliveWorker || undefined,
      }
    : undefined;

  //
  // Reporter configuration
  //

  const reporterConfig: ReporterJobConfiguration | undefined = values.jobConfigs
    .reporter.enabled
    ? {
        formats: values.jobConfigs.reporter.formats,
        config: createPluginPayload(
          values.jobConfigs.reporter.config,
          values.jobConfigs.reporter.formats,
          plugins,
          'REPORTER'
        ),
        packageConfigurationProviders: evaluatorConfig
          ? undefined
          : createProviderPluginPayload(
              values.jobConfigs.reporter.packageConfigurationProviderConfig,
              values.jobConfigs.reporter.packageConfigurationProviders,
              plugins,
              'PACKAGE_CONFIGURATION_PROVIDER'
            ),
        keepAliveWorker:
          values.jobConfigs.reporter.keepAliveWorker || undefined,
      }
    : undefined;

  //
  // Notifier configuration
  //

  // Convert the recipient addresses back to an array of strings, as expected by the back-end.
  const addresses = values.jobConfigs.notifier.recipientAddresses
    ? values.jobConfigs.notifier.recipientAddresses.map(
        (recipient) => recipient.email
      )
    : undefined;
  const notifierConfig: NotifierJobConfiguration | undefined = values.jobConfigs
    .notifier.enabled
    ? {
        recipientAddresses: addresses || undefined,
        keepAliveWorker:
          values.jobConfigs.notifier.keepAliveWorker || undefined,
      }
    : undefined;

  //
  // Create the payload from worker configurations
  //

  const parameters = values.jobConfigs.parameters
    ? convertArrayToMap(values.jobConfigs.parameters)
    : undefined;
  const labels = values.labels ? convertArrayToMap(values.labels) : undefined;

  return {
    revision: values.revision,
    path: values.path,
    scopes: formEntriesToIncludesExcludes<ScopeIncludesExcludes>(values.scopes),
    paths: formEntriesToIncludesExcludes<PathIncludesExcludes>(values.paths),
    jobConfigs: {
      analyzer: analyzerConfig,
      advisor: advisorConfig,
      scanner: scannerConfig,
      evaluator: evaluatorConfig,
      reporter: reporterConfig,
      notifier: notifierConfig,
      parameters,
      ruleSet: values.jobConfigs.ruleSet || undefined,
    },
    labels,
    jobConfigContext: values.jobConfigContext,
    environmentConfigPath: values.environmentConfigPath,
  };
}
