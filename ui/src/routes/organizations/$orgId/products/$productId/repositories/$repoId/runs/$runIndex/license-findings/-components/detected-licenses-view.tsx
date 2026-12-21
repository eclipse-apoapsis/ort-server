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

import { useQuery, useSuspenseQuery } from '@tanstack/react-query';
import {
  Link,
  useNavigate,
  useParams,
  useSearch,
} from '@tanstack/react-router';
import { Info, ShieldAlert } from 'lucide-react';
import type { ReactNode } from 'react';

import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { DataTablePagination } from '@/components/data-table/data-table-pagination';
import { HelpButton } from '@/components/help/help-button';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import { Alert, AlertDescription, AlertTitle } from '@/components/ui/alert';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Card,
  CardContent,
  CardDescription,
  CardHeader,
  CardTitle,
} from '@/components/ui/card';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { TooltipProvider } from '@/components/ui/tooltip';
import { identifierToString } from '@/helpers/identifier-conversion';
import { isRunFinished } from '@/helpers/job-helpers';
import { cn } from '@/lib/utils';
import type { DetectedLicensesSearchParameters } from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import {
  DetectedLicensesFilters,
  type Selection,
} from './detected-licenses-filters';
import { DetectedLicensesPresets } from './detected-licenses-presets';
import {
  getPreparedCopyrightFindingsOptions,
  getPreparedExpressionSummariesOptions,
  getPreparedLicenseFindingsOptions,
  getPreparedLicenseSummariesOptions,
  getPreparedPackageSummariesOptions,
} from './detected-licenses-queries';
import { DetectedLicensesSelection } from './detected-licenses-selection';
import {
  DEFAULT_PAGE_SIZE,
  DEFAULT_TAB,
  getCopyrightFindingFilters,
  getDisplayId,
  getFindingsSortParameter,
  getLicenseFindingFilters,
  getPaging,
  getSorting,
  getSortParameter,
  type DetectedLicensesTab,
} from './detected-licenses-state';
import {
  CopyrightTable,
  ExpressionTable,
  FindingsTable,
  LicenseTable,
  PackageTable,
  type Sorting,
} from './detected-licenses-tables';
import { useDetectedLicensesInfo } from './use-detected-licenses-info';

type SelectionKey = Selection['key'];

const routePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/';

/** The query parameters to only read how many entries a list has. */
const COUNT_ONLY = { limit: 1 };

// The id of the card of the findings, which the selection panel scrolls to.
const FINDINGS_ID = 'detected-license-findings';

/** The selection that the panel shows on each tab. */
const PANEL_KEYS: Record<DetectedLicensesTab, SelectionKey | undefined> = {
  license: 'license',
  expression: 'expression',
  package: 'pkg',
  copyright: undefined,
};

const TABS: { value: DetectedLicensesTab; label: string }[] = [
  { value: 'license', label: 'Licenses' },
  { value: 'expression', label: 'Expressions' },
  { value: 'package', label: 'Packages' },
  { value: 'copyright', label: 'Copyrights' },
];

/** Show the `children` once the data of a query is there, and the state of the query until then. */
const QueryState = ({
  query,
  what,
  children,
}: {
  query: { isPending: boolean; isError: boolean; error: unknown };
  what: string;
  children: ReactNode;
}) =>
  query.isPending ? (
    <LoadingIndicator />
  ) : query.isError ? (
    <LoadError what={what} error={query.error} />
  ) : (
    <>{children}</>
  );

export const DetectedLicensesView = () => {
  const params = useParams({ from: routePath });
  const search: DetectedLicensesSearchParameters = useSearch({
    from: routePath,
  });
  const navigate = useNavigate({ from: routePath });

  const { data: ortRun } = useSuspenseQuery({
    ...getRepositoryRunOptions({
      path: {
        repositoryId: Number.parseInt(params.repoId),
        ortRunIndex: Number.parseInt(params.runIndex),
      },
    }),
  });
  const path = { runId: ortRun.id };

  const infoQuery = useDetectedLicensesInfo(
    ortRun.id,
    isRunFinished(ortRun.status)
  );
  const state = infoQuery.data?.state;
  const available = state === 'RESOLVED' || state === 'CONFIGURED';
  const configured = state === 'CONFIGURED';
  const scanners = infoQuery.data?.scanners ?? [];

  const packageIdType = useUserSettingsStore((state) => state.packageIdType);

  const tab = search.tab ?? DEFAULT_TAB;
  const pageSize = search.pageSize ?? DEFAULT_PAGE_SIZE;
  const findingsPageSize = search.findingsPageSize ?? DEFAULT_PAGE_SIZE;

  const licenseFilters = getLicenseFindingFilters(search, configured);
  const copyrightFilters = getCopyrightFindingFilters(search, configured);
  const tableQuery = {
    ...getPaging(search.page, pageSize),
    sort: getSortParameter(tab, search, packageIdType),
  };
  const queryFor = <T extends object>(
    queryTab: DetectedLicensesTab,
    filters: T
  ) => ({
    path,
    query: {
      ...filters,
      ...(queryTab === tab ? tableQuery : COUNT_ONLY),
      // The search only narrows the table of the open tab.
      ...(queryTab === tab ? { search: search.search } : {}),
    },
  });

  // Each list is always requested for the count on its tab, but only the one of the open tab with its entries.
  const licensesQuery = useQuery({
    ...getPreparedLicenseSummariesOptions(queryFor('license', licenseFilters)),
    enabled: available,
  });
  const expressionsQuery = useQuery({
    ...getPreparedExpressionSummariesOptions(
      queryFor('expression', licenseFilters)
    ),
    enabled: available,
  });
  const packagesQuery = useQuery({
    ...getPreparedPackageSummariesOptions(queryFor('package', licenseFilters)),
    enabled: available,
  });
  const copyrightsQuery = useQuery({
    ...getPreparedCopyrightFindingsOptions(
      queryFor('copyright', copyrightFilters)
    ),
    enabled: available,
  });
  const findingsQuery = useQuery({
    ...getPreparedLicenseFindingsOptions({
      path,
      query: {
        ...licenseFilters,
        ...getPaging(search.findingsPage, findingsPageSize),
        sort: getFindingsSortParameter(packageIdType),
      },
    }),
    enabled: available && tab !== 'copyright',
  });

  const queries = {
    license: licensesQuery,
    expression: expressionsQuery,
    package: packagesQuery,
    copyright: copyrightsQuery,
  };

  /** Change the search parameters. This shows the first pages again, as the lists change. */
  const update = (patch: DetectedLicensesSearchParameters) =>
    navigate({
      search: (prev: DetectedLicensesSearchParameters) => ({
        ...prev,
        // Each tab is searched by its own names.
        ...(patch.tab !== undefined && patch.tab !== (prev.tab ?? DEFAULT_TAB)
          ? { search: undefined }
          : {}),
        page: undefined,
        findingsPage: undefined,
        // The rule violation is only named while its license and package stay selected.
        ...(('license' in patch && patch.license !== prev.license) ||
        ('pkg' in patch && patch.pkg !== prev.pkg)
          ? { violatedRule: undefined }
          : {}),
        ...patch,
      }),
      replace: true,
      resetScroll: false,
    });

  const toggle = (key: SelectionKey, value: string) =>
    update({ [key]: search[key] === value ? undefined : value });

  // The copyrights can only be filtered by license or expression once the configuration of the run is applied.
  const showCopyrights = (key: SelectionKey) =>
    key === 'pkg' || configured
      ? (value: string) =>
          update({ tab: 'copyright', [key]: value, sortBy: undefined })
      : undefined;

  const sortProps = {
    sorting: getSorting(tab, search),
    onSort: (sorting: Sorting) => update({ sortBy: [sorting] }),
  };

  // The package is selected by its ORT identifier, so if package URLs are shown, the one of the selected package is
  // taken from the entries that are shown for it.
  const selectedPackage = [
    ...(packagesQuery.data?.data ?? []),
    ...(findingsQuery.data?.data ?? []),
    ...(copyrightsQuery.data?.data ?? []),
  ].find((subject) => identifierToString(subject.identifier) === search.pkg);

  const selections: Selection[] = (
    [
      ['license', 'License', search.license],
      ['expression', 'Expression', search.expression],
      [
        'pkg',
        'Package',
        selectedPackage
          ? getDisplayId(selectedPackage, packageIdType)
          : search.pkg,
      ],
    ] as const
  ).flatMap(([key, label, value]) =>
    // Without the configuration of the run, the copyrights cannot be filtered by license or expression.
    search[key] && (key === 'pkg' || configured || tab !== 'copyright')
      ? [{ key, label: `${label}: ${value}` }]
      : []
  );

  // The panel shows the selection of the open tab, if there is one.
  const panelKey = PANEL_KEYS[tab];
  const panelValue = panelKey && search[panelKey];
  const panelLabel =
    panelKey === 'pkg' && selectedPackage
      ? getDisplayId(selectedPackage, packageIdType)
      : panelValue;
  const panelCopyrights =
    panelKey && panelValue ? showCopyrights(panelKey) : undefined;

  if (infoQuery.isPending) return <LoadingIndicator />;
  if (infoQuery.isError) {
    return <LoadError what='detected licenses' error={infoQuery.error} />;
  }

  if (!available) {
    return (
      <Card>
        <CardHeader>
          <CardTitle>Detected Licenses</CardTitle>
        </CardHeader>
        <CardContent>
          <Alert>
            <Info className='size-4' />
            <AlertTitle>No detected licenses available</AlertTitle>
            <AlertDescription>
              The detected licenses are available once the scanner has finished.
              They are not available for runs without a scanner job, and for
              runs that were scanned with ORT Server 0.110.0 or older. Rerun
              this run to see its detected licenses.
            </AlertDescription>
          </Alert>
        </CardContent>
      </Card>
    );
  }

  const tableTotal = queries[tab].data?.pagination.totalCount ?? 0;
  const findingsTotal = findingsQuery.data?.pagination.totalCount ?? 0;

  return (
    <TooltipProvider delayDuration={200}>
      <div className='flex flex-col gap-4'>
        {!configured && (
          <Alert>
            <Info className='size-4' />
            <AlertTitle>The configuration was not applied</AlertTitle>
            <AlertDescription>
              Neither the evaluator nor the reporter has finished, so the
              findings are shown as the scanner assigned them to packages and
              projects. License finding curations, path excludes, license
              choices, license categories, and the status of copyrights are
              missing.
            </AlertDescription>
          </Alert>
        )}

        <Card>
          <CardHeader>
            <CardTitle className='flex items-center gap-1'>
              Detected Licenses
              <HelpButton topic='license-findings#detected-license' />
            </CardTitle>
            <CardDescription>
              The license and copyright findings of the scanner, as ORT assigns
              them to the packages and projects of this run.
            </CardDescription>
          </CardHeader>
          <CardContent className='flex flex-col gap-4'>
            <DetectedLicensesPresets
              runId={ortRun.id}
              search={search}
              configured={configured}
              categories={infoQuery.data.categories.map((c) => c.name)}
            />

            {search.violatedRule && search.license && search.pkg && (
              <Alert>
                <ShieldAlert className='size-4' />
                <AlertDescription className='flex flex-wrap items-center justify-between gap-x-4 gap-y-2'>
                  <span>
                    Showing where{' '}
                    <span className='text-foreground font-mono font-medium'>
                      {search.license}
                    </span>{' '}
                    was detected in{' '}
                    <span className='text-foreground font-mono font-medium break-all'>
                      {search.pkg}
                    </span>
                    , which violates the rule{' '}
                    <span className='text-foreground font-mono font-medium break-all'>
                      {search.violatedRule}
                    </span>
                    .
                  </span>
                  <span className='flex gap-2'>
                    <Button variant='outline' size='sm' asChild>
                      <Link
                        to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/rule-violations'
                        params={params}
                      >
                        Back to rule violations
                      </Link>
                    </Button>
                    <Button
                      variant='ghost'
                      size='sm'
                      onClick={() =>
                        update({
                          violatedRule: undefined,
                          license: undefined,
                          pkg: undefined,
                          showExcluded: undefined,
                        })
                      }
                    >
                      Clear
                    </Button>
                  </span>
                </AlertDescription>
              </Alert>
            )}

            {/* The tabs contain the filters and the table, so that the table is the panel of the selected tab. */}
            <Tabs
              className='gap-4'
              value={tab}
              onValueChange={(value) =>
                update({ tab: value as DetectedLicensesTab, sortBy: undefined })
              }
            >
              <TabsList>
                {TABS.map(({ value, label }) => {
                  const count = queries[value].data?.pagination.totalCount;

                  return (
                    <TabsTrigger key={value} value={value}>
                      {label}
                      {count !== undefined && (
                        <Badge variant='secondary' className='ml-1'>
                          {count}
                        </Badge>
                      )}
                    </TabsTrigger>
                  );
                })}
              </TabsList>

              <DetectedLicensesFilters
                search={search}
                tab={tab}
                configured={configured}
                scanners={scanners}
                categories={infoQuery.data.categories}
                selections={selections}
                update={update}
              />

              <TabsContent
                value={tab}
                className={cn(
                  'gap-4',
                  panelKey && panelValue
                    ? 'flex flex-col xl:grid xl:grid-cols-[minmax(0,1fr)_22rem]'
                    : 'flex flex-col'
                )}
              >
                <div className='flex min-w-0 flex-col gap-4'>
                  <QueryState query={queries[tab]} what='detected licenses'>
                    {tab === 'license' && (
                      <LicenseTable
                        rows={licensesQuery.data?.data ?? []}
                        categories={
                          configured ? infoQuery.data.categories : undefined
                        }
                        selected={search.license}
                        onSelect={(license) => toggle('license', license)}
                        onShowCopyrights={showCopyrights('license')}
                        {...sortProps}
                      />
                    )}
                    {tab === 'expression' && (
                      <ExpressionTable
                        rows={expressionsQuery.data?.data ?? []}
                        selected={search.expression}
                        onSelect={(expression) =>
                          toggle('expression', expression)
                        }
                        onShowCopyrights={showCopyrights('expression')}
                        {...sortProps}
                      />
                    )}
                    {tab === 'package' && (
                      <PackageTable
                        rows={packagesQuery.data?.data ?? []}
                        selected={search.pkg}
                        onSelect={(pkg) => toggle('pkg', pkg)}
                        onShowCopyrights={showCopyrights('pkg')!}
                        packageIdType={packageIdType}
                        {...sortProps}
                      />
                    )}
                    {tab === 'copyright' && (
                      <CopyrightTable
                        findings={copyrightsQuery.data?.data ?? []}
                        onSelectPackage={(pkg) => update({ pkg })}
                        packageIdType={packageIdType}
                        {...sortProps}
                      />
                    )}
                    <DataTablePagination
                      currentPage={search.page ?? 1}
                      totalPages={Math.max(1, Math.ceil(tableTotal / pageSize))}
                      pageSize={pageSize}
                      setCurrentPageOptions={(page) => ({
                        to: '.',
                        search: { ...search, page },
                        resetScroll: false,
                      })}
                      setPageSizeOptions={(size) => ({
                        to: '.',
                        search: { ...search, page: 1, pageSize: size },
                        resetScroll: false,
                      })}
                    />
                  </QueryState>
                </div>
                {panelKey && panelValue && panelLabel && (
                  <DetectedLicensesSelection
                    key={`${panelKey}:${panelValue}`}
                    selection={panelKey}
                    value={panelLabel}
                    runId={ortRun.id}
                    filters={licenseFilters}
                    findingsTotal={findingsQuery.data?.pagination.totalCount}
                    categories={
                      configured
                        ? licensesQuery.data?.data.find(
                            (row) => row.license === panelValue
                          )?.categories
                        : undefined
                    }
                    allCategories={
                      configured ? infoQuery.data.categories : undefined
                    }
                    packageIdType={packageIdType}
                    isSelected={(key, value) => search[key] === value}
                    onSelect={toggle}
                    onClose={() => update({ [panelKey]: undefined })}
                    onShowFindings={() =>
                      document
                        .getElementById(FINDINGS_ID)
                        ?.scrollIntoView({ block: 'start' })
                    }
                    onShowCopyrights={
                      panelCopyrights && (() => panelCopyrights(panelValue))
                    }
                  />
                )}
              </TabsContent>
            </Tabs>
          </CardContent>
        </Card>

        {tab !== 'copyright' && (
          // The margin keeps the heading clear of the sticky header when the card is scrolled to.
          <Card id={FINDINGS_ID} className='scroll-mt-16'>
            <CardHeader>
              <CardTitle>
                Findings
                {findingsQuery.data && ` (${findingsTotal})`}
              </CardTitle>
              <CardDescription>
                All license findings that match the filters and the selected
                rows.
              </CardDescription>
            </CardHeader>
            <CardContent>
              <QueryState query={findingsQuery} what='license findings'>
                <FindingsTable
                  findings={findingsQuery.data?.data ?? []}
                  onSelectPackage={(pkg) => update({ pkg })}
                  packageIdType={packageIdType}
                />
                <DataTablePagination
                  currentPage={search.findingsPage ?? 1}
                  totalPages={Math.max(
                    1,
                    Math.ceil(findingsTotal / findingsPageSize)
                  )}
                  pageSize={findingsPageSize}
                  setCurrentPageOptions={(findingsPage) => ({
                    to: '.',
                    search: { ...search, findingsPage },
                    resetScroll: false,
                  })}
                  setPageSizeOptions={(size) => ({
                    to: '.',
                    search: {
                      ...search,
                      findingsPage: 1,
                      findingsPageSize: size,
                    },
                    resetScroll: false,
                  })}
                />
              </QueryState>
            </CardContent>
          </Card>
        )}
      </div>
    </TooltipProvider>
  );
};
