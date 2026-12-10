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

import { useQuery, useSuspenseQuery } from '@tanstack/react-query';

import type { JobSummary, OrtRunStatistics, OrtRunSummary } from '@/api';
import { getRunStatisticsOptions } from '@/api/@tanstack/react-query.gen';
import { ItemCounts, ItemCountsSkeleton } from '@/components/item-counts';
import { QueryBoundary } from '@/components/query-boundary';
import { config } from '@/config';
import { isJobFinished } from '@/helpers/job-helpers';
import { useRefetchWhenFinished } from '@/hooks/use-refetch-when-finished';
import { cn } from '@/lib/utils';
import {
  countChangeClassName,
  describeCountChange,
  findingCategories,
  getCountChange,
} from './run-comparison-utils';

const showBadge = (jobSummary: JobSummary | null | undefined) => {
  return jobSummary != null && isJobFinished(jobSummary.status);
};

type RunItemCountsProps = {
  summary: OrtRunSummary;
  /** The run before this one, to show how the counts changed since then. */
  previous?: OrtRunSummary;
};

export const RunItemCounts = ({ summary, previous }: RunItemCountsProps) => (
  <QueryBoundary fallback={<ItemCountsSkeleton wide />} resetKey={summary.id}>
    <RunItemCountsInner summary={summary} previous={previous} />
  </QueryBoundary>
);

// The columns of the badges of `ItemCounts`, which the changes stand under.
const badgeColumns = ['col-start-1', 'col-start-2', 'col-start-3'];

/**
 * How each count changed since the previous run, under its badge and lined up with its icon, so
 * that every change starts at the same place however long the count and the change are.
 * Counts that did not change, or whose job did not finish in both runs, show nothing, so that the
 * changes stand out when scanning the runs.
 */
const RunItemChanges = ({
  summary,
  previous,
  statistics,
  previousStatistics,
}: {
  summary: OrtRunSummary;
  previous: OrtRunSummary;
  statistics: OrtRunStatistics;
  previousStatistics: OrtRunStatistics;
}) => {
  const changes = findingCategories.flatMap((category, position) => {
    if (
      !showBadge(summary.jobs[category.job]) ||
      !showBadge(previous.jobs[category.job])
    ) {
      return [];
    }

    const change = getCountChange(
      category.count(previousStatistics),
      category.count(statistics)
    );

    return change && change.delta !== 0
      ? [
          {
            key: category.key,
            label: category.label,
            column: badgeColumns[position],
            change,
          },
        ]
      : [];
  });

  if (changes.length === 0) return null;

  return (
    <div className='text-2xs grid grid-cols-3 gap-1 tabular-nums'>
      {changes.map(({ key, label, column, change }) => {
        // The category is named, since unchanged ones are left out and a screen reader
        // cannot tell from the position which count changed.
        const description = `${label}: ${describeCountChange(change, previous.index)}`;

        return (
          <span
            key={key}
            data-testid={`run-item-change-${key}`}
            title={description}
            // The badge's border and padding, which put the icon 7px in.
            className={cn('w-14 pl-1.75', column)}
          >
            <span aria-hidden className={countChangeClassName(change)}>
              {change.text}
            </span>
            <span className='sr-only'>{description}</span>
          </span>
        );
      })}
    </div>
  );
};

const RunItemCountsInner = ({ summary, previous }: RunItemCountsProps) => {
  const statistics = useSuspenseQuery({
    ...getRunStatisticsOptions({
      path: { runId: summary.id },
    }),
    refetchInterval: config.pollInterval,
  });

  // The previous run is usually the next row of the page, which loads its statistics anyway. The
  // changes are left out until they are there, rather than holding up the counts.
  const previousStatistics = useQuery({
    ...getRunStatisticsOptions({
      path: { runId: previous?.id ?? 0 },
    }),
    enabled: previous !== undefined,
    // The previous run may be beyond the page, where no row keeps its statistics up to date.
    refetchInterval: previous?.finishedAt ? false : config.pollInterval,
  });
  useRefetchWhenFinished(previous, previousStatistics);

  const counts = (
    <ItemCounts
      statistics={statistics.data}
      wide
      showIssues={showBadge(summary.jobs.analyzer)}
      showVulnerabilities={showBadge(summary.jobs.advisor)}
      showRuleViolations={showBadge(summary.jobs.evaluator)}
      link={{
        params: {
          orgId: summary.organizationId.toString(),
          productId: summary.productId.toString(),
          repoId: summary.repositoryId.toString(),
          runIndex: summary.index.toString(),
        },
        issuesSearch: {
          sortBy: [{ id: 'severity', desc: true }],
          itemResolved: ['Unresolved'],
        },
        vulnerabilitiesSearch: {
          sortBy: [
            { id: 'rating', desc: true },
            { id: 'epssScore', desc: true },
          ],
          itemResolved: ['Unresolved'],
        },
        ruleViolationsSearch: {
          sortBy: [{ id: 'severity', desc: true }],
          itemResolved: ['Unresolved'],
        },
      }}
    />
  );

  if (!previous || !previousStatistics.data) return counts;

  return (
    <div className='flex flex-col gap-0.5'>
      {counts}
      <RunItemChanges
        summary={summary}
        previous={previous}
        statistics={statistics.data}
        previousStatistics={previousStatistics.data}
      />
    </div>
  );
};
