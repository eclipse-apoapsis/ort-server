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

import type { CreateRunFormValues } from './run-schema';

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

/** The form paths that hold the values of a section. */
const sectionPaths = (section: SectionId): string[] => {
  switch (section) {
    case 'source':
      return [
        'revision',
        'path',
        'jobConfigContext',
        'environmentConfigPath',
        'jobConfigs.ruleSet',
      ];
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
