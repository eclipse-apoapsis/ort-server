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

import { useQuery } from '@tanstack/react-query';
import { createFileRoute, Outlet } from '@tanstack/react-router';
import {
  Boxes,
  Bug,
  CalendarCheck,
  Eye,
  Files,
  FileText,
  FolderKanban,
  FolderTree,
  HeartPulse,
  ListCheck,
  Logs,
  Scale,
  ShieldQuestion,
  SquareScissors,
} from 'lucide-react';
import { Suspense, useEffect, useRef } from 'react';

import {
  getRepositoryRunOptions,
  getRunStatisticsOptions,
} from '@/api/@tanstack/react-query.gen';
import { PageLayout } from '@/components/page-layout';
import { SidebarNavProps } from '@/components/sidebar';
import { config } from '@/config';
import { isJobFinished, isRunFinished } from '@/helpers/job-helpers';
import { RunDetailsBar } from './-components/run-details-bar';

const Layout = () => {
  const params = Route.useParams();

  // The rail shows how many unresolved findings and how many packages the run has, once its jobs
  // have found them. The figures on the run overview read the same statistics, so refreshing them here
  // while the run is active keeps those current too.
  const { data: ortRun } = useQuery(
    getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    })
  );
  const runFinished = isRunFinished(ortRun?.status);
  const anyJobFinished =
    ortRun !== undefined &&
    Object.values(ortRun.jobs).some((job) => isJobFinished(job?.status));
  const { data: statistics, refetch: refetchStatistics } = useQuery({
    ...getRunStatisticsOptions({ path: { runId: ortRun?.id ?? 0 } }),
    enabled: anyJobFinished,
    refetchInterval: runFinished ? false : config.pollInterval,
  });

  // A run can finish between two polls: fetch its final statistics once more, as polling stops.
  const runWasActive = useRef(false);
  useEffect(() => {
    if (ortRun === undefined) return;
    if (!runFinished) {
      runWasActive.current = true;
    } else if (runWasActive.current) {
      runWasActive.current = false;
      if (anyJobFinished) void refetchStatistics();
    }
  }, [ortRun, runFinished, anyJobFinished, refetchStatistics]);

  const sections: SidebarNavProps['sections'] = [
    {
      items: [
        {
          title: 'Overview',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
          params,
          icon: () => <Eye className='h-4 w-4' />,
        },
      ],
    },
    {
      label: 'Compliance',
      items: [
        {
          title: 'Rule Violations',
          count: statistics?.ruleViolationsCount ?? undefined,
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/rule-violations',
          params,
          search: {
            sortBy: [{ id: 'severity', desc: true }],
            itemResolved: ['Unresolved'],
          },
          icon: () => <Scale className='h-4 w-4' />,
        },
        {
          title: 'Detected Licenses',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings',
          params,
          search: {
            sortBy: [{ id: 'packageCount', desc: true }],
          },
          icon: () => <FileText className='h-4 w-4' />,
        },
        {
          title: 'Detected Snippets',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/snippet-findings',
          params,
          search: {
            sortBy: [{ id: 'name', desc: false }],
          },
          icon: () => <SquareScissors className='h-4 w-4' />,
        },
        {
          title: 'Vulnerabilities',
          count: statistics?.vulnerabilitiesCount ?? undefined,
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/vulnerabilities',
          params,
          search: {
            sortBy: [
              { id: 'rating', desc: true },
              { id: 'epssScore', desc: true },
            ],
            itemResolved: ['Unresolved'],
          },
          icon: () => <ShieldQuestion className='h-4 w-4' />,
        },
        {
          title: 'Health Metrics',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/health-metrics',
          params,
          search: {
            sortBy: [
              { id: 'overallScore', desc: false },
              { id: 'criticalityCounts', desc: true },
            ],
          },
          icon: () => <HeartPulse className='h-4 w-4' />,
        },
      ],
    },
    {
      label: 'Components',
      items: [
        {
          title: 'Projects',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/projects',
          params,
          icon: () => <FolderKanban className='h-4 w-4' />,
        },
        {
          title: 'Packages',
          count: statistics?.packagesCount ?? undefined,
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/packages',
          params,
          icon: () => <Boxes className='h-4 w-4' />,
        },
        {
          title: 'Dependency Graphs',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/dependencies',
          params,
          icon: () => <FolderTree className='h-4 w-4' />,
        },
      ],
    },
    {
      label: 'Reports',
      items: [
        {
          title: 'SBOMs',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/sbom',
          params,
          icon: () => <ListCheck className='h-4 w-4' />,
        },
        {
          title: 'Other',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/reports',
          params,
          icon: () => <Files className='h-4 w-4' />,
        },
      ],
    },
    {
      label: 'Technical',
      items: [
        {
          title: 'Issues',
          count: statistics?.issuesCount ?? undefined,
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/issues',
          params,
          search: {
            sortBy: [{ id: 'severity', desc: true }],
            itemResolved: ['Unresolved'],
          },
          icon: () => <Bug className='h-4 w-4' />,
        },
        {
          title: 'Logs',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/logs',
          params,
          icon: () => <Logs className='h-4 w-4' />,
        },
        {
          title: 'Configuration',
          to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/config',
          params,
          icon: () => <CalendarCheck className='h-4 w-4' />,
        },
      ],
    },
  ];

  return (
    <PageLayout sections={sections} topBar={<RunDetailsBar />}>
      {/* Another run's page starts afresh, so that what was picked on the run before, such as a
          tab, does not carry over to a run that may not have it. */}
      <Suspense key={params.runIndex} fallback={<div>Loading...</div>}>
        <Outlet />
      </Suspense>
    </PageLayout>
  );
};
export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
)({
  loader: async ({ context, params }) => {
    const run = await context.queryClient.ensureQueryData({
      ...getRepositoryRunOptions({
        path: {
          repositoryId: Number.parseInt(params.repoId),
          ortRunIndex: Number.parseInt(params.runIndex),
        },
      }),
      revalidateIfStale: true,
    });
    context.breadcrumbs.run = run.index.toString();
  },
  component: Layout,
});
