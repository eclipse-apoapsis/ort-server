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
import { Suspense } from 'react';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { PageLayout } from '@/components/page-layout';
import { SidebarNavProps } from '@/components/sidebar';
import { RunDetailsBar } from './-components/run-details-bar';

const Layout = () => {
  const params = Route.useParams();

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
      <Suspense fallback={<div>Loading...</div>}>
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
