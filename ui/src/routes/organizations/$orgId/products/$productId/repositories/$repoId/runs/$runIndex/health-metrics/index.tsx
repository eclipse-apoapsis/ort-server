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

import { useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { ExpandedState } from '@tanstack/react-table';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { useState } from 'react';
import z from 'zod';

import type { PackageHealthMetrics } from '@/api';
import {
  getRepositoryRunOptions,
  getRunHealthMetricAdvisorsOptions,
  getRunHealthMetricsOptions,
} from '@/api/@tanstack/react-query.gen';
import { DataTableCards } from '@/components/data-table-cards/data-table-cards';
import { MarkItems } from '@/components/data-table/mark-items';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
import {
  convertToBackendSorting,
  EMPTY_SORTING_STATE,
  updateColumnSorting,
} from '@/helpers/handle-multisort';
import { identifierToString } from '@/helpers/identifier-conversion';
import {
  createAppColumnHelper,
  selectNoTableState,
  useAppTable,
} from '@/hooks/use-app-table';
import type { AppRow } from '@/hooks/use-app-table';
import { ACTION_COLUMN_SIZE } from '@/lib/constants';
import {
  advisorSearchParameterSchema,
  markedSearchParameterSchema,
  packageIdentifierSearchParameterSchema,
  packageIdTypeSchema,
  paginationSearchParameterSchema,
  sortingSearchParameterSchema,
} from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { PackageHealthCard } from './-components/package-health-card';
import { PackageHealthDetails } from './-components/package-health-details';

const defaultPageSize = 10;
const supportedSortColumns = new Set([
  'identifier',
  'purl',
  'criticalityCounts',
  'overallScore',
]);

const columnHelper = createAppColumnHelper<PackageHealthMetrics>();

const HealthMetricsComponent = () => {
  const params = Route.useParams();
  const search = Route.useSearch();
  const navigate = Route.useNavigate();
  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : defaultPageSize;
  const packageIdentifier = search.pkgId;
  const advisor = search.advisor;
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);
  const sortBy = search.sortBy?.filter((sort) =>
    supportedSortColumns.has(sort.id)
  );

  const { data: ortRun } = useSuspenseQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    }),
  });

  const {
    data: advisors,
    isError: advisorsIsError,
    error: advisorsError,
  } = useSuspenseQuery({
    ...getRunHealthMetricAdvisorsOptions({
      path: { runId: ortRun.id },
    }),
  });

  const columns = columnHelper.columns([
    columnHelper.display({
      id: 'details',
      header: 'Details',
      size: ACTION_COLUMN_SIZE,
      cell: function CellComponent({ row }) {
        return (
          <div className='flex items-center gap-1'>
            <Button
              variant='outline'
              size='sm'
              {...{
                onClick: row.getToggleExpandedHandler(),
                style: { cursor: 'pointer' },
              }}
            >
              {row.getIsExpanded() ? (
                <ChevronUp className='h-4 w-4' />
              ) : (
                <ChevronDown className='h-4 w-4' />
              )}
            </Button>
            <MarkItems
              row={row}
              setMarked={(marked) => {
                return {
                  to: Route.to,
                  search: {
                    ...search,
                    // If no items are marked for inspection, remove the "marked" parameter
                    // from search parameters.
                    marked: marked === '' ? undefined : marked,
                  },
                };
              }}
            />
          </div>
        );
      },
    }),
    columnHelper.display({
      id: 'card',
      cell: ({ row }) => (
        <PackageHealthCard item={row.original} params={params} />
      ),
    }),
    columnHelper.accessor(
      (item) => {
        if (packageIdType === packageIdTypeSchema.enum.PURL) {
          return item.purl ?? identifierToString(item.identifier);
        } else {
          return identifierToString(item.identifier);
        }
      },

      {
        id: `${packageIdType === packageIdTypeSchema.enum.ORT_ID ? 'identifier' : 'purl'}`,
        header: 'Package ID',
        meta: {
          filter: {
            filterVariant: 'text',
            setFilterValue: (value: string | undefined) => {
              navigate({
                search: { ...search, page: 1, pkgId: value },
              });
            },
          },
        },
      }
    ),
    columnHelper.accessor(
      (item) =>
        item.advisorResults.map(
          (result) => result.summary?.overallScore?.value
        ),
      {
        id: 'overallScore',
        header: 'Overall score',
        enableColumnFilter: false,
      }
    ),
    columnHelper.accessor((item) => item.criticalityCounts, {
      id: 'criticalityCounts',
      header: 'Criticality counts',
      enableColumnFilter: false,
    }),
    columnHelper.accessor(
      (item) => item.advisorResults.map((result) => result.advisor.name),
      {
        id: 'advisorName',
        header: 'Advisor',
        enableSorting: false,
        enableColumnFilter: advisors.length > 1,
        meta: {
          filter: {
            filterVariant: 'select',
            selectOptions: advisors.map((advisor) => ({
              label: advisor,
              value: advisor,
            })),
            setSelected: (advisors: string[]) => {
              navigate({
                search: {
                  ...search,
                  page: 1,
                  advisor: advisors.length === 0 ? undefined : advisors,
                },
              });
            },
          },
        },
      }
    ),
  ]);

  const columnId =
    packageIdType === packageIdTypeSchema.enum.ORT_ID ? 'identifier' : 'purl';

  const {
    data: totalHealthMetrics,
    isError: totalIsError,
    error: totalError,
  } = useSuspenseQuery({
    ...getRunHealthMetricsOptions({
      path: { runId: ortRun.id },
      query: { limit: 1 },
    }),
  });

  const {
    data: healthMetrics,
    isError,
    error,
  } = useSuspenseQuery({
    ...getRunHealthMetricsOptions({
      path: { runId: ortRun.id },
      query: {
        limit: pageSize,
        offset: pageIndex * pageSize,
        sort: convertToBackendSorting(sortBy),
        advisors: advisor?.join(','),
        ...(packageIdType === packageIdTypeSchema.enum.ORT_ID
          ? { identifier: packageIdentifier }
          : { purl: packageIdentifier }),
      },
    }),
  });

  const renderSubComponent = ({
    row,
  }: {
    row: AppRow<PackageHealthMetrics>;
  }) => (
    <PackageHealthDetails item={row.original} runCreatedAt={ortRun.createdAt} />
  );

  const [expanded, setExpanded] = useState<ExpandedState>(
    search.marked ? { [search.marked]: true } : {}
  );

  const table = useAppTable(
    {
      data: healthMetrics.data,
      columns,
      pageCount: Math.ceil(healthMetrics.pagination.totalCount / pageSize),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
        columnFilters: [
          { id: columnId, value: packageIdentifier },
          { id: 'advisorName', value: advisor },
        ].filter(({ value }) => value !== undefined),
        columnVisibility: {
          [columnId]: false,
          overallScore: false,
          criticalityCounts: false,
          advisorName: false,
        },
        sorting: sortBy ?? EMPTY_SORTING_STATE,
        expanded: expanded,
      },
      onExpandedChange: setExpanded,
      getRowCanExpand: () => true,
      getRowId: (row) => identifierToString(row.identifier),
      manualPagination: true,
    },
    selectNoTableState
  );

  if (isError || totalIsError || advisorsIsError) {
    return (
      <LoadError
        what='health metrics'
        error={error || totalError || advisorsError}
      />
    );
  }
  const filtersInUse =
    totalHealthMetrics.pagination.totalCount !==
    healthMetrics.pagination.totalCount;
  const matching = `, ${healthMetrics.pagination.totalCount} matching filters`;
  const advisorWasIncludedInRun = ortRun.jobs.advisor != null;
  const noResultsContent = !advisorWasIncludedInRun ? (
    <div className='text-muted-foreground text-sm'>
      No project health metrics are available because the advisor job was not
      enabled for this run.
    </div>
  ) : undefined;

  return (
    <Card className='h-fit'>
      <CardHeader>
        <CardTitle>
          Health Metrics ({totalHealthMetrics.pagination.totalCount} packages
          with metrics
          {filtersInUse && matching})
        </CardTitle>
        <CardDescription className='flex flex-col gap-2'>
          <p>
            This view shows health metrics of the open source projects behind
            the packages used as dependencies, as reported by project health
            advisors. Each value is drawn against the scale of its metric and
            rated by how critical it is. Packages whose repository could not be
            determined have no metrics.
          </p>
          <p>
            Each advisor rates the source code repository of a package as it was
            at the time of its own analysis, which is not necessarily the
            package version used in this run, so the advisors of a package can
            describe different points in time.
          </p>
        </CardDescription>
      </CardHeader>
      <CardContent>
        <DataTableCards
          table={table}
          noResultsContent={noResultsContent}
          renderSubComponent={renderSubComponent}
          clearFiltersOptions={{
            to: Route.to,
            search: {
              ...search,
              page: 1,
              pkgId: undefined,
              advisor: undefined,
            },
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
          setSortingOptions={(sortBy) => {
            return {
              to: Route.to,
              search: {
                ...search,
                sortBy: updateColumnSorting(search.sortBy, sortBy),
              },
            };
          }}
        />
      </CardContent>
    </Card>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/health-metrics/'
)({
  validateSearch: z.object({
    ...paginationSearchParameterSchema.shape,
    ...sortingSearchParameterSchema.shape,
    ...packageIdentifierSearchParameterSchema.shape,
    ...advisorSearchParameterSchema.shape,
    ...markedSearchParameterSchema.shape,
  }),
  component: HealthMetricsComponent,
  pendingComponent: LoadingIndicator,
});
