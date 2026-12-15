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

import { queryOptions, useSuspenseQuery } from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { ExpandedState } from '@tanstack/react-table';
import { ChevronDown, ChevronUp } from 'lucide-react';
import { useState } from 'react';
import z from 'zod';

import {
  getRunPackageLicenses,
  GetRunPackageLicensesData,
  getRunPackages,
  GetRunPackagesData,
  Licenses,
  Options,
  Package,
  PagedSearchResponsePackagePackageFilters,
} from '@/api';
import {
  getRepositoryRunOptions,
  getRunPackageLicensesQueryKey,
  getRunPackagesQueryKey,
} from '@/api/@tanstack/react-query.gen';
import { BreakableString } from '@/components/breakable-string';
import { CopyToClipboard } from '@/components/copy-to-clipboard';
import { DataTableCards } from '@/components/data-table-cards/data-table-cards';
import { MarkItems } from '@/components/data-table/mark-items';
import { DependencyPaths } from '@/components/dependency-paths';
import { ExcludedBadge } from '@/components/excluded-badge';
import { HelpButton } from '@/components/help/help-button';
import {
  EffectiveLicense,
  LicensesAccordion,
  SpdxExpressionBadgeGroup,
} from '@/components/licenses';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { PackageCuration } from '@/components/package-curation';
import { RenderProperty } from '@/components/render-property';
import { TimestampWithUTC } from '@/components/timestamp-with-utc';
import {
  Accordion,
  AccordionContent,
  AccordionItem,
  AccordionTrigger,
} from '@/components/ui/accordion';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { getIssueSeverityBackgroundColor } from '@/helpers/get-status-class';
import {
  convertToBackendSorting,
  EMPTY_SORTING_STATE,
  updateColumnSorting,
} from '@/helpers/handle-multisort';
import {
  getPackageIdFilter,
  identifierToString,
} from '@/helpers/identifier-conversion';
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
import { getRepositoryTypeLabel } from '@/lib/types';
import {
  declaredLicenseSearchParameterSchema,
  excludedSearchParameterSchema,
  isDirectDependencySearchParameterSchema,
  markedSearchParameterSchema,
  packageIdentifierSearchParameterSchema,
  packageIdMatchTypeSearchParameterSchema,
  PackageIdType,
  packageIdTypeSchema,
  paginationSearchParameterSchema,
  sortingSearchParameterSchema,
} from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';

const defaultPageSize = 10;

/**
 * Query options for the packages of a run. The server prepares the packages when they are requested for the first
 * time. With the `Prefer: respond-async` header, it answers with `202 Accepted` until they are ready instead of
 * keeping the request open for a long time, so the request is repeated until then.
 */
const getPreparedRunPackagesOptions = (options: Options<GetRunPackagesData>) =>
  queryOptions({
    queryKey: getRunPackagesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunPackages({
            ...options,
            ...queryKey[0],
            headers: { Prefer: 'respond-async' },
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedSearchResponsePackagePackageFilters;
    },
    ...preparedDataRetryOptions,
  });

/**
 * Query options for the declared licenses of the packages of a run, which are prepared together with the packages.
 */
const getPreparedRunPackageLicensesOptions = (
  options: Options<GetRunPackageLicensesData>
) =>
  queryOptions({
    queryKey: getRunPackageLicensesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunPackageLicenses({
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

const columnHelper = createAppColumnHelper<Package>();

const LicenseList = ({ licenses }: { licenses: string[] }) => (
  <div className='flex flex-wrap gap-1'>
    {licenses.map((license) => (
      <SpdxExpressionBadgeGroup key={license} expression={license} />
    ))}
  </div>
);

// Component to render a single package card in the list.
const PackageCard = ({ pkg }: { pkg: Package }) => {
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);
  const id =
    packageIdType === packageIdTypeSchema.enum.PURL && pkg.purl
      ? pkg.purl
      : identifierToString(pkg.identifier);
  const declaredLicenses = [
    ...(pkg.processedDeclaredLicense.spdxExpression
      ? [pkg.processedDeclaredLicense.spdxExpression]
      : []),
    ...pkg.processedDeclaredLicense.unmappedLicenses,
  ];

  return (
    <div className='flex flex-col gap-1'>
      <div className='flex items-start justify-between gap-4'>
        <div className='min-w-0 text-left font-semibold'>
          <BreakableString text={id} />
          <CopyToClipboard copyText={id} className='h-5 px-2 align-middle' />
        </div>
        {pkg.publishedAt && (
          <TimestampWithUTC
            timestamp={pkg.publishedAt}
            label='Publishing timestamp'
            className='shrink-0 text-sm'
          />
        )}
      </div>
      <div className='flex items-start justify-between gap-4'>
        {pkg.resolvedLicenses ? (
          <EffectiveLicense resolvedLicenses={pkg.resolvedLicenses} />
        ) : declaredLicenses.length > 0 ? (
          <div className='flex min-w-0 items-center gap-2 text-sm'>
            <div className='flex shrink-0 items-center gap-1'>
              <div className='text-muted-foreground'>Declared License:</div>
              <HelpButton topic='license-findings#declared-license' />
            </div>
            <LicenseList licenses={declaredLicenses} />
          </div>
        ) : (
          <div className='text-muted-foreground italic'>
            No declared license
          </div>
        )}
        <a
          href={pkg.homepageUrl}
          target='_blank'
          rel='noopener noreferrer'
          className='link max-w-1/2 min-w-0 text-right wrap-break-word'
        >
          {pkg.homepageUrl}
        </a>
      </div>

      <div className='flex gap-2'>
        {pkg.excluded && <ExcludedBadge itemName='package' />}
        {pkg.curations.length > 0 && (
          <Tooltip>
            <TooltipTrigger>
              <Badge
                variant='small'
                className={`${getIssueSeverityBackgroundColor('HINT')}`}
              >
                CURATED
              </Badge>
            </TooltipTrigger>
            <TooltipContent>
              This package has {pkg.curations.length} metadata curation
              {pkg.curations.length > 1 ? 's' : ''}.
            </TooltipContent>
          </Tooltip>
        )}
        {pkg.isMetadataOnly && (
          <div>
            <Tooltip>
              <TooltipTrigger>
                <Badge
                  variant='small'
                  className={`${getIssueSeverityBackgroundColor('HINT')}`}
                >
                  METADATA ONLY
                </Badge>
              </TooltipTrigger>
              <TooltipContent>
                This is a metadata-only package that has no source code
                associated to it.
              </TooltipContent>
            </Tooltip>
          </div>
        )}
        {pkg.isModified && (
          <div>
            <Tooltip>
              <TooltipTrigger>
                <Badge
                  variant='small'
                  className={`${getIssueSeverityBackgroundColor('WARNING')}`}
                >
                  MODIFIED
                </Badge>
              </TooltipTrigger>
              <TooltipContent>
                The package has been modified compared to the original package,
                e.g. in case of a fork of an upstream Open Source project.
              </TooltipContent>
            </Tooltip>
          </div>
        )}
      </div>
    </div>
  );
};

// Component to ender the expanded subrow of a package card, showing additional details.
const renderSubComponent = ({
  row,
  packageIdType,
  runId,
  params,
}: {
  row: AppRow<Package>;
  packageIdType?: PackageIdType;
  runId: number;
  params: ReturnType<typeof Route.useParams>;
}) => {
  const pkg = row.original;
  const hasCurations = pkg.curations.length > 0;

  // The card title shows one of the package identifiers, depending on the user
  // preference, so show the other one here.
  const showsPurlInTitle =
    packageIdType === packageIdTypeSchema.enum.PURL && !!pkg.purl;
  const alternativeIdLabel = showsPurlInTitle ? 'ORT ID' : 'PURL';
  const alternativeId = showsPurlInTitle
    ? identifierToString(pkg.identifier)
    : pkg.purl;

  return (
    <div className='flex flex-col gap-4'>
      {alternativeId && (
        <div className='flex gap-2'>
          <div className='flex shrink-0 items-center gap-1'>
            <div className='font-semibold'>{alternativeIdLabel}:</div>
            <HelpButton topic='packages#package-id' />
          </div>
          <div className='min-w-0'>
            <BreakableString text={alternativeId} />
            <CopyToClipboard
              copyText={alternativeId}
              className='h-5 px-2 align-middle'
            />
          </div>
        </div>
      )}
      <RenderProperty label='Authors' value={pkg.authors} />
      <RenderProperty
        label='Description'
        value={pkg.description}
        type='textblock'
      />
      <LicensesAccordion
        runId={runId}
        identifier={pkg.identifier}
        declaredLicenses={[
          // Prefer the declared license that ORT resolved, which is the one the effective license is based on.
          ...[
            pkg.resolvedLicenses
              ? pkg.resolvedLicenses.declaredLicense
              : pkg.processedDeclaredLicense.spdxExpression,
          ].filter((license) => license != null),
          ...pkg.processedDeclaredLicense.unmappedLicenses,
        ]}
        resolvedLicenses={pkg.resolvedLicenses}
      />
      <RenderProperty label='CPE' value={pkg.cpe} />
      <RenderProperty
        label='Source Code Origins'
        value={pkg.sourceCodeOrigins}
      />
      {pkg.vcsProcessed.type ||
      pkg.vcsProcessed.url ||
      pkg.vcsProcessed.revision ||
      pkg.vcsProcessed.path ? (
        <div>
          <div className='flex items-center gap-1'>
            <div className='font-semibold'>
              {getRepositoryTypeLabel(pkg.vcsProcessed.type)} Repository
            </div>
            <HelpButton topic='packages#repository' />
          </div>
          <div className='ml-2'>
            <RenderProperty
              label='URL'
              value={pkg.vcsProcessed.url}
              type='url'
            />
            <RenderProperty
              label='Revision'
              value={pkg.vcsProcessed.revision}
            />
            <RenderProperty label='Path' value={pkg.vcsProcessed.path} />
          </div>
        </div>
      ) : (
        <RenderProperty label='Repository' value={null} />
      )}
      {pkg.binaryArtifact.url ||
      pkg.binaryArtifact.hashValue ||
      pkg.binaryArtifact.hashAlgorithm ? (
        <div>
          <div className='flex items-center gap-1'>
            <div className='font-semibold'>Binary Artifact</div>
            <HelpButton topic='packages#binary-artifact' />
          </div>
          <div className='ml-2'>
            <RenderProperty
              label='URL'
              value={pkg.binaryArtifact.url}
              type='url'
            />
            <RenderProperty
              label='Hash Value'
              value={pkg.binaryArtifact.hashValue}
            />
            <RenderProperty
              label='Hash Algorithm'
              value={pkg.binaryArtifact.hashAlgorithm}
            />
          </div>
        </div>
      ) : (
        <RenderProperty label='Binary Artifact' value={null} />
      )}
      {pkg.isMetadataOnly ? null : pkg.sourceArtifact.url ||
        pkg.sourceArtifact.hashValue ||
        pkg.sourceArtifact.hashAlgorithm ? (
        <div>
          <div className='flex items-center gap-1'>
            <div className='font-semibold'>Source Artifact</div>
            <HelpButton topic='packages#source-artifact' />
          </div>
          <div className='ml-2'>
            <RenderProperty
              label='URL'
              value={pkg.sourceArtifact.url}
              type='url'
            />
            <RenderProperty
              label='Hash Value'
              value={pkg.sourceArtifact.hashValue}
            />
            <RenderProperty
              label='Hash Algorithm'
              value={pkg.sourceArtifact.hashAlgorithm}
            />
          </div>
        </div>
      ) : (
        <RenderProperty label='Source Artifact' value={null} />
      )}
      {pkg.shortestDependencyPaths.length > 0 && (
        <div>
          <div className='flex items-center gap-1'>
            <div className='font-semibold'>Shortest Dependency Paths</div>
            <HelpButton topic='packages#shortest-dependency-paths' />
          </div>
          <DependencyPaths
            pkg={pkg}
            pkgIdType={packageIdType}
            params={params}
            className='flex flex-col gap-2'
          />
        </div>
      )}
      <RenderProperty label='Labels' value={pkg.labels} type='keyvalue' />
      {hasCurations && (
        <Accordion type='multiple' className='w-full'>
          <AccordionItem value='curations'>
            <AccordionTrigger>
              Curations ({pkg.curations.length})
            </AccordionTrigger>
            <AccordionContent>
              <div className='mb-4 flex items-center gap-1'>
                <div>
                  Curations are shown from highest to lowest priority, where
                  higher-priority values take precedence over lower-priority
                  values.
                </div>
                <HelpButton topic='packages#curations' />
              </div>
              {pkg.curations.map((curation, idx) => (
                <div key={idx} className=''>
                  <PackageCuration curation={curation} />
                </div>
              ))}
            </AccordionContent>
          </AccordionItem>
        </Accordion>
      )}
    </div>
  );
};

const PackagesComponent = () => {
  const params = Route.useParams();
  const search = Route.useSearch();
  const navigate = Route.useNavigate();
  const pageIndex = search.page ? search.page - 1 : 0;
  const pageSize = search.pageSize ? search.pageSize : defaultPageSize;
  const packageId = search.pkgId;
  const declaredLicense = search.declaredLicense;
  const isDirectDependency =
    search.isDirectDependency === undefined
      ? undefined
      : search.isDirectDependency === 'true';
  const excluded =
    search.excluded === undefined ? undefined : search.excluded === 'true';
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);
  const packageIdFilterType = search.pkgIdType ?? packageIdType;
  const exactIdentifierMatch =
    !!packageId &&
    search.pkgIdMatchType === 'exact' &&
    packageIdFilterType === packageIdTypeSchema.enum.ORT_ID;

  const { data: ortRun } = useSuspenseQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    }),
  });

  const { data: totalPackages } = useSuspenseQuery({
    ...getPreparedRunPackagesOptions({
      path: { runId: ortRun.id },
      query: { limit: 1 },
    }),
  });

  const { data: declaredLicensesOptions } = useSuspenseQuery({
    ...getPreparedRunPackageLicensesOptions({
      path: { runId: ortRun.id },
    }),
  });

  const {
    data: packages,
    isError,
    error,
  } = useSuspenseQuery({
    ...getPreparedRunPackagesOptions({
      path: {
        runId: ortRun.id,
      },
      query: {
        limit: pageSize,
        offset: pageIndex * pageSize,
        sort: convertToBackendSorting(search.sortBy),
        ...getPackageIdFilter(packageId, packageIdFilterType),
        identifierMatchType: exactIdentifierMatch ? 'exact' : undefined,
        declaredLicense: declaredLicense?.join(','),
        isDirectDependency,
        excluded,
      },
    }),
  });

  // A link finds its package by ORT ID. Show the PURL of the found package in
  // the filter instead if the user has chosen to see PURLs.
  const shownPackageId =
    exactIdentifierMatch && packageIdType === packageIdTypeSchema.enum.PURL
      ? packages.data[0]?.purl || packageId
      : packageId;

  const columns = columnHelper.columns([
    // Leftmost action column.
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
              onClick={row.getToggleExpandedHandler()}
              style={{ cursor: 'pointer' }}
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
    // Main column that presents all data.
    columnHelper.display({
      id: 'card',
      cell: ({ row }) => <PackageCard pkg={row.original} />,
    }),
    // All (hidden) columns that are used for filtering/sorting the main column.
    // They don't render any data, but need to retain their accessor logic, and
    // any special sorting and filtering logic.
    columnHelper.accessor(() => search.isDirectDependency, {
      id: 'isDirectDependency',
      header: 'Dependency Type',
      enableSorting: false,
      meta: {
        filter: {
          filterVariant: 'single-select',
          selectOptions: [
            { label: 'Direct', value: 'true' },
            { label: 'Transitive', value: 'false' },
          ],
          setSelected: (value: 'true' | 'false' | undefined) => {
            navigate({
              search: {
                ...search,
                page: 1,
                isDirectDependency: value,
              },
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
              search: {
                ...search,
                page: 1,
                excluded: value,
              },
            });
          },
        },
      },
    }),
    columnHelper.accessor(
      (pkg) => {
        if (packageIdType === packageIdTypeSchema.enum.ORT_ID) {
          return identifierToString(pkg.identifier);
        } else {
          return pkg.purl;
        }
      },
      {
        id: `${packageIdType === packageIdTypeSchema.enum.ORT_ID ? 'identifier' : 'purl'}`,
        header: 'Package ID',
        meta: {
          filter: {
            filterVariant: 'text',
            setFilterValue: (value: string | undefined) => {
              // The filter also reports an unchanged value, for example on
              // blur, which must not end an exact match.
              if (value === shownPackageId) return;
              navigate({
                search: {
                  ...search,
                  page: 1,
                  pkgId: value,
                  pkgIdType: packageIdType,
                  pkgIdMatchType: undefined,
                  marked: undefined,
                },
              });
            },
          },
        },
      }
    ),
    columnHelper.accessor(
      (row) => {
        return row.processedDeclaredLicense.spdxExpression;
      },
      {
        id: 'processedDeclaredLicense',
        header: 'Declared License',
        meta: {
          filter: {
            filterVariant: 'select',
            align: 'end',
            selectOptions: [
              ...declaredLicensesOptions.processedDeclaredLicenses.map(
                (license) => ({
                  label: license,
                  value: license,
                  group: 'Processed licenses',
                })
              ),
              ...(declaredLicensesOptions.unmappedDeclaredLicenses ?? []).map(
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
          },
        },
      }
    ),
    columnHelper.accessor((pkg) => pkg.resolvedLicenses?.effectiveLicense, {
      id: 'effectiveLicense',
      header: 'Effective License',
      enableColumnFilter: false,
    }),
    columnHelper.accessor((pkg) => pkg.publishedAt, {
      id: 'publishedAt',
      header: 'Published',
      enableColumnFilter: false,
    }),
  ]);

  const columnId =
    packageIdType === packageIdTypeSchema.enum.ORT_ID ? 'identifier' : 'purl';

  const [expanded, setExpanded] = useState<ExpandedState>(
    search.marked ? { [search.marked]: true } : {}
  );
  // A link to another package on this page, such as one in a dependency path,
  // keeps the page mounted, so open the newly marked row here.
  const [openedMarked, setOpenedMarked] = useState(search.marked);
  if (search.marked !== openedMarked) {
    setOpenedMarked(search.marked);
    if (search.marked && expanded !== true) {
      setExpanded({ ...expanded, [search.marked]: true });
    }
  }

  const table = useAppTable(
    {
      data: packages.data,
      columns,
      pageCount: Math.ceil(packages.pagination.totalCount / pageSize),
      state: {
        pagination: {
          pageIndex,
          pageSize,
        },
        sorting: search.sortBy ?? EMPTY_SORTING_STATE,
        expanded: expanded,
        columnFilters: [
          { id: 'isDirectDependency', value: search.isDirectDependency },
          { id: 'excluded', value: search.excluded },
          { id: columnId, value: shownPackageId },
          { id: 'processedDeclaredLicense', value: declaredLicense },
        ],
        // Always hide the columns that are used for filtering/sorting only.
        columnVisibility: {
          isDirectDependency: false,
          excluded: false,
          [columnId]: false,
          processedDeclaredLicense: false,
          effectiveLicense: false,
          publishedAt: false,
        },
      },
      onExpandedChange: setExpanded,
      getRowCanExpand: () => true,
      manualPagination: true,
      getRowId: (row) => identifierToString(row.identifier),
    },
    selectNoTableState
  );

  if (isError) {
    return <LoadError what='packages' error={error} />;
  }
  const filtersInUse =
    totalPackages.pagination.totalCount !== packages.pagination.totalCount;
  const matching = `, ${packages.pagination.totalCount} matching filters`;

  return (
    <Card className='h-fit'>
      <CardHeader>
        <div className='flex items-center gap-1'>
          <CardTitle>
            Packages ({totalPackages.pagination.totalCount} in total
            {filtersInUse && matching})
          </CardTitle>
          <HelpButton topic='packages' />
        </div>
        <CardDescription>
          This view shows the flat set of de-duplicated packages discovered for
          all projects.
        </CardDescription>
      </CardHeader>
      <CardContent>
        <DataTableCards
          table={table}
          renderSubComponent={({ row }) =>
            renderSubComponent({
              row,
              packageIdType,
              runId: ortRun.id,
              params,
            })
          }
          clearFiltersOptions={{
            to: Route.to,
            search: {
              ...search,
              page: 1,
              isDirectDependency: undefined,
              excluded: undefined,
              pkgId: undefined,
              pkgIdType: undefined,
              pkgIdMatchType: undefined,
              declaredLicense: undefined,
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
                page: 1,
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
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/packages/'
)({
  validateSearch: z.object({
    ...paginationSearchParameterSchema.shape,
    ...sortingSearchParameterSchema.shape,
    ...packageIdentifierSearchParameterSchema.shape,
    ...packageIdMatchTypeSearchParameterSchema.shape,
    ...declaredLicenseSearchParameterSchema.shape,
    ...isDirectDependencySearchParameterSchema.shape,
    ...excludedSearchParameterSchema.shape,
    ...markedSearchParameterSchema.shape,
  }),
  component: PackagesComponent,
  pendingComponent: LoadingIndicator,
});
