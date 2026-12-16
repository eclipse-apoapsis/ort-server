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

import { get, type FieldErrors } from 'react-hook-form';

import type { PluginType, PreconfiguredPluginDescriptor } from '@/api';
import {
  jobConfigFields,
  runConfigFields,
  type JobConfigField,
} from '@/lib/job-config-fields';
import { flattenErrors, type CreateRunFormValues } from './run-schema';

export const JOB_SECTION_IDS = [
  'analyzer',
  'advisor',
  'scanner',
  'evaluator',
  'reporter',
  'notifier',
] as const;

export type JobSectionId = (typeof JOB_SECTION_IDS)[number];

export const SECTION_IDS = [
  'source',
  'parameters',
  'labels',
  'includesExcludes',
  ...JOB_SECTION_IDS,
] as const;

export type SectionId = (typeof SECTION_IDS)[number];

/** The short names of the sections. */
export const SECTION_LABELS: Record<SectionId, string> = {
  source: 'Source',
  parameters: 'Parameters',
  labels: 'Labels',
  includesExcludes: 'Includes and excludes',
  analyzer: 'Analyzer',
  advisor: 'Advisor',
  scanner: 'Scanner',
  evaluator: 'Evaluator',
  reporter: 'Reporter',
  notifier: 'Notifier',
};

/** The colors of the jobs. */
export const JOB_COLORS: Record<JobSectionId, string> = {
  analyzer: 'bg-analyzer',
  advisor: 'bg-advisor',
  scanner: 'bg-scanner',
  evaluator: 'bg-evaluator',
  reporter: 'bg-reporter',
  // ORT has no color for the notifier.
  notifier: 'bg-muted-foreground',
};

/** The element ID of a section. */
export const sectionDomId = (section: SectionId) => `create-run-${section}`;

/** The element ID of the heading of a section. */
export const sectionHeadingId = (section: SectionId) =>
  `${sectionDomId(section)}-title`;

/** Check whether a section is a job section. */
export const isJobSection = (section: SectionId): section is JobSectionId =>
  (JOB_SECTION_IDS as readonly string[]).includes(section);

/** The form paths of the source section; the paths of the other sections start with theirs. */
const SOURCE_PATHS = [
  'revision',
  'path',
  'jobConfigContext',
  'environmentConfigPath',
  'jobConfigs.ruleSet',
];

/** The form paths that hold the values of a section. */
const sectionPaths = (section: SectionId): string[] => {
  switch (section) {
    case 'source':
      return SOURCE_PATHS;
    case 'parameters':
      return ['jobConfigs.parameters'];
    case 'labels':
      return ['labels'];
    case 'includesExcludes':
      return ['scopes', 'paths'];
    default:
      return [`jobConfigs.${section}`];
  }
};

/**
 * Check whether a section has a validation error. This takes the whole form state rather than
 * its errors: React Hook Form changes the errors object in place, so React Compiler would keep a
 * result computed from that object for as long as the object stays the same, while the form
 * state object changes with every update.
 */
export const sectionHasErrors = (
  formState: { errors: FieldErrors<CreateRunFormValues> },
  section: SectionId
) =>
  sectionPaths(section).some(
    (path) => get(formState.errors, path) !== undefined
  );

type ErrorsFormState = { errors: FieldErrors<CreateRunFormValues> };

/** Get the section that shows the field with the given form path. */
export const sectionForPath = (path: string): SectionId => {
  if (SOURCE_PATHS.includes(path)) return 'source';
  const [first, second = ''] = path.split('.');
  if (first === 'labels') return 'labels';
  if (first === 'scopes' || first === 'paths') return 'includesExcludes';
  if (first === 'jobConfigs') {
    if (second === 'parameters') return 'parameters';
    if ((JOB_SECTION_IDS as readonly string[]).includes(second)) {
      return second as JobSectionId;
    }
  }
  return 'source';
};

/**
 * The fields that hold the settings of each plugin, keyed by the ID of the plugin, with the type
 * of their plugins. The `config` of a job holds the plugins of the job itself.
 */
const PLUGIN_MAP_FIELDS: Record<string, PluginType | undefined> = {
  config: undefined,
  packageManagerConfig: 'PACKAGE_MANAGER',
  packageManagerMustRunAfter: 'PACKAGE_MANAGER',
  packageCurationProviderConfig: 'PACKAGE_CURATION_PROVIDER',
  packageConfigurationProviderConfig: 'PACKAGE_CONFIGURATION_PROVIDER',
  scannerScopes: 'SCANNER',
};

const JOB_PLUGIN_TYPES: Partial<Record<JobSectionId, PluginType>> = {
  advisor: 'ADVISOR',
  scanner: 'SCANNER',
  reporter: 'REPORTER',
};

/**
 * The settings of the jobs in the order the form shows them. Each job shows its settings in this
 * order, so one list serves all of them.
 */
const JOB_FIELD_ORDER = [
  'packageManagers',
  'packageManagerConfig',
  'packageManagerMustRunAfter',
  'packageCurationProviders',
  'packageCurationProviderConfig',
  'repositoryConfigPath',
  'allowDynamicVersions',
  'skipConcluded',
  'skipExcluded',
  'advisors',
  'scanners',
  'formats',
  'config',
  'scannerScopes',
  'packageConfigurationProviders',
  'packageConfigurationProviderConfig',
  'environmentVariables',
  'environmentDefinitions',
  'recipientAddresses',
  'keepAliveWorker',
  'keepAlivePhases',
];

/** The job settings whose name in the form differs from their name in the request. */
const REQUEST_NAMES: Record<string, string> = {
  packageManagers: 'enabledPackageManagers',
  packageManagerConfig: 'packageManagerOptions',
  environmentVariables: 'environmentConfig.environmentVariables',
  environmentDefinitions: 'environmentConfig.environmentDefinitions',
};

/**
 * The settings of the plugins in the lists of plugins, by the selection of the list. The form
 * shows the settings within the list, so their errors take the name of the list.
 */
const PLUGIN_SELECTIONS: Record<string, string> = {
  packageManagerConfig: 'packageManagers',
  packageCurationProviderConfig: 'packageCurationProviders',
  packageConfigurationProviderConfig: 'packageConfigurationProviders',
};

const FIELD_LABELS: Record<string, string> = {
  scopes: 'Scopes',
  paths: 'Paths',
  key: 'Key',
  value: 'Value',
  type: 'Type',
  pattern: 'Pattern',
  reason: 'Reason',
  comment: 'Comment',
  email: 'E-mail address',
  packageManagerMustRunAfter: 'Must run after',
  scannerScopes: 'Scanner scope',
};

/** Turn a camel case name into words, for example `serverUrl` into "Server url". */
const humanize = (name: string) => {
  const words = name.replace(/([a-z0-9])([A-Z])/g, '$1 $2').toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
};

const fieldLabel = (key: string) =>
  (jobConfigFields as Record<string, JobConfigField | undefined>)[key]?.label;

/** The plugin with the ID in the plugin setting of a job, such as `config`. */
const findPlugin = (
  plugins: readonly PreconfiguredPluginDescriptor[],
  job: JobSectionId | undefined,
  setting: string,
  pluginId: string
) => {
  // Plugins of different types can have the same ID.
  const type =
    setting === 'config'
      ? job && JOB_PLUGIN_TYPES[job]
      : PLUGIN_MAP_FIELDS[setting];
  return plugins.find(
    (candidate) =>
      candidate.id === pluginId && (!type || candidate.type === type)
  );
};

/**
 * Describe a form path with the names the form shows, for example `jobConfigs.advisor.advisors`
 * becomes "Advisor › Advisors" and `jobConfigs.advisor.config.OSV.options.serverUrl` becomes
 * "Advisor › OSV › serverUrl". The IDs of plugins are replaced with their display names, and the
 * names of plugin options stay as they are, as the form shows them as they are.
 */
export const describeFieldPath = (
  path: string,
  plugins: readonly PreconfiguredPluginDescriptor[] = []
): string => {
  const section = sectionForPath(path);
  const parts: string[] = [SECTION_LABELS[section]];

  if (section === 'source') {
    const name = path.replace(/^jobConfigs\./, '');
    parts.push(
      (runConfigFields as Record<string, JobConfigField | undefined>)[name]
        ?.label ??
        fieldLabel(name) ??
        humanize(name)
    );
    return parts.join(' › ');
  }

  const segments = path.split('.');
  // Drop the segments that name the section itself.
  const rest =
    section === 'includesExcludes'
      ? segments
      : section === 'labels'
        ? segments.slice(1)
        : segments.slice(2);
  const job = isJobSection(section) ? section : undefined;
  // The key of the field in `jobConfigFields`, to look up the names of its nested fields.
  let fieldKey: string | undefined;

  for (let i = 0; i < rest.length; i++) {
    const segment = rest[i]!;

    if (/^\d+$/.test(segment)) {
      parts.push(`Row ${Number(segment) + 1}`);
      continue;
    }

    if (i === 0 && Object.hasOwn(PLUGIN_MAP_FIELDS, segment)) {
      if (segment !== 'config') {
        const setting = PLUGIN_SELECTIONS[segment] ?? segment;
        parts.push(
          FIELD_LABELS[setting] ??
            fieldLabel(`${job}.${REQUEST_NAMES[setting] ?? setting}`) ??
            humanize(setting)
        );
      }
      const pluginId = rest[1];
      if (pluginId !== undefined) {
        const plugin = findPlugin(plugins, job, segment, pluginId);
        parts.push(plugin?.displayName || pluginId);
        const next = rest[2];
        const optionStart = next === 'options' || next === 'secrets' ? 3 : 2;
        if (rest.length > optionStart) {
          parts.push(rest.slice(optionStart).join('.'));
        }
      }
      break;
    }

    if (i === 0 && job) {
      fieldKey = `${job}.${REQUEST_NAMES[segment] ?? segment}`;
      parts.push(fieldLabel(fieldKey) ?? humanize(segment));
      continue;
    }

    parts.push(
      (fieldKey && fieldLabel(`${fieldKey}.*.${segment}`)) ??
        FIELD_LABELS[segment] ??
        humanize(segment)
    );
  }

  return parts.join(' › ');
};

/** The position of the setting of a job in the form, for the paths of job settings. */
const jobFieldPosition = (path: string) => {
  const [first, , setting] = path.split('.');
  const position =
    first === 'jobConfigs' && setting !== undefined
      ? JOB_FIELD_ORDER.indexOf(setting)
      : -1;
  return position === -1 ? JOB_FIELD_ORDER.length : position;
};

/**
 * The plugin lists that can be reordered, by their selection. These lists show their enabled
 * plugins in the order of the selection, but the validation checks them in the order of the
 * available plugins.
 */
const ORDERED_PLUGIN_SELECTIONS = new Set([
  'packageCurationProviders',
  'packageConfigurationProviders',
]);

/** The position of the plugin in its reorderable list, for the paths of plugin settings. */
const orderedPluginPosition = (path: string, values: unknown) => {
  const [first, job, setting, pluginId] = path.split('.');
  const selectionName = setting && PLUGIN_SELECTIONS[setting];
  if (
    first !== 'jobConfigs' ||
    !selectionName ||
    !ORDERED_PLUGIN_SELECTIONS.has(selectionName) ||
    pluginId === undefined
  ) {
    return 0;
  }
  const selection: unknown = get(values, `jobConfigs.${job}.${selectionName}`);
  const position = Array.isArray(selection) ? selection.indexOf(pluginId) : -1;
  return position === -1 ? Number.MAX_SAFE_INTEGER : position;
};

/**
 * The plugin and the position of its option for the paths of plugin options and secrets, which
 * the validation checks apart, but the form shows in the order of the plugin's options.
 */
const pluginOptionPosition = (
  path: string,
  plugins: readonly PreconfiguredPluginDescriptor[]
) => {
  const [first, job, setting, pluginId, kind, name] = path.split('.');
  if (
    first !== 'jobConfigs' ||
    !setting ||
    !Object.hasOwn(PLUGIN_MAP_FIELDS, setting) ||
    pluginId === undefined ||
    (kind !== 'options' && kind !== 'secrets') ||
    name === undefined
  ) {
    return undefined;
  }
  const plugin = findPlugin(plugins, job as JobSectionId, setting, pluginId);
  const position =
    plugin?.options.findIndex((option) => option.name === name) ?? -1;
  return {
    plugin: `${job}.${setting}.${pluginId}`,
    position: position === -1 ? Number.MAX_SAFE_INTEGER : position,
  };
};

/** Order the options of one plugin as the form shows them, and leave others as they are. */
const compareOptions = (
  a: string,
  b: string,
  plugins: readonly PreconfiguredPluginDescriptor[]
) => {
  const optionA = pluginOptionPosition(a, plugins);
  const optionB = pluginOptionPosition(b, plugins);
  return optionA && optionB && optionA.plugin === optionB.plugin
    ? optionA.position - optionB.position
    : 0;
};

/**
 * Order errors by the position of their sections in the form, and within a job by the position
 * of their settings, plugins and options. The validation checks the plugins of a job after its
 * other settings, but the form shows some of them first.
 */
export const sortBySection = <T extends { path: string }>(
  errors: readonly T[],
  values?: unknown,
  plugins: readonly PreconfiguredPluginDescriptor[] = []
): T[] =>
  errors
    .map((error, index) => ({ error, index }))
    .sort(
      (a, b) =>
        SECTION_IDS.indexOf(sectionForPath(a.error.path)) -
          SECTION_IDS.indexOf(sectionForPath(b.error.path)) ||
        jobFieldPosition(a.error.path) - jobFieldPosition(b.error.path) ||
        orderedPluginPosition(a.error.path, values) -
          orderedPluginPosition(b.error.path, values) ||
        compareOptions(a.error.path, b.error.path, plugins) ||
        a.index - b.index
    )
    .map(({ error }) => error);

/**
 * List the errors of the form state, in the order the form shows them. The form values give the
 * order of the plugins in the lists that can be reordered, and the plugins the order of their
 * options.
 */
export const listFormErrors = (
  formState: ErrorsFormState,
  values?: unknown,
  plugins: readonly PreconfiguredPluginDescriptor[] = []
) => sortBySection(flattenErrors(formState.errors), values, plugins);
