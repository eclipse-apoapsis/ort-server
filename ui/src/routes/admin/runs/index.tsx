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
  useMutation,
  useQuery,
  useQueryClient,
  useSuspenseQuery,
} from '@tanstack/react-query';
import { createFileRoute, Link } from '@tanstack/react-router';
import { Repeat, View } from 'lucide-react';
import z from 'zod';

import { OrtRunStatus, OrtRunSummary } from '@/api';
import {
  deleteRepositoryRunMutation,
  getOrganizationOptions,
  getProductOptions,
  getRepositoryOptions,
  getRunsOptions,
  getRunsQueryKey,
} from '@/api/@tanstack/react-query.gen';
import { zOrtRunStatus } from '@/api/zod.gen';
import { DataTable } from '@/components/data-table/data-table';
import { DeleteDialog } from '@/components/delete-dialog';
import { DeleteIconButton } from '@/components/delete-icon-button';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { OrtRunJobStatus } from '@/components/ort-run-job-status';
import { PageHeader } from '@/components/page-header';
import { RunDuration } from '@/components/run-duration';
import { StatusMark } from '@/components/status-mark';
import { TimestampWithUTC } from '@/components/timestamp-with-utc';
import { Button } from '@/components/ui/button';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { config } from '@/config';
import {
  createAppColumnHelper,
  selectNoTableState,
  useAppTable,
} from '@/hooks/use-app-table';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';
import {
  paginationSearchParameterSchema,
  statusSearchParameterSchema,
} from '@/schemas';

const defaultPageSize = 10;
const pollInterval = config.pollInterval;

const columnHelper = createAppColumnHelper<OrtRunSummary>();

const RunsComponent = () => {
  const search = Route.useSearch();
  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : defaultPageSize;
  const status = search.status;
  const navigate = Route.useNavigate();

  const columnFilters = status ? [{ id: 'status', value: status }] : [];

  const columns = columnHelper.columns([
    columnHelper.display({
      id: 'repository',
      header: 'Repository',
      cell: function CellComponent({ row }) {
        const { data: repo } = useQuery({
          ...getRepositoryOptions({
            path: { repositoryId: row.original.repositoryId },
          }),
        });

        const { data: org } = useQuery({
          ...getOrganizationOptions({
            path: { organizationId: row.original.organizationId },
          }),
        });

        const { data: prod } = useQuery({
          ...getProductOptions({
            path: { productId: row.original.productId },
          }),
        });

        return (
          <div>
            <Link
              className='link block wrap-anywhere'
              to={
                '/organizations/$orgId/products/$productId/repositories/$repoId'
              }
              params={{
                orgId: row.original.organizationId.toString(),
                productId: row.original.productId.toString(),
                repoId: row.original.repositoryId.toString(),
              }}
            >
              {repo?.url}
            </Link>
            <div className='text-muted-foreground text-xs wrap-anywhere italic'>
              in{' '}
              <Link
                className='hover:underline'
                to={'/organizations/$orgId'}
                params={{ orgId: row.original.organizationId.toString() }}
              >
                {org?.name}
              </Link>
              /
              <Link
                className='hover:underline'
                to={'/organizations/$orgId/products/$productId'}
                params={{
                  orgId: row.original.organizationId.toString(),
                  productId: row.original.productId.toString(),
                }}
              >
                {prod?.name}
              </Link>
            </div>
          </div>
        );
      },
      enableColumnFilter: false,
    }),
    columnHelper.accessor('createdAt', {
      header: 'Created',
      cell: ({ row }) => (
        <TimestampWithUTC timestamp={row.original.createdAt} />
      ),
      size: 95,
      enableColumnFilter: false,
    }),
    columnHelper.accessor('finishedAt', {
      header: 'Finished',
      cell: ({ row }) =>
        row.original.finishedAt ? (
          <TimestampWithUTC timestamp={row.original.finishedAt} />
        ) : (
          <span className='italic'>Not finished yet</span>
        ),
      size: 95,
      enableColumnFilter: false,
    }),
    columnHelper.accessor('status', {
      header: 'Status',
      cell: ({ row }) => <StatusMark status={row.original.status} />,
      meta: {
        filter: {
          filterVariant: 'select',
          selectOptions: zOrtRunStatus.options.map((status) => ({
            label: status,
            value: status,
          })),
          setSelected: (statuses: OrtRunStatus[]) => {
            navigate({
              search: {
                ...search,
                page: 1,
                status: statuses.length === 0 ? undefined : statuses,
              },
            });
          },
        },
      },
    }),
    columnHelper.display({
      id: 'jobStatuses',
      header: 'Jobs',
      cell: ({ row }) => (
        <OrtRunJobStatus
          jobs={row.original.jobs}
          orgId={row.original.organizationId.toString()}
          productId={row.original.productId.toString()}
          repoId={row.original.repositoryId.toString()}
          runIndex={row.original.index.toString()}
        />
      ),
      size: 100,
      enableColumnFilter: false,
    }),
    columnHelper.display({
      id: 'duration',
      header: 'Duration',
      cell: ({ row }) => (
        <RunDuration
          createdAt={row.original.createdAt}
          finishedAt={row.original.finishedAt ?? undefined}
        />
      ),
      size: 100,
      enableColumnFilter: false,
    }),
    columnHelper.display({
      id: 'actions',
      header: () => <div className='w-full text-center'>Actions</div>,
      cell: function ActionsCell({ row }) {
        const queryClient = useQueryClient();

        const repository = useSuspenseQuery({
          ...getRepositoryOptions({
            path: {
              repositoryId: row.original.repositoryId,
            },
          }),
        });

        const { mutateAsync: deleteRun } = useMutation({
          ...deleteRepositoryRunMutation(),
          onSuccess() {
            toast.info('Delete Run', {
              description: `Run "${row.original.index}" deleted successfully.`,
            });
            queryClient.invalidateQueries({
              queryKey: getRunsQueryKey(),
            });
          },
          onError(error: ApiError) {
            toastError(error.message, error);
          },
        });

        async function handleDelete() {
          await deleteRun({
            path: {
              ortRunIndex: row.original.index,
              repositoryId: row.original.repositoryId,
            },
          });
        }

        return (
          <div className='flex flex-col items-center gap-2'>
            <Tooltip>
              <TooltipTrigger asChild>
                <Button variant='outline' asChild size='sm' className='w-10'>
                  <Link
                    to={
                      '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
                    }
                    params={{
                      orgId: row.original.organizationId.toString(),
                      productId: row.original.productId.toString(),
                      repoId: row.original.repositoryId.toString(),
                      runIndex: row.original.index.toString(),
                    }}
                  >
                    <View className='h-4 w-4' />
                  </Link>
                </Button>
              </TooltipTrigger>
              <TooltipContent>View the details of this run</TooltipContent>
            </Tooltip>
            <Tooltip>
              <TooltipTrigger asChild>
                <Button variant='outline' asChild size='sm' className='w-10'>
                  <Link
                    to='/organizations/$orgId/products/$productId/repositories/$repoId/create-run'
                    params={{
                      orgId: row.original.organizationId.toString(),
                      productId: row.original.productId.toString(),
                      repoId: row.original.repositoryId.toString(),
                    }}
                    search={{
                      rerunIndex: row.original.index,
                    }}
                  >
                    <Repeat className='h-4 w-4' />
                  </Link>
                </Button>
              </TooltipTrigger>
              <TooltipContent>
                Create a new run based on this run
              </TooltipContent>
            </Tooltip>
            <DeleteDialog
              thingName={
                <>
                  run with index{' '}
                  <span className='font-bold'>{row.original.index}</span> from
                  repository{' '}
                  <span className='font-bold'>{repository.data.url}</span>
                </>
              }
              uiComponent={<DeleteIconButton />}
              onDelete={handleDelete}
            />
          </div>
        );
      },
      size: 70,
      enableColumnFilter: false,
    }),
  ]);

  const { data: runs } = useQuery({
    ...getRunsOptions({
      query: { limit: 1 },
    }),
    refetchInterval: pollInterval,
  });

  const { data, error, isPending } = useQuery({
    ...getRunsOptions({
      query: {
        limit: pageSize,
        offset: pageIndex * pageSize,
        status: status?.join(','),
      },
    }),
    refetchInterval: pollInterval,
  });

  const table = useAppTable(
    {
      data: data?.data || [],
      columns,
      pageCount: Math.ceil((data?.pagination.totalCount ?? 0) / pageSize),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
        columnFilters,
      },
      manualPagination: true,
      manualFiltering: true,
    },
    selectNoTableState
  );

  const totalRuns = runs?.pagination.totalCount;
  const filteredRuns = data?.pagination.totalCount;
  const filtersInUse =
    totalRuns !== undefined &&
    filteredRuns !== undefined &&
    filteredRuns !== totalRuns;
  const matching = `, ${filteredRuns} matching filters`;

  return (
    <div className='flex flex-col gap-6'>
      <PageHeader
        title={
          <>
            Runs
            {totalRuns !== undefined && (
              <>
                {' '}
                ({totalRuns} in total{filtersInUse && matching})
              </>
            )}
          </>
        }
        description='A list of all runs.'
      />
      {error ? (
        <LoadError what='runs' error={error} />
      ) : isPending ? (
        <LoadingIndicator />
      ) : (
        <DataTable
          table={table}
          clearFiltersOptions={{
            to: Route.to,
            search: { ...search, page: 1, status: undefined },
          }}
          setCurrentPageOptions={(currentPage) => {
            return {
              to: Route.to,
              search: { ...search, page: currentPage },
            };
          }}
          setPageSizeOptions={(size) => {
            return {
              to: Route.to,
              search: { ...search, page: 1, pageSize: size },
            };
          }}
        />
      )}
    </div>
  );
};

export const Route = createFileRoute('/admin/runs/')({
  validateSearch: z.object({
    ...paginationSearchParameterSchema.shape,
    ...statusSearchParameterSchema.shape,
  }),
  loaderDeps: ({ search: { page, pageSize, status } }) => ({
    page,
    pageSize,
    status,
  }),
  loader: async ({
    context: { queryClient },
    deps: { page, pageSize, status },
  }) => {
    await Promise.all([
      queryClient.prefetchQuery({
        ...getRunsOptions({
          query: {
            limit: pageSize || defaultPageSize,
            offset: page ? (page - 1) * (pageSize || defaultPageSize) : 0,
            status: status?.join(','),
          },
        }),
      }),
      queryClient.prefetchQuery({
        ...getRunsOptions({
          query: { limit: 1 },
        }),
      }),
    ]);
  },
  component: RunsComponent,
  pendingComponent: LoadingIndicator,
});
