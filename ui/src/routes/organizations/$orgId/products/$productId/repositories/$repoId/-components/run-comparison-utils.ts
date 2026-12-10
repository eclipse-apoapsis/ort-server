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

import type { OrtRunStatistics, OrtRunSummary } from '@/api';
import { isJobFinished } from '@/helpers/job-helpers';

/**
 * Whether a count went up, which is worse for findings, down, or stayed the same. A change of a
 * count that is not a problem, such as packages, is always neutral.
 */
export type CountChangeTone = 'worse' | 'better' | 'neutral';

export type CountChange = {
  /** The signed difference, after minus before. */
  delta: number;
  /** The compact form, e.g. "+3", "−2" or "±0". */
  text: string;
  tone: CountChangeTone;
};

/** Format a signed difference with a true minus sign, e.g. "+3", "−2" or "±0". */
export const formatCountDelta = (delta: number): string => {
  if (delta > 0) return `+${delta}`;
  if (delta < 0) return `−${Math.abs(delta)}`;
  return '±0';
};

/**
 * The change from one count to another, or undefined when either is unknown.
 * @param isProblem Whether a higher count is worse, as it is for findings.
 */
export const getCountChange = (
  before: number | null | undefined,
  after: number | null | undefined,
  isProblem = true
): CountChange | undefined => {
  if (before == null || after == null) return undefined;

  const delta = after - before;

  return {
    delta,
    text: formatCountDelta(delta),
    tone:
      !isProblem || delta === 0 ? 'neutral' : delta > 0 ? 'worse' : 'better',
  };
};

/** Describe a change against an earlier run in words, e.g. "3 more than run 4". */
export const describeCountChange = (
  change: CountChange,
  previousRunIndex: number
): string => {
  if (change.delta === 0) return `Same as run ${previousRunIndex}`;

  return `${Math.abs(change.delta)} ${change.delta > 0 ? 'more' : 'fewer'} than run ${previousRunIndex}`;
};

/** The text color of a change: error red when worse, ok green when better, muted otherwise. */
export const countChangeClassName = (change: CountChange): string =>
  change.tone === 'worse'
    ? 'text-err'
    : change.tone === 'better'
      ? 'text-ok'
      : 'text-muted-foreground';

export type StatisticsCategory = {
  key: 'issues' | 'vulnerabilities' | 'ruleViolations' | 'packages';
  label: string;
  /** Whether a higher count is worse. */
  isProblem: boolean;
  count: (statistics: OrtRunStatistics) => number | null | undefined;
  /** The job whose results the count comes from. */
  job: keyof OrtRunSummary['jobs'];
};

/** The counts of findings of a run, in the order the run pages show them. */
export const findingCategories: readonly StatisticsCategory[] = [
  {
    key: 'issues',
    label: 'Issues',
    isProblem: true,
    count: (statistics) => statistics.issuesCount,
    job: 'analyzer',
  },
  {
    key: 'vulnerabilities',
    label: 'Vulnerabilities',
    isProblem: true,
    count: (statistics) => statistics.vulnerabilitiesCount,
    job: 'advisor',
  },
  {
    key: 'ruleViolations',
    label: 'Rule violations',
    isProblem: true,
    count: (statistics) => statistics.ruleViolationsCount,
    job: 'evaluator',
  },
];

/** The counts a comparison of two runs shows: the findings and the packages. */
export const comparedCategories: readonly StatisticsCategory[] = [
  ...findingCategories,
  {
    key: 'packages',
    label: 'Packages',
    isProblem: false,
    count: (statistics) => statistics.packagesCount,
    job: 'analyzer',
  },
];

export type StatisticsComparisonRow = {
  key: StatisticsCategory['key'];
  label: string;
  before: number | undefined;
  after: number | undefined;
  change: CountChange | undefined;
};

/** A run and its statistics, which may still be loading. */
export type ComparedRun = {
  summary: OrtRunSummary;
  statistics: OrtRunStatistics | undefined;
};

/** A count of a run, or undefined when it is unknown or its job did not finish. */
const countOf = (category: StatisticsCategory, run: ComparedRun) => {
  const job = run.summary.jobs[category.job];

  if (!run.statistics || !job || !isJobFinished(job.status)) return undefined;

  return category.count(run.statistics) ?? undefined;
};

/**
 * One row per compared count with the count of both runs and the change, which is undefined when
 * either count is unknown.
 */
export const compareRunStatistics = (
  before: ComparedRun,
  after: ComparedRun
): StatisticsComparisonRow[] =>
  comparedCategories.map((category) => {
    const beforeCount = countOf(category, before);
    const afterCount = countOf(category, after);

    return {
      key: category.key,
      label: category.label,
      before: beforeCount,
      after: afterCount,
      change: getCountChange(beforeCount, afterCount, category.isProblem),
    };
  });
