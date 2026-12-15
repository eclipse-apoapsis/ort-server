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

import { useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute, Link } from '@tanstack/react-router';
import type { ReactNode } from 'react';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { LoadingIndicator } from '@/components/loading-indicator';
import { QueryBoundary, QueryErrorFallback } from '@/components/query-boundary';
import { RunTimeline } from '@/components/run-timeline';
import { StatisticsCard, StatisticsRow } from '@/components/statistics-card';
import { Skeleton } from '@/components/ui/skeleton';
import { config } from '@/config';
import { isRunFinished } from '@/helpers/job-helpers';
import { RUN_JOBS } from '@/helpers/run-jobs';
import { DetectedLicensesStatisticsCard } from './-components/detected-licenses-statistics-card';
import {
  RuleViolationsPreview,
  VulnerabilitiesPreview,
} from './-components/findings-previews';
import { IssuesStatisticsCard } from './-components/issues-statistics-card';
import { PackagesStatisticsCard } from './-components/packages-statistics-card';
import { RuleViolationsStatisticsCard } from './-components/rule-violations-statistics-card';
import { VulnerabilitiesStatisticsCard } from './-components/vulnerabilities-statistics-card';

type RunStatisticsFallbackProps = {
  value: ReactNode;
};

export const RunStatisticsFallback = ({
  value,
}: RunStatisticsFallbackProps) => (
  <StatisticsRow>
    <StatisticsCard title='Rule Violations' value={value} />
    <StatisticsCard title='Vulnerabilities' value={value} />
    <StatisticsCard title='Packages' value={value} />
    <StatisticsCard title='Detected Licenses' value={value} />
    <StatisticsCard title='Issues' value={value} />
  </StatisticsRow>
);

const RunComponent = () => {
  const params = Route.useParams();
  const pollInterval = config.pollInterval;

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
  // The server can add or remove jobs when it resolves the configuration of the run.
  const jobConfigs = ortRun.resolvedJobConfigs ?? ortRun.jobConfigs;

  return (
    <div className='flex flex-col gap-8'>
      <RunTimeline
        createdAt={ortRun.createdAt}
        finishedAt={ortRun.finishedAt}
        status={ortRun.status}
        jobs={ortRun.jobs}
        included={RUN_JOBS.filter(({ key }) => jobConfigs[key]).map(
          ({ key }) => key
        )}
      />
      <QueryBoundary
        fallback={
          <RunStatisticsFallback value={<Skeleton className='h-8 w-12' />} />
        }
        errorFallback={(props) => (
          <RunStatisticsFallback value={<QueryErrorFallback {...props} />} />
        )}
        resetKey={ortRun.id}
      >
        <StatisticsRow className='[&>a:hover]:bg-muted/60'>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/rule-violations'
            params={{
              orgId: params.orgId,
              productId: params.productId,
              repoId: params.repoId,
              runIndex: params.runIndex,
            }}
            search={{
              sortBy: [{ id: 'severity', desc: true }],
              itemResolved: ['Unresolved'],
            }}
          >
            <RuleViolationsStatisticsCard
              jobIncluded={jobConfigs.evaluator != null}
              runId={ortRun.id}
              status={ortRun.jobs.evaluator?.status}
            />
          </Link>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/vulnerabilities'
            params={{
              orgId: params.orgId,
              productId: params.productId,
              repoId: params.repoId,
              runIndex: params.runIndex,
            }}
            search={{
              sortBy: [
                { id: 'rating', desc: true },
                { id: 'epssScore', desc: true },
              ],
              itemResolved: ['Unresolved'],
            }}
          >
            <VulnerabilitiesStatisticsCard
              jobIncluded={jobConfigs.advisor != null}
              runId={ortRun.id}
              status={ortRun.jobs.advisor?.status}
            />
          </Link>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/packages'
            params={{
              orgId: params.orgId,
              productId: params.productId,
              repoId: params.repoId,
              runIndex: params.runIndex,
            }}
          >
            <PackagesStatisticsCard
              jobIncluded={jobConfigs.analyzer != null}
              runId={ortRun.id}
              status={ortRun.jobs.analyzer?.status}
            />
          </Link>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings'
            params={{
              orgId: params.orgId,
              productId: params.productId,
              repoId: params.repoId,
              runIndex: params.runIndex,
            }}
          >
            <DetectedLicensesStatisticsCard
              jobIncluded={jobConfigs.scanner != null}
              runId={ortRun.id}
              runFinished={isRunFinished(ortRun.status)}
              status={ortRun.jobs.scanner?.status}
            />
          </Link>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/issues'
            params={{
              orgId: params.orgId,
              productId: params.productId,
              repoId: params.repoId,
              runIndex: params.runIndex,
            }}
            search={{
              sortBy: [{ id: 'severity', desc: true }],
              itemResolved: ['Unresolved'],
            }}
          >
            <IssuesStatisticsCard
              jobIncluded={jobConfigs.analyzer != null}
              runId={ortRun.id}
              status={ortRun.jobs.analyzer?.status}
            />
          </Link>
        </StatisticsRow>
      </QueryBoundary>
      <div className='grid gap-8 lg:grid-cols-2'>
        <RuleViolationsPreview ortRun={ortRun} params={params} />
        <VulnerabilitiesPreview ortRun={ortRun} params={params} />
      </div>
    </div>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/'
)({
  component: RunComponent,
  pendingComponent: LoadingIndicator,
});
