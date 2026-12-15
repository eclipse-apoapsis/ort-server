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
  queryOptions,
  useQuery,
  useSuspenseQuery,
} from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { ExpandedState } from '@tanstack/react-table';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { useMemo, useState } from 'react';
import z from 'zod';

import {
  getRunProjectLicenses,
  getRunProjects,
  type GetRunProjectLicensesData,
  type GetRunProjectsData,
  type Licenses,
  type Options,
  type PagedSearchResponseProjectProjectFilters,
  type Project,
} from '@/api';
import {
  getRepositoryRunOptions,
  getRunProjectLicensesQueryKey,
  getRunProjectsQueryKey,
} from '@/api/@tanstack/react-query.gen';
import { BreakableString } from '@/components/breakable-string';
import { DataTableCards } from '@/components/data-table-cards/data-table-cards';
import { MarkItems } from '@/components/data-table/mark-items';
import { ExcludedBadge } from '@/components/excluded-badge';
import { HelpButton } from '@/components/help/help-button';
import {
  EffectiveLicense,
  LicensesAccordion,
  SpdxExpressionBadgeGroup,
} from '@/components/licenses';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { RenderProperty } from '@/components/render-property';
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
  preparedDataRetryOptions,
  requestPreparedData,
} from '@/lib/prepared-data';
import { routePrefetchStaleTime } from '@/lib/query-client';
import { getRepositoryTypeLabel } from '@/lib/types';
import {
  declaredLicenseSearchParameterSchema,
  definitionFilePathSearchParameterSchema,
  excludedSearchParameterSchema,
  markedSearchParameterSchema,
  paginationSearchParameterSchema,
  projectIdentifierSearchParameterSchema,
  projectIdMatchTypeSearchParameterSchema,
  sortingSearchParameterSchema,
} from '@/schemas';

const defaultPageSize = 10;

const supportedSortColumns = new Set([
  'identifier',
  'declaredLicense',
  'effectiveLicense',
  'definitionFilePath',
]);

/**
 * Query options for the projects of a run. The server prepares the projects when they are requested for the first
 * time. With the `Prefer: respond-async` header, it answers with `202 Accepted` until they are ready instead of
 * keeping the request open for a long time, so the request is repeated until then.
 */
const getPreparedRunProjectsOptions = (options: Options<GetRunProjectsData>) =>
  queryOptions({
    queryKey: getRunProjectsQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunProjects({
            ...options,
            ...queryKey[0],
            headers: { Prefer: 'respond-async' },
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedSearchResponseProjectProjectFilters;
    },
    ...preparedDataRetryOptions,
  });

/**
 * Query options for the declared licenses of the projects of a run, which are prepared together with the projects.
 */
const getPreparedRunProjectLicensesOptions = (
  options: Options<GetRunProjectLicensesData>
) =>
  queryOptions({
    queryKey: getRunProjectLicensesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunProjectLicenses({
            ...options,
            ...queryKey[0],
            headers: { Prefer: 'respond-async' },
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as Licenses;
    },
    ...preparedDataRetryOptions,
  });

const columnHelper = createAppColumnHelper<Project>();

const LicenseList = ({ licenses }: { licenses: string[] }) => (
  <div className='flex flex-wrap gap-1'>
    {licenses.map((license) => (
      <SpdxExpressionBadgeGroup key={license} expression={license} />
    ))}
  </div>
);

// Component to render a single project card in the list.
const ProjectCard = ({ project }: { project: Project }) => {
  const declaredLicenses = [
    ...(project.processedDeclaredLicense.spdxExpression
      ? [project.processedDeclaredLicense.spdxExpression]
      : []),
    ...project.processedDeclaredLicense.unmappedLicenses,
  ];

  return (
    <div className='flex flex-col gap-1'>
      <div className='flex items-center justify-between'>
        <div className='font-semibold'>
          <BreakableString text={identifierToString(project.identifier)} />
        </div>
        {project.homepageUrl ? (
          <a
            href={project.homepageUrl}
            target='_blank'
            rel='noopener noreferrer'
            className='link'
          >
            {project.homepageUrl}
          </a>
        ) : (
          <div className='text-muted-foreground italic'>No homepage</div>
        )}
      </div>
      {project.definitionFilePath ? (
        <div className='flex gap-2 text-sm'>
          <div className='text-muted-foreground'>Definition File:</div>
          <div className='wrap-break-word'>{project.definitionFilePath}</div>
        </div>
      ) : (
        <div className='text-muted-foreground italic'>No definition file</div>
      )}
      {project.resolvedLicenses ? (
        <EffectiveLicense resolvedLicenses={project.resolvedLicenses} />
      ) : declaredLicenses.length > 0 ? (
        <div className='flex items-center gap-2 text-sm'>
          <div className='flex items-center gap-1'>
            <div className='font-semibold'>Declared License:</div>
            <HelpButton topic='license-findings#declared-license' />
          </div>
          <LicenseList licenses={declaredLicenses} />
        </div>
      ) : (
        <div className='text-muted-foreground italic'>No declared license</div>
      )}
      {project.excluded && (
        <div className='flex gap-2'>
          <ExcludedBadge itemName='project' />
        </div>
      )}
    </div>
  );
};

const renderSubComponent = ({
  row,
  runId,
}: {
  row: AppRow<Project>;
  runId: number;
}) => {
  const project = row.original;

  return (
    <div className='flex flex-col gap-4'>
      <RenderProperty label='Authors' value={project.authors} />
      <RenderProperty
        label='Description'
        value={project.description}
        type='textblock'
      />
      <LicensesAccordion
        runId={runId}
        identifier={project.identifier}
        declaredLicenses={[
          // Prefer the declared license that ORT resolved, which is the one the effective license is based on.
          ...[
            project.resolvedLicenses
              ? project.resolvedLicenses.declaredLicense
              : project.processedDeclaredLicense.spdxExpression,
          ].filter((license) => license != null),
          ...project.processedDeclaredLicense.unmappedLicenses,
        ]}
        resolvedLicenses={project.resolvedLicenses}
        hideConcludedLicense
      />
      <RenderProperty label='Homepage' value={project.homepageUrl} type='url' />
      <RenderProperty label='CPE' value={project.cpe} />
      <div>
        <div className='flex items-center gap-1'>
          <div className='font-semibold'>Processed Declared License</div>
          <HelpButton topic='license-findings#processed-declared-license' />
        </div>
        <div className='ml-2'>
          <div className='space-y-1'>
            <div className='flex items-center gap-1'>
              <div className='text-sm font-semibold'>SPDX expression</div>
              <HelpButton topic='license-findings#spdx-expression' />
            </div>
            {project.processedDeclaredLicense.spdxExpression ? (
              <SpdxExpressionBadgeGroup
                expression={project.processedDeclaredLicense.spdxExpression}
              />
            ) : (
              <div className='text-muted-foreground italic'>N/A</div>
            )}
          </div>
          <RenderProperty
            label='Mapped licenses'
            value={project.processedDeclaredLicense.mappedLicenses}
            type='keyvalue'
          />
          <div className='space-y-1'>
            <div className='flex items-center gap-1'>
              <div className='text-sm font-semibold'>Unmapped licenses</div>
              <HelpButton topic='license-findings#unmapped-licenses' />
            </div>
            {project.processedDeclaredLicense.unmappedLicenses.length > 0 ? (
              <LicenseList
                licenses={project.processedDeclaredLicense.unmappedLicenses}
              />
            ) : (
              <div className='text-muted-foreground italic'>N/A</div>
            )}
          </div>
        </div>
      </div>

      <div>
        <div className='font-semibold'>
          {getRepositoryTypeLabel(project.vcsProcessed.type)} Repository
        </div>
        <div className='ml-2'>
          <RenderProperty
            label='URL'
            value={project.vcsProcessed.url}
            type='url'
          />
          <RenderProperty
            label='Revision'
            value={project.vcsProcessed.revision}
          />
          <RenderProperty label='Path' value={project.vcsProcessed.path} />
        </div>
      </div>
      <RenderProperty label='Scopes' value={project.scopeNames} type='array' />
    </div>
  );
};

const ProjectsComponent = () => {
  const params = Route.useParams();
  const search = Route.useSearch();
  const navigate = Route.useNavigate();

  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : defaultPageSize;
  const projectIdentifier = search.projectId ? search.projectId : undefined;

  const definitionFilePath = search.definitionFilePath
    ? search.definitionFilePath
    : undefined;

  const declaredLicense = search.declaredLicense
    ? search.declaredLicense
    : undefined;

  const columnFilters = [];
  if (projectIdentifier) {
    columnFilters.push({ id: 'identifier', value: projectIdentifier });
  }
  if (definitionFilePath) {
    columnFilters.push({ id: 'definitionFilePath', value: definitionFilePath });
  }
  if (declaredLicense) {
    columnFilters.push({ id: 'declaredLicense', value: declaredLicense });
  }
  if (search.excluded) {
    columnFilters.push({ id: 'excluded', value: search.excluded });
  }

  // The sorting is used again after the queries below. React Compiler does
  // not memoize it on its own there, so without `useMemo` it would be a new
  // array on every render.
  const sortBy = useMemo(
    () =>
      search.sortBy?.filter((sort) => supportedSortColumns.has(sort.id)) ??
      EMPTY_SORTING_STATE,
    [search.sortBy]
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
    data: totalProjects,
    isPending: totalIsPending,
    isError: totalIsError,
    error: totalError,
  } = useQuery({
    ...getPreparedRunProjectsOptions({
      path: { runId: ortRun.id },
      query: { limit: 1 },
    }),
  });

  const {
    data: declaredLicenseOptions,
    isPending: licensesIsPending,
    isError: licensesIsError,
    error: licensesError,
  } = useQuery({
    ...getPreparedRunProjectLicensesOptions({
      path: { runId: ortRun.id },
    }),
    staleTime: routePrefetchStaleTime,
  });

  const {
    data: projects,
    isPending,
    isError,
    error,
  } = useQuery({
    ...getPreparedRunProjectsOptions({
      path: { runId: ortRun.id },
      query: {
        limit: pageSize,
        offset: pageIndex * pageSize,
        sort: convertToBackendSorting(sortBy),
        identifier: projectIdentifier,
        identifierMatchType:
          projectIdentifier && search.projectIdMatchType === 'exact'
            ? 'exact'
            : undefined,
        declaredLicense: declaredLicense?.join(','),
        definitionFilePath,
        excluded:
          search.excluded === undefined
            ? undefined
            : search.excluded === 'true',
      },
    }),
    staleTime: routePrefetchStaleTime,
  });

  const columns = columnHelper.columns([
    columnHelper.display({
      id: 'details',
      header: 'Details',
      size: ACTION_COLUMN_SIZE,
      cell: function CellComponent({ row }) {
        return row.getCanExpand() ? (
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
        ) : (
          'No info'
        );
      },
    }),
    columnHelper.display({
      id: 'card',
      cell: ({ row }) => <ProjectCard project={row.original} />,
    }),
    columnHelper.accessor(
      (project) => {
        return identifierToString(project.identifier);
      },
      {
        id: 'identifier',
        header: 'Project ID',
        meta: {
          filter: {
            filterVariant: 'text',
            setFilterValue: (value: string | undefined) => {
              // The filter also reports an unchanged value, for example on
              // blur, which must not end an exact match.
              if (value === search.projectId) return;
              navigate({
                search: {
                  ...search,
                  page: 1,
                  projectId: value,
                  projectIdMatchType: undefined,
                  marked: undefined,
                },
              });
            },
          },
        },
      }
    ),
    columnHelper.accessor('processedDeclaredLicense', {
      id: 'declaredLicense',
      header: 'Declared License',
      meta: {
        filter: {
          filterVariant: 'select',
          selectOptions: [
            ...(declaredLicenseOptions?.processedDeclaredLicenses ?? []).map(
              (license) => ({
                label: license,
                value: license,
                group: 'Processed licenses',
              })
            ),
            ...(declaredLicenseOptions?.unmappedDeclaredLicenses ?? []).map(
              (license) => ({
                label: license,
                value: license,
                group: 'Unmapped licenses',
              })
            ),
          ],
          setSelected: (licenses: string[]) => {
            navigate({
              search: {
                ...search,
                page: 1,
                declaredLicense: licenses.length === 0 ? undefined : licenses,
              },
            });
          },
          align: 'end',
        },
      },
    }),
    columnHelper.accessor(
      (project) => project.resolvedLicenses?.effectiveLicense,
      {
        id: 'effectiveLicense',
        header: 'Effective License',
        enableColumnFilter: false,
      }
    ),
    columnHelper.accessor('definitionFilePath', {
      id: 'definitionFilePath',
      header: 'Definition File',
      meta: {
        filter: {
          filterVariant: 'text',
          setFilterValue: (value: string | undefined) => {
            navigate({
              search: { ...search, page: 1, definitionFilePath: value },
            });
          },
        },
      },
    }),
    columnHelper.accessor(() => search.excluded, {
      id: 'excluded',
      header: 'Excluded',
      enableSorting: false,
      meta: {
        filter: {
          filterVariant: 'single-select',
          selectOptions: [
            { label: 'Excluded', value: 'true' },
            { label: 'Not excluded', value: 'false' },
          ],
          setSelected: (value: 'true' | 'false' | undefined) => {
            navigate({
              search: { ...search, page: 1, excluded: value },
            });
          },
        },
      },
    }),
  ]);

  const [expanded, setExpanded] = useState<ExpandedState>(
    search.marked ? { [search.marked]: true } : {}
  );

  const table = useAppTable(
    {
      data: projects?.data || [],
      columns,
      pageCount: Math.ceil((projects?.pagination.totalCount ?? 0) / pageSize),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
        columnFilters,
        columnVisibility: {
          identifier: false,
          declaredLicense: false,
          effectiveLicense: false,
          definitionFilePath: false,
          excluded: false,
        },
        sorting: sortBy,
        expanded: expanded,
      },
      onExpandedChange: setExpanded,
      getRowCanExpand: () => true,
      manualFiltering: true,
      manualPagination: true,
      manualSorting: true,
      getRowId: (row) => identifierToString(row.identifier),
    },
    selectNoTableState
  );

  if (isPending || totalIsPending || licensesIsPending) {
    return <LoadingIndicator />;
  }

  if (isError || totalIsError || licensesIsError) {
    return (
      <LoadError what='projects' error={error || totalError || licensesError} />
    );
  }

  const filtersInUse = columnFilters.length > 0;
  const matching = `, ${projects.pagination.totalCount} matching filters`;

  return (
    <Card className='h-fit'>
      <CardHeader>
        <CardTitle>
          Projects ({totalProjects.pagination.totalCount} in total
          {filtersInUse && matching})
        </CardTitle>
        <CardDescription>This view shows all projects.</CardDescription>
      </CardHeader>
      <CardContent>
        <DataTableCards
          table={table}
          renderSubComponent={({ row }) =>
            renderSubComponent({ row, runId: ortRun.id })
          }
          clearFiltersOptions={{
            to: Route.to,
            search: {
              ...search,
              page: 1,
              projectIdMatchType: undefined,
              projectId: undefined,
              definitionFilePath: undefined,
              declaredLicense: undefined,
              excluded: undefined,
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
                sortBy: updateColumnSorting(
                  search.sortBy?.filter((sort) =>
                    supportedSortColumns.has(sort.id)
                  ),
                  sortBy
                ),
              },
            };
          }}
        />
      </CardContent>
    </Card>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/projects/'
)({
  validateSearch: z.object({
    ...declaredLicenseSearchParameterSchema.shape,
    ...definitionFilePathSearchParameterSchema.shape,
    ...excludedSearchParameterSchema.shape,
    ...paginationSearchParameterSchema.shape,
    ...projectIdentifierSearchParameterSchema.shape,
    ...projectIdMatchTypeSearchParameterSchema.shape,
    ...sortingSearchParameterSchema.shape,
    ...markedSearchParameterSchema.shape,
  }),
  loader: async ({ context: { queryClient }, params }) => {
    const ortRun = await queryClient.ensureQueryData({
      ...getRepositoryRunOptions({
        path: {
          repositoryId: Number.parseInt(params.repoId),
          ortRunIndex: Number.parseInt(params.runIndex),
        },
      }),
    });

    await Promise.all([
      queryClient.prefetchQuery({
        ...getPreparedRunProjectsOptions({
          path: { runId: ortRun.id },
          query: { limit: defaultPageSize, offset: 0 },
        }),
        staleTime: routePrefetchStaleTime,
      }),
      queryClient.prefetchQuery({
        ...getPreparedRunProjectLicensesOptions({
          path: { runId: ortRun.id },
        }),
        staleTime: routePrefetchStaleTime,
      }),
    ]);
  },
  component: ProjectsComponent,
  pendingComponent: LoadingIndicator,
});
