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
import { createFileRoute, Link } from '@tanstack/react-router';
import { ExternalLink, PlusIcon } from 'lucide-react';

import {
  getRepositoryOptions,
  getRepositoryRunsOptions,
} from '@/api/@tanstack/react-query.gen';
import { ActionTooltipTrigger } from '@/components/action-tooltip-trigger';
import { JobDurations } from '@/components/charts/job-durations';
import { RepositoryFavoriteButton } from '@/components/favorite-button';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { PageHeader, SheetSection } from '@/components/page-header';
import { Button } from '@/components/ui/button';
import { Tooltip, TooltipContent } from '@/components/ui/tooltip';
import { useRepositoryPermission } from '@/hooks/use-authorization';
import { getRepositoryTypeLabel } from '@/lib/types';
import {
  CompareRunsButton,
  RepositoryRunsTable,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components';
import { paginationSearchParameterSchema } from '@/schemas';
import { useTablePrefsStore } from '@/store/table-prefs.store';

const RepositoryRunsComponent = () => {
  const runPageSize = useTablePrefsStore((state) => state.runPageSize);
  const params = Route.useParams();
  const search = Route.useSearch();
  const { isAllowed: canTriggerRun } = useRepositoryPermission(
    Number.parseInt(params.repoId),
    'TRIGGER_ORT_RUN'
  );
  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = Math.min(search.pageSize || runPageSize, maxRunPageSize);

  const {
    data: repo,
    error: repoError,
    isPending: repoIsPending,
    isError: repoIsError,
  } = useQuery({
    ...getRepositoryOptions({
      path: { repositoryId: Number.parseInt(params.repoId) },
    }),
  });

  if (repoIsPending) {
    return <LoadingIndicator />;
  }

  if (repoIsError) {
    return <LoadError what='the repository' error={repoError} />;
  }

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader
        title={
          <Link className='link font-semibold' to={repo.url} target='_blank'>
            {repo.url}
            <ExternalLink className='text-muted-foreground ml-2 inline size-4 align-baseline' />
          </Link>
        }
        adornment={
          <RepositoryFavoriteButton
            organizationId={params.orgId}
            productId={params.productId}
            repository={repo}
            size='xs'
            variant='ghost'
            className='size-6 p-0'
          />
        }
        description={
          <span className='flex flex-col gap-0.5'>
            <span>
              {repo.name && (
                <>
                  <span className='text-foreground font-medium'>
                    {repo.name}
                  </span>
                  {' · '}
                </>
              )}
              {getRepositoryTypeLabel(repo.type)} repository · ID{' '}
              <span className='text-foreground font-medium'>{repo.id}</span>
            </span>
            {repo.description && <span>{repo.description}</span>}
          </span>
        }
        actions={
          <Tooltip>
            <ActionTooltipTrigger disabled={canTriggerRun === false}>
              <Button asChild disabled={canTriggerRun === false}>
                <Link
                  to='/organizations/$orgId/products/$productId/repositories/$repoId/create-run'
                  params={{
                    orgId: params.orgId,
                    productId: params.productId,
                    repoId: params.repoId,
                  }}
                >
                  <PlusIcon />
                  New run
                </Link>
              </Button>
            </ActionTooltipTrigger>
            {canTriggerRun === false && (
              <TooltipContent>Insufficient permissions.</TooltipContent>
            )}
          </Tooltip>
        }
      />
      <JobDurations
        repoId={params.repoId}
        pageIndex={pageIndex}
        pageSize={pageSize}
      />
      <SheetSection
        title='Runs'
        actions={<CompareRunsButton repositoryId={repo.id} />}
      >
        <RepositoryRunsTable
          orgId={params.orgId}
          productId={params.productId}
          repoId={params.repoId}
          pageIndex={pageIndex}
          pageSize={pageSize}
          search={search}
        />
      </SheetSection>
    </div>
  );
};

/**
 * The most runs a page of the runs list shows. The list asks for one run more than it shows, so
 * that its last run can show how it changed since the run before it, and the server returns at
 * most 100 runs.
 */
const maxRunPageSize = 99;

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/runs/'
)({
  validateSearch: paginationSearchParameterSchema,
  loaderDeps: ({ search: { page, pageSize } }) => ({ page, pageSize }),
  loader: async ({
    context: { queryClient },
    params,
    deps: { page, pageSize },
  }) => {
    // Read the default page size from the store at loader time so the
    // prefetched query key matches the component, which reads the same
    // (live) preference. A module-level snapshot would go stale after the
    // user changes their page-size preference during the session.
    const limit = Math.min(
      pageSize || useTablePrefsStore.getState().runPageSize,
      maxRunPageSize
    );

    await Promise.allSettled([
      queryClient.prefetchQuery({
        ...getRepositoryOptions({
          path: { repositoryId: Number.parseInt(params.repoId) },
        }),
      }),
      queryClient.prefetchQuery({
        ...getRepositoryRunsOptions({
          path: { repositoryId: Number.parseInt(params.repoId) },
          // The list asks for one run more than it shows; see `RepositoryRunsTable`.
          query: {
            limit: limit + 1,
            offset: page ? (page - 1) * limit : 0,
            sort: '-index',
          },
        }),
      }),
    ]);
  },
  component: RepositoryRunsComponent,
  pendingComponent: LoadingIndicator,
});
