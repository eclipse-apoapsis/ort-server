/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { useQuery } from '@tanstack/react-query';
import { Link } from '@tanstack/react-router';
import { useCallback, useEffect, useRef, useState } from 'react';

import { getRepositoryRunsOptions } from '@/api/@tanstack/react-query.gen';
import {
  DEFAULT_RUNS,
  RunsFilterForm,
  type RunsFilterValues,
} from '@/components/form/runs-filter-form';
import { LoadingIndicator } from '@/components/loading-indicator';
import { SheetSection } from '@/components/page-header';
import { Checkbox } from '@/components/ui/checkbox';
import { Label } from '@/components/ui/label';
import { config } from '@/config';
import { convertDurationToHms } from '@/helpers/calculate-duration';
import { layoutRunDurations, RUN_JOBS } from '@/helpers/run-jobs';
import { useNow } from '@/hooks/use-now';
import { toastError } from '@/lib/toast';
import { cn } from '@/lib/utils';

type JobDurationsProps = {
  repoId: string;
  pageIndex: number;
  pageSize: number;
};

const pollInterval = config.pollInterval;

/**
 * The durations of the runs of a repository: one row per run with its jobs in their colors on a
 * time scale shared by all rows, so that longer runs read longer, and its total duration. A row
 * opens its run.
 */
export const JobDurations = ({
  repoId,
  pageIndex,
  pageSize,
}: JobDurationsProps) => {
  // This state drives the query for the runs, and it is updated on form submission.
  const [applied, setApplied] = useState<RunsFilterValues>({
    fetchMode: 'VISIBLE_RUNS',
    nRuns: DEFAULT_RUNS,
  });

  // Whether the rows include the time spent on infrastructure before, between and after jobs.
  const [showInfrastructure, setShowInfrastructure] = useState(false);

  // Compute query params from applied values. The runs on the page are asked for as the runs list
  // asks for them, one more than it shows, so that both share one query and show the same runs.
  const showsVisibleRuns = applied.fetchMode === 'VISIBLE_RUNS';
  const limit = showsVisibleRuns ? pageSize + 1 : applied.nRuns;
  const offset = showsVisibleRuns ? pageIndex * pageSize : undefined;

  const {
    data: runs,
    error: runsError,
    isPending: runsIsPending,
    isError: runsIsError,
  } = useQuery({
    ...getRepositoryRunsOptions({
      path: {
        repositoryId: Number.parseInt(repoId),
      },
      query: { limit, offset, sort: '-index' },
    }),

    refetchInterval: pollInterval,
  });

  // Running jobs grow between polls, which return the same runs until a job changes.
  const now = useNow(
    !runsIsError &&
      (runs?.data.some((run) => !run.finishedAt && run.status !== 'FAILED') ??
        false)
  );

  // Once per error rather than on every render, as the clock renders the chart every second. The
  // runs on the page are those of the runs list, which tells about their errors itself.
  useEffect(() => {
    if (runsError && !showsVisibleRuns) {
      toastError('Unable to load data', runsError);
    }
  }, [runsError, showsVisibleRuns]);

  // Whether the list goes on below what it shows. Scrollbars that show only while scrolling, as
  // in Firefox and on macOS and phones, do not tell, so the list fades out at its bottom.
  const listRef = useRef<HTMLUListElement>(null);
  const [moreBelow, setMoreBelow] = useState(false);
  const updateMoreBelow = useCallback(() => {
    const list = listRef.current;
    setMoreBelow(
      list !== null &&
        list.scrollTop + list.clientHeight < list.scrollHeight - 1
    );
  }, []);
  useEffect(updateMoreBelow, [updateMoreBelow, runs]);

  if (runsIsPending) {
    return <LoadingIndicator />;
  }

  if (runsIsError) {
    return;
  }

  if (runs.pagination.totalCount === 0) {
    return null;
  }

  const shownRuns = showsVisibleRuns ? runs.data.slice(0, pageSize) : runs.data;
  const rows = shownRuns.map((run) => ({
    run,
    ...layoutRunDurations(run, showInfrastructure, now),
  }));
  // The longest run fills the width of its row; all other runs are drawn on the same scale.
  const scale = Math.max(...rows.map(({ total }) => total), 1);
  const percent = (ms: number) => (ms / scale) * 100;

  return (
    <SheetSection
      title='Durations'
      actions={
        <div className='flex flex-wrap items-center justify-end gap-x-6 gap-y-2'>
          <div className='flex items-center gap-2'>
            <span className='text-muted-foreground text-sm'>
              Show durations for
            </span>
            <RunsFilterForm
              initialValues={applied}
              onApply={(values) => {
                // Normalize and apply; this triggers refetch via derived params.
                setApplied({
                  fetchMode: values.fetchMode,
                  nRuns:
                    values.fetchMode === 'CUSTOM_RUNS'
                      ? (values.nRuns ?? DEFAULT_RUNS)
                      : undefined,
                });
              }}
            />
          </div>
          <div className='flex items-center gap-2'>
            <Checkbox
              id='infra'
              checked={showInfrastructure}
              onCheckedChange={(value) => {
                setShowInfrastructure(value === true);
              }}
            />
            <Label htmlFor='infra' className='font-normal'>
              Include infrastructure durations
            </Label>
          </div>
        </div>
      }
    >
      <ul
        ref={listRef}
        aria-label='Run durations'
        data-more-below={moreBelow || undefined}
        onScroll={updateMoreBelow}
        className='scrollbar-visible -mx-2 flex max-h-80 flex-col overflow-y-auto overscroll-contain data-more-below:mask-b-from-[calc(100%-3rem)]'
      >
        {rows.map(({ run, segments, total, laneCount }) => {
          // With infrastructure, a run takes time even before its first job starts.
          const duration =
            segments.length > 0 || showInfrastructure
              ? convertDurationToHms(total)
              : undefined;

          return (
            <li key={run.id}>
              <Link
                to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
                params={{
                  orgId: run.organizationId.toString(),
                  productId: run.productId.toString(),
                  repoId: run.repositoryId.toString(),
                  runIndex: run.index.toString(),
                }}
                aria-label={`Run ${run.index}, ${duration ?? 'no job has started'}`}
                className='hover:bg-muted grid grid-cols-[4.5rem_minmax(0,1fr)_5.5rem] items-center gap-3 px-2 py-1.5 text-sm transition-colors duration-100 focus-visible:outline-offset-[-2px]'
              >
                <span className='font-medium'>Run {run.index}</span>
                <span
                  className='relative block'
                  style={{ height: `${laneCount * 8 - 2}px` }}
                >
                  {Array.from({ length: laneCount }).map((_, lane) => (
                    <span
                      key={lane}
                      aria-hidden
                      className={cn(
                        'absolute left-0 h-1.5',
                        lane === 0 ? 'bg-border' : 'bg-border/50'
                      )}
                      style={{
                        top: `${lane * 8}px`,
                        width: `${percent(total)}%`,
                      }}
                    />
                  ))}
                  {segments.map((segment) => (
                    <span
                      key={segment.key}
                      title={`${segment.label}: ${
                        segment.status === 'FAILED'
                          ? 'failed'
                          : convertDurationToHms(segment.duration)
                      }`}
                      className={cn(
                        'animate-draw-x absolute h-1.5 origin-left',
                        segment.status === 'FAILED' &&
                          'bg-[repeating-linear-gradient(135deg,var(--err)_0_3px,transparent_3px_6px)]',
                        segment.running && 'animate-pulse'
                      )}
                      style={{
                        left: `${percent(segment.start)}%`,
                        width: `max(${percent(segment.duration)}%, 2px)`,
                        top: `${segment.lane * 8}px`,
                        backgroundColor:
                          segment.status === 'FAILED'
                            ? undefined
                            : segment.color,
                        animationDelay: `${percent(segment.start) * 5}ms`,
                      }}
                    />
                  ))}
                </span>
                <span className='text-muted-foreground text-right tabular-nums'>
                  {duration ?? '—'}
                </span>
              </Link>
            </li>
          );
        })}
      </ul>
      <div className='text-muted-foreground mt-2 flex flex-wrap gap-x-4 gap-y-1 text-xs'>
        {RUN_JOBS.map(({ key, label, color }) => (
          <span key={key} className='flex items-center gap-1.5'>
            <span
              aria-hidden
              className='size-2'
              style={{ backgroundColor: color }}
            />
            {label}
          </span>
        ))}
        {showInfrastructure && (
          <span className='flex items-center gap-1.5'>
            <span aria-hidden className='bg-border size-2' />
            Infrastructure
          </span>
        )}
      </div>
    </SheetSection>
  );
};
