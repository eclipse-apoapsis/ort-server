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

import { useQuery, useSuspenseQuery } from '@tanstack/react-query';
import { getRouteApi, Link, useLocation } from '@tanstack/react-router';
import { ChevronLeft, ChevronRight, Download } from 'lucide-react';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { RunFavoriteButton } from '@/components/favorite-button';
import { OrtRunJobStatus } from '@/components/ort-run-job-status';
import { PageHeader } from '@/components/page-header';
import { RunDuration } from '@/components/run-duration';
import { Sha1Component } from '@/components/sha1-component';
import { StatusMark } from '@/components/status-mark';
import { TimestampWithUTC } from '@/components/timestamp-with-utc';
import { Button } from '@/components/ui/button';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { config } from '@/config';
import { isRunFinished } from '@/helpers/job-helpers';
import { isSbomReport } from '@/helpers/report-files';
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { cn } from '@/lib/utils';
import { RerunButton } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components';
import { runNeighboursOptions } from './run-neighbours';

type RunDetailsBarProps = {
  className?: string;
};

const routeApi = getRouteApi(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
);

/** One term and its value in the details line of the run header. */
const Detail = ({
  term,
  hideTerm = false,
  children,
}: {
  term: string;
  hideTerm?: boolean;
  children: React.ReactNode;
}) => (
  <div className='flex items-center gap-1.5'>
    <dt className={cn(hideTerm && 'sr-only')}>{term}</dt>
    <dd className='text-foreground flex items-center gap-1.5'>{children}</dd>
  </div>
);

/** The header of every run page: the run, its details and its actions. */
export const RunDetailsBar = ({ className }: RunDetailsBarProps) => {
  const params = routeApi.useParams();
  const location = useLocation();
  const pollInterval = config.pollInterval;

  const currentIndex = Number.parseInt(params.runIndex);

  // Run indexes can have gaps where runs were deleted, so the previous and next runs are looked up
  // instead of counted. They are not waited for, so that moving to another run does not suspend the
  // page, and the links stay disabled until they are known.
  const { data: neighbours } = useQuery(
    runNeighboursOptions(Number.parseInt(params.repoId), currentIndex)
  );

  const { data: ortRun } = useSuspenseQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    }),
    refetchInterval: (run) =>
      isRunFinished(run.state.data?.status) ? false : pollInterval,
  });

  const { isAllowed: canTriggerRun } = useRepositoryPermission(
    Number.parseInt(params.repoId),
    'TRIGGER_ORT_RUN'
  );

  const previousIndex = neighbours?.previous ?? null;
  const nextIndex = neighbours?.next ?? null;

  const hasPrevious = previousIndex !== null;
  const hasNext = nextIndex !== null;

  // Build a path to another run index while preserving the current sub-route.
  // E.g., if on .../runs/5/config, navigating to run 4 should go to
  // .../runs/4/config instead of /runs/4.
  const buildRunPath = (runIndex: number) => {
    const pathname = location.pathname.replace(
      `/runs/${params.runIndex}`,
      `/runs/${runIndex}`
    );
    return location.searchStr ? `${pathname}${location.searchStr}` : pathname;
  };

  // While the run is active, the overview shows its jobs on the run timeline, so the header
  // leaves them out there until the run has finished.
  const isOverview = location.pathname
    .replace(/\/$/, '')
    .endsWith(`/runs/${params.runIndex}`);
  const showJobs = !isOverview || isRunFinished(ortRun.status);

  // Each download button is only shown if the run has reports of its kind.
  const reportFilenames = ortRun.jobs.reporter?.reportFilenames ?? [];
  const hasSboms = reportFilenames.some(isSbomReport);
  const hasOtherReports = reportFilenames.some(
    (filename) => !isSbomReport(filename)
  );

  const repoParams = {
    orgId: params.orgId,
    productId: params.productId,
    repoId: params.repoId,
  };

  return (
    <PageHeader
      className={className}
      actionsBelow
      title={`Run ${ortRun.index}`}
      adornment={
        <>
          <StatusMark status={ortRun.status} />
          <RunFavoriteButton
            organizationId={params.orgId}
            productId={params.productId}
            repositoryId={params.repoId}
            run={ortRun}
            size='xs'
            variant='ghost'
            className='size-7 p-0'
          />
        </>
      }
      meta={
        <dl className='text-muted-foreground flex flex-wrap items-center gap-x-6 gap-y-1 text-sm'>
          <Detail term='Revision'>
            <span className='font-medium'>{ortRun.revision}</span>
            {ortRun.resolvedRevision &&
              ortRun.revision !== ortRun.resolvedRevision && (
                <>
                  <span className='text-muted-foreground'>@</span>
                  <Sha1Component sha1={ortRun.resolvedRevision} />
                </>
              )}
          </Detail>
          {ortRun.userDisplayName && (
            <Detail term='Created by'>
              {ortRun.userDisplayName.username ? (
                <Tooltip>
                  <TooltipTrigger className='cursor-default font-medium'>
                    {ortRun.userDisplayName.fullName ||
                      ortRun.userDisplayName.username}
                  </TooltipTrigger>
                  <TooltipContent>
                    {ortRun.userDisplayName.username}
                  </TooltipContent>
                </Tooltip>
              ) : (
                <span className='font-medium'>
                  {ortRun.userDisplayName.fullName}
                </span>
              )}
            </Detail>
          )}
          <Detail term='Created at' hideTerm>
            <TimestampWithUTC timestamp={ortRun.createdAt} />
          </Detail>
          <Detail term='Duration'>
            <span className='font-medium'>
              <RunDuration
                createdAt={ortRun.createdAt}
                finishedAt={ortRun.finishedAt ?? undefined}
              />
            </span>
          </Detail>
          <Detail term='Run ID'>
            <span className='font-medium'>{ortRun.id}</span>
          </Detail>
          {showJobs && (
            <Detail term='Jobs' hideTerm>
              <OrtRunJobStatus
                jobs={ortRun.jobs}
                orgId={params.orgId}
                productId={params.productId}
                repoId={params.repoId}
                runIndex={params.runIndex}
              />
            </Detail>
          )}
        </dl>
      }
      actions={
        <>
          <nav aria-label='Runs' className='flex items-center'>
            <Button
              asChild
              variant='outline'
              size='icon'
              className='rounded-r-none'
            >
              <Link
                to={hasPrevious ? buildRunPath(previousIndex!) : '#'}
                disabled={!hasPrevious}
                aria-label='Previous run'
                className='aria-disabled:opacity-40'
              >
                <ChevronLeft />
              </Link>
            </Button>
            <Button
              asChild
              variant='outline'
              className='-ml-px rounded-none px-3'
            >
              <Link
                to='/organizations/$orgId/products/$productId/repositories/$repoId/runs'
                params={repoParams}
              >
                All runs
              </Link>
            </Button>
            <Button
              asChild
              variant='outline'
              size='icon'
              className='-ml-px rounded-l-none'
            >
              <Link
                to={hasNext ? buildRunPath(nextIndex!) : '#'}
                disabled={!hasNext}
                aria-label='Next run'
                className='aria-disabled:opacity-40'
              >
                <ChevronRight />
              </Link>
            </Button>
          </nav>
          {hasSboms && (
            <Button asChild variant='outline'>
              <Link
                to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/sbom'
                params={params}
              >
                <Download />
                Download SBOMs
              </Link>
            </Button>
          )}
          {hasOtherReports && (
            <Button asChild variant='outline'>
              <Link
                to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/reports'
                params={params}
              >
                <Download />
                Download reports
              </Link>
            </Button>
          )}
          <RerunButton
            // A run started from here is credited to its own run, also when another run is
            // opened before it has started.
            key={ortRun.id}
            {...repoParams}
            runIndex={ortRun.index}
            canTriggerRun={canTriggerRun !== false}
          />
        </>
      }
    />
  );
};
