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
  Criticality,
  JobStatus,
  OrtRunStatus,
  Severity,
  VulnerabilityRating,
} from '@/api';
import { ItemResolved } from '@/schemas';

// Combine statuses reported either by ORT Runs or the individual jobs within them.
export type Status = JobStatus | OrtRunStatus | undefined;

// There is no vulnerability rating in the OpenApi spec, so define it here.
export const vulnerabilityRatings = {
  CRITICAL: 4,
  HIGH: 3,
  MEDIUM: 2,
  LOW: 1,
  NONE: 0,
} as const;

// TailwindCSS classes matching to statuses
//
// Note: all color classes need to be defined as they are here, as they
// are formed in compilation time and cannot be interpolated in runtimet.

const STATUS_BACKGROUND_COLOR: {
  [K in Exclude<Status, undefined>]: string;
} = {
  CREATED: 'bg-neutral-soft text-muted-foreground',
  SCHEDULED: 'bg-input text-foreground',
  RUNNING: 'bg-live text-live-foreground',
  ACTIVE: 'bg-live text-live-foreground',
  FAILED: 'bg-err text-background',
  FINISHED: 'bg-ok text-background',
  FINISHED_WITH_ISSUES: 'bg-warn-fill text-warn-fill-foreground',
} as const;

// Text badges that name a status are drawn in a soft tint of the status color.
const STATUS_MARK_COLOR: {
  [K in Exclude<Status, undefined>]: string;
} = {
  CREATED: 'bg-neutral-soft text-muted-foreground',
  SCHEDULED: 'bg-neutral-soft text-foreground',
  RUNNING: 'bg-live text-live-foreground',
  ACTIVE: 'bg-live text-live-foreground',
  FAILED: 'bg-err-soft text-err',
  FINISHED: 'bg-ok-soft text-ok',
  FINISHED_WITH_ISSUES: 'bg-warn-soft text-warn',
} as const;

const STATUS_FONT_COLOR: { [K in Exclude<Status, undefined>]: string } = {
  CREATED: 'text-muted-foreground',
  SCHEDULED: 'text-muted-foreground',
  RUNNING: 'text-live',
  ACTIVE: 'text-live',
  FAILED: 'text-err',
  FINISHED: 'text-ok',
  FINISHED_WITH_ISSUES: 'text-warn',
} as const;

const STATUS_CLASS: {
  [K in Exclude<Status, undefined>]: string;
} = {
  CREATED: 'w-2.5 h-2.5 rounded-xs',
  SCHEDULED: 'w-2.5 h-2.5 rounded-xs',
  RUNNING: 'w-2.5 h-2.5 rounded-xs animate-pulse',
  ACTIVE: 'w-2.5 h-2.5 rounded-xs animate-pulse',
  FAILED: 'w-2.5 h-2.5 rounded-xs',
  FINISHED: 'w-2.5 h-2.5 rounded-xs',
  FINISHED_WITH_ISSUES: 'w-2.5 h-2.5 rounded-xs',
} as const;

const RULE_VIOLATION_SEVERITY_BG_COLOR: {
  [K in Severity]: string;
} = {
  ERROR: 'bg-err text-background',
  WARNING: 'bg-warn-fill text-warn-fill-foreground',
  HINT: 'bg-muted-foreground text-background',
} as const;

const ISSUE_SEVERITY_BG_COLOR: {
  [K in Severity]: string;
} = {
  ERROR: 'bg-err text-background',
  WARNING: 'bg-warn-fill text-warn-fill-foreground',
  HINT: 'bg-muted-foreground text-background',
} as const;

// TailwindCSS class accessor functions
//
// As some TailwindCSS classes need to be returned with an
// accessor function which handles an undefined status specifically,
// access all classes through functions for the sake of consistency
// in code which uses these classes.

// Get the color class for coloring the background of elements
export function getStatusBackgroundColor(status: Status): string {
  if (status === undefined) {
    return 'bg-border text-muted-foreground';
  }
  return STATUS_BACKGROUND_COLOR[status];
}

// Get the color class for a badge that names a status
export function getStatusMarkColor(status: Status): string {
  if (status === undefined) {
    return 'bg-neutral-soft text-muted-foreground';
  }
  return STATUS_MARK_COLOR[status];
}

// Get the color class for font coloring
export function getStatusFontColor(status: Status): string {
  if (status === undefined) {
    return 'text-muted-foreground/60';
  }
  return STATUS_FONT_COLOR[status];
}

// Get the general class for the elements
export function getStatusClass(status: Status): string {
  if (status === undefined) {
    return 'w-2.5 h-2.5 rounded-xs';
  }
  return STATUS_CLASS[status];
}

// Get the color class for coloring the background of vulnerability ratings
export function getVulnerabilityRatingBackgroundColor(
  rating: VulnerabilityRating
): string {
  switch (rating) {
    case 'CRITICAL':
      return 'bg-sev-critical text-background';
    case 'HIGH':
      return 'bg-sev-high text-background';
    case 'MEDIUM':
      return 'bg-sev-medium text-sev-ink';
    case 'LOW':
      return 'bg-sev-low text-sev-ink';
    case 'NONE':
    default:
      return 'bg-neutral-soft text-muted-foreground';
  }
}

const healthMetricCriticalities: Record<Criticality, number> = {
  CRITICAL: 4,
  HIGH: 3,
  MEDIUM: 2,
  LOW: 1,
};

// Compare health metric criticalities, treating a missing one as the lowest.
export function compareHealthMetricCriticality(
  a: Criticality | null | undefined,
  b: Criticality | null | undefined
): number {
  return (
    (a ? healthMetricCriticalities[a] : 0) -
    (b ? healthMetricCriticalities[b] : 0)
  );
}

// Get the color class for coloring the background of health metric criticalities
export function getHealthMetricCriticalityBackgroundColor(
  criticality: Criticality | null | undefined
): string {
  switch (criticality) {
    case 'CRITICAL':
      return 'bg-sev-critical text-background';
    case 'HIGH':
      return 'bg-sev-high text-background';
    case 'MEDIUM':
      return 'bg-sev-medium text-sev-ink';
    case 'LOW':
      return 'bg-sev-low text-sev-ink';
    default:
      return 'bg-neutral-soft text-muted-foreground';
  }
}

// Get the color class for coloring the background of rule violation severities
export function getRuleViolationSeverityBackgroundColor(
  severity: Severity
): string {
  return RULE_VIOLATION_SEVERITY_BG_COLOR[severity];
}

// Get the color class for coloring the background of issue severities
export function getIssueSeverityBackgroundColor(severity: Severity): string {
  return ISSUE_SEVERITY_BG_COLOR[severity];
}

// Get the color class for resolved status of items like issues, vulnerabilities, and rule violations.
// Reuse the issue severity background colors for 'Resolved' status.
export function getResolvedBackgroundColor(status: ItemResolved): string {
  return status === 'Resolved'
    ? getIssueSeverityBackgroundColor('HINT')
    : getIssueSeverityBackgroundColor('WARNING');
}

// Ecosystems by language family. Each family has its own hue, and the ecosystems within a
// family are shades of it. The class names are written out so that Tailwind finds them.
// Ecosystem colors are always shown next to the ecosystem's name, so they are not mistaken
// for a status, severity or job color.
export const ECOSYSTEM_FAMILIES: {
  name: string;
  ecosystems: Record<string, string>;
}[] = [
  {
    name: 'Java, Kotlin and Scala',
    ecosystems: {
      Maven: 'bg-eco-jvm',
      Gradle: 'bg-eco-jvm/80',
      GradleInspector: 'bg-eco-jvm/65',
      SBT: 'bg-eco-jvm/50',
      Tycho: 'bg-eco-jvm/50',
    },
  },
  {
    name: 'JavaScript',
    ecosystems: {
      NPM: 'bg-eco-js',
      Yarn: 'bg-eco-js/80',
      Yarn2: 'bg-eco-js/65',
      PNPM: 'bg-eco-js/50',
      Bower: 'bg-eco-js/50',
    },
  },
  {
    name: 'Python',
    ecosystems: {
      PIP: 'bg-eco-python',
      Poetry: 'bg-eco-python/80',
      Pipenv: 'bg-eco-python/65',
    },
  },
  {
    name: 'Go',
    ecosystems: {
      GoMod: 'bg-eco-go',
    },
  },
  {
    name: 'Rust',
    ecosystems: {
      Cargo: 'bg-eco-rust',
    },
  },
  {
    name: '.NET',
    ecosystems: {
      NuGet: 'bg-eco-dotnet',
    },
  },
  {
    name: 'Ruby',
    ecosystems: {
      Bundler: 'bg-eco-ruby',
    },
  },
  {
    name: 'Swift and Objective-C',
    ecosystems: {
      SwiftPM: 'bg-eco-apple',
      CocoaPods: 'bg-eco-apple/80',
      Carthage: 'bg-eco-apple/65',
    },
  },
  {
    name: 'PHP',
    ecosystems: {
      Composer: 'bg-eco-php',
    },
  },
  {
    name: 'C and C++',
    ecosystems: {
      Conan: 'bg-eco-cpp',
      Bazel: 'bg-eco-cpp/80',
    },
  },
  {
    name: 'Dart, Haskell and Gleam',
    ecosystems: {
      Pub: 'bg-eco-other',
      Stack: 'bg-eco-other/80',
      Hex: 'bg-eco-other/65',
    },
  },
];

// Get the color class for coloring the background of ecosystems. Ecosystems without a family,
// such as ORT project files and SPDX documents, are grey.
export function getEcosystemBackgroundColor(ecosystem: string): string {
  return (
    ECOSYSTEM_FAMILIES.find((family) => ecosystem in family.ecosystems)
      ?.ecosystems[ecosystem] ?? 'bg-input'
  );
}
