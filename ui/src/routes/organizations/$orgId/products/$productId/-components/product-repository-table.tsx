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
import { getRouteApi, Link } from '@tanstack/react-router';

import { Repository } from '@/api';
import {
  getOrganizationOptions,
  getProductOptions,
  getProductRepositoriesOptions,
} from '@/api/@tanstack/react-query.gen';
import { DataTable } from '@/components/data-table/data-table';
import { EmptyList } from '@/components/data-table/no-results';
import { RepositoryFavoriteButton } from '@/components/favorite-button';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import {
  createAppColumnHelper,
  selectNoTableState,
  useAppTable,
} from '@/hooks/use-app-table';
import { useProductPermission } from '@/hooks/use-authorization';
import { useTablePrefsStore } from '@/store/table-prefs.store';
import { LastJobStatus } from './last-job-status';
import { LastRunDate } from './last-run-date';
import { LastRunStatus } from './last-run-status';
import { RepositoryItemCounts } from './repository-item-counts';
import { TotalRuns } from './total-runs';

const columnHelper = createAppColumnHelper<Repository>();

const routeApi = getRouteApi('/organizations/$orgId/products/$productId/');

export const ProductRepositoryTable = () => {
  const repoPageSize = useTablePrefsStore((state) => state.repoPageSize);
  const setRepoPageSize = useTablePrefsStore((state) => state.setRepoPageSize);
  const navigate = routeApi.useNavigate();
  const params = routeApi.useParams();
  const { isAllowed: canCreateRepository } = useProductPermission(
    Number.parseInt(params.productId),
    'CREATE_REPOSITORY'
  );
  const search = routeApi.useSearch();

  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : repoPageSize;
  const nameFilter = search.filter ? search.filter : undefined;

  const { data: organization } = useQuery({
    ...getOrganizationOptions({
      path: { organizationId: Number.parseInt(params.orgId) },
    }),
  });

  const { data: product } = useQuery({
    ...getProductOptions({
      path: { productId: Number.parseInt(params.productId) },
    }),
  });

  const {
    data: repositories,
    error: reposError,
    isPending: reposIsPending,
    isError: reposIsError,
  } = useQuery({
    ...getProductRepositoriesOptions({
      path: { productId: Number.parseInt(params.productId) },
      query: {
        limit: pageSize,
        offset: pageIndex * pageSize,
        filter: nameFilter,
      },
    }),
  });

  const columns = columnHelper.columns([
    columnHelper.accessor(
      (repository) => `${repository.name ?? ''} ${repository.url}`.trim(),
      {
        id: 'repository',
        header: 'Repositories',
        size: 300,
        cell: ({ row }) => {
          const linkParams = {
            orgId: row.original.organizationId.toString(),
            productId: row.original.productId.toString(),
            repoId: row.original.id.toString(),
          };

          return (
            <>
              <div className='flex flex-wrap items-center gap-1.5'>
                <Link
                  className='link'
                  to={
                    '/organizations/$orgId/products/$productId/repositories/$repoId'
                  }
                  params={linkParams}
                >
                  {row.original.name || row.original.url}
                </Link>
                {organization && product && (
                  <RepositoryFavoriteButton
                    organization={organization}
                    organizationId={row.original.organizationId}
                    product={product}
                    productId={row.original.productId}
                    repository={row.original}
                    size='xs'
                    variant='ghost'
                    className='size-6 p-0'
                  />
                )}
              </div>
              {row.original.name && (
                <Link
                  className='link block'
                  to={
                    '/organizations/$orgId/products/$productId/repositories/$repoId'
                  }
                  params={linkParams}
                >
                  {row.original.url}
                </Link>
              )}
              <div className='text-muted-foreground text-sm md:inline'>
                {row.original.type}
                {row.original.description
                  ? ` | ${row.original.description}`
                  : ''}
              </div>
            </>
          );
        },
        meta: {
          filter: {
            filterVariant: 'regex',
            setFilterValue: (value: string | undefined) => {
              navigate({
                search: { ...search, page: 1, filter: value },
              });
            },
          },
        },
      }
    ),
    columnHelper.display({
      id: 'runs',
      header: 'Runs',
      size: 50,
      cell: ({ row }) => (
        <Link
          to='/organizations/$orgId/products/$productId/repositories/$repoId/runs'
          params={{
            orgId: row.original.organizationId.toString(),
            productId: row.original.productId.toString(),
            repoId: row.original.id.toString(),
          }}
          className='link'
        >
          <TotalRuns repoId={row.original.id} />
        </Link>
      ),
      enableColumnFilter: false,
    }),
    columnHelper.display({
      id: 'runStatus',
      header: 'Last Run Status',
      cell: ({ row }) => (
        <div className='flex flex-col gap-1'>
          <LastRunStatus repoId={row.original.id} />
          <div className='flex'>
            <RepositoryItemCounts repoId={row.original.id} />
          </div>
        </div>
      ),
      enableColumnFilter: false,
    }),
    columnHelper.display({
      id: 'lastRunDate',
      header: 'Last Run Date',
      cell: ({ row }) => <LastRunDate repoId={row.original.id} />,
      meta: {
        widthPercentage: 12,
      },
      enableColumnFilter: false,
    }),
    columnHelper.display({
      id: 'jobStatus',
      header: 'Job Statuses',
      cell: ({ row }) => <LastJobStatus repoId={row.original.id} />,
      meta: {
        widthPercentage: 8,
      },
      enableColumnFilter: false,
    }),
  ]);

  const table = useAppTable(
    {
      data: repositories?.data || [],
      columns,
      pageCount: Math.ceil(
        (repositories?.pagination.totalCount ?? 0) / pageSize
      ),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
        columnFilters: [{ id: 'repository', value: nameFilter }],
      },
      manualPagination: true,
    },
    selectNoTableState
  );

  if (reposIsPending) {
    return <LoadingIndicator />;
  }

  if (reposIsError) {
    return <LoadError what='repositories' error={reposError} />;
  }

  return (
    <DataTable
      table={table}
      noResultsContent={
        <EmptyList
          nextStep={canCreateRepository && 'Add one with "Add repository".'}
        >
          No repositories yet.
        </EmptyList>
      }
      clearFiltersOptions={{
        search: { ...search, page: 1, filter: undefined },
      }}
      setCurrentPageOptions={(currentPage) => {
        return {
          search: { ...search, page: currentPage },
        };
      }}
      setPageSizeOptions={(size) => {
        setRepoPageSize(size);
        return {
          search: { ...search, page: 1, pageSize: size },
        };
      }}
    />
  );
};
