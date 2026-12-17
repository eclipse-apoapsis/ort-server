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
import { useNavigate, useParams, useSearch } from '@tanstack/react-router';
import { Info, X } from 'lucide-react';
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
import { Checkbox } from '@/components/ui/checkbox';
import { Label } from '@/components/ui/label';
import { Switch } from '@/components/ui/switch';
import { Tabs, TabsContent, TabsList, TabsTrigger } from '@/components/ui/tabs';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import { TooltipProvider } from '@/components/ui/tooltip';
import { identifierToString } from '@/helpers/identifier-conversion';
import { isRunFinished } from '@/helpers/job-helpers';
import { cn } from '@/lib/utils';
import type { DetectedLicensesSearchParameters } from '@/schemas';
import { useUserSettingsStore } from '@/store/user-settings.store';
import {
  getPreparedCopyrightFindingsOptions,
  getPreparedExpressionSummariesOptions,
  getPreparedLicenseFindingsOptions,
  getPreparedLicenseSummariesOptions,
  getPreparedPackageSummariesOptions,
} from './detected-licenses-queries';
import {
  COPYRIGHT_FINDING_STATUSES,
  copyrightFindingStatusLabels,
  DEFAULT_PAGE_SIZE,
  DEFAULT_TAB,
  getCopyrightFindingFilters,
  getCopyrightFindingStatuses,
  getDisplayId,
  getFindingsSortParameter,
  getLicenseFindingFilters,
  getLicenseFindingStatuses,
  getPaging,
  getSorting,
  getSortParameter,
  LICENSE_FINDING_STATUSES,
  licenseFindingStatusLabels,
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

const routePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/';

/** The query parameters to only read how many entries a list has. */
const COUNT_ONLY = { limit: 1 };

// The value of the scanner filter for the findings of all scanners, which cannot be the name of a scanner.
const ALL_SCANNERS = '*';

const TABS: { value: DetectedLicensesTab; label: string }[] = [
  { value: 'license', label: 'By license' },
  { value: 'expression', label: 'By expression' },
  { value: 'package', label: 'By package' },
  { value: 'copyright', label: 'Copyrights' },
];

const toggleValue = <T,>(list: T[], value: T, checked: boolean) =>
  checked ? [...list, value] : list.filter((v) => v !== value);

/** The checkboxes to select the statuses of the findings. The last selected status cannot be removed. */
const StatusFilter = <T extends string>({
  statuses,
  labels,
  selected,
  disabled,
  onChange,
}: {
  statuses: T[];
  labels: Record<T, string>;
  selected: T[];
  disabled: boolean;
  onChange: (selected: T[]) => void;
}) => (
  <div className='flex flex-wrap items-center gap-3'>
    <span className='text-muted-foreground'>Status:</span>
    {statuses.map((status) => {
      const checked = selected.includes(status);

      return (
        <Label key={status} className='font-normal'>
          <Checkbox
            checked={checked}
            disabled={disabled || (checked && selected.length === 1)}
            onCheckedChange={(value) =>
              onChange(toggleValue(selected, status, value === true))
            }
          />
          {labels[status]}
        </Label>
      );
    })}
  </div>
);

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
  const licenseStatuses = getLicenseFindingStatuses(search);
  const copyrightStatuses = getCopyrightFindingStatuses(search);
  const categories = search.categories ?? [];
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
    query: { ...filters, ...(queryTab === tab ? tableQuery : COUNT_ONLY) },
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
        page: undefined,
        findingsPage: undefined,
        ...patch,
      }),
      replace: true,
      resetScroll: false,
    });

  const toggle = (key: 'license' | 'expression' | 'pkg', value: string) =>
    update({ [key]: search[key] === value ? undefined : value });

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

  const selections = (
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
    search[key] ? [{ key, label: `${label}: ${value}` }] : []
  );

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

              <div className='flex flex-wrap items-center gap-x-6 gap-y-2 text-sm'>
                <div className='flex items-center gap-1'>
                  {tab === 'copyright' ? (
                    <StatusFilter
                      statuses={COPYRIGHT_FINDING_STATUSES}
                      labels={copyrightFindingStatusLabels}
                      selected={copyrightStatuses}
                      disabled={!configured}
                      onChange={(copyrightStatus) =>
                        update({ copyrightStatus })
                      }
                    />
                  ) : (
                    <StatusFilter
                      statuses={LICENSE_FINDING_STATUSES}
                      labels={licenseFindingStatusLabels}
                      selected={licenseStatuses}
                      disabled={!configured}
                      onChange={(status) => update({ status })}
                    />
                  )}
                  <HelpButton
                    topic={
                      tab === 'copyright'
                        ? 'license-findings#copyright-status'
                        : 'license-findings#finding-status'
                    }
                  />
                </div>
                <Label className='font-normal'>
                  <Switch
                    checked={search.showExcluded ?? false}
                    onCheckedChange={(checked) =>
                      update({ showExcluded: checked || undefined })
                    }
                  />
                  Show excluded packages
                </Label>
                <div className='flex items-center gap-2'>
                  <span className='text-muted-foreground'>Show:</span>
                  <ToggleGroup
                    type='single'
                    variant='outline'
                    size='sm'
                    aria-label='Packages and projects'
                    value={search.subject ?? 'all'}
                    onValueChange={(value) =>
                      // An empty value is reported when the selected item is clicked again, which changes nothing.
                      value &&
                      update({
                        subject:
                          value === 'all'
                            ? undefined
                            : (value as 'package' | 'project'),
                      })
                    }
                  >
                    <ToggleGroupItem value='all'>All</ToggleGroupItem>
                    <ToggleGroupItem value='package'>Packages</ToggleGroupItem>
                    <ToggleGroupItem value='project'>Projects</ToggleGroupItem>
                  </ToggleGroup>
                </div>
                {/* There is nothing to choose if all findings are from the same scanner. */}
                {(scanners.length > 1 || search.scanner) && (
                  <div className='flex items-center gap-2'>
                    <span className='text-muted-foreground'>Scanner:</span>
                    <ToggleGroup
                      type='single'
                      variant='outline'
                      size='sm'
                      aria-label='Scanner'
                      value={search.scanner ?? ALL_SCANNERS}
                      onValueChange={(value) =>
                        // An empty value is reported when the selected item is clicked again, which changes nothing.
                        value &&
                        update({
                          scanner: value === ALL_SCANNERS ? undefined : value,
                        })
                      }
                    >
                      <ToggleGroupItem value={ALL_SCANNERS}>
                        All scanners
                      </ToggleGroupItem>
                      {scanners.map((scanner) => (
                        <ToggleGroupItem key={scanner} value={scanner}>
                          {scanner}
                        </ToggleGroupItem>
                      ))}
                    </ToggleGroup>
                  </div>
                )}
                {tab !== 'copyright' && (
                  <div className='flex items-center gap-1'>
                    <Label className='font-normal'>
                      <Switch
                        checked={(configured && search.hideNotChosen) ?? false}
                        disabled={!configured}
                        onCheckedChange={(checked) =>
                          update({ hideNotChosen: checked || undefined })
                        }
                      />
                      Hide licenses not chosen
                    </Label>
                    <HelpButton topic='license-findings#license-choices' />
                  </div>
                )}
              </div>

              {tab !== 'copyright' && (
                <div className='flex flex-wrap items-center gap-2 text-sm'>
                  <span className='text-muted-foreground'>Categories:</span>
                  <HelpButton topic='license-findings#license-categories' />
                  {[
                    ...infoQuery.data.categories.map((category) => ({
                      key: category.name,
                      label: category.name,
                      description: category.description,
                      active: categories.includes(category.name),
                      patch: {
                        categories: toggleValue(
                          categories,
                          category.name,
                          !categories.includes(category.name)
                        ),
                      },
                    })),
                    {
                      key: '',
                      label: '(uncategorized)',
                      description:
                        'Licenses without a category in the license classifications.',
                      active: search.uncategorized ?? false,
                      patch: {
                        uncategorized: search.uncategorized ? undefined : true,
                      },
                    },
                  ].map((category) => (
                    <Badge
                      key={category.key}
                      asChild
                      variant={
                        configured && category.active ? 'default' : 'outline'
                      }
                      className={cn(
                        'h-6 cursor-pointer text-xs',
                        !configured && 'pointer-events-none opacity-50'
                      )}
                    >
                      <button
                        type='button'
                        title={category.description}
                        aria-pressed={configured && category.active}
                        disabled={!configured}
                        onClick={() => update(category.patch)}
                      >
                        {category.label}
                      </button>
                    </Badge>
                  ))}
                  <span className='text-muted-foreground text-xs'>
                    {!configured
                      ? 'Not available, as the license classifications were not read.'
                      : categories.length === 0 && !search.uncategorized
                        ? 'None selected: all licenses are shown.'
                        : 'Findings with a license that has any of the selected categories.'}
                  </span>
                </div>
              )}

              {selections.length > 0 ? (
                <div className='flex flex-wrap items-center gap-2'>
                  {selections.map((selection) => (
                    <Badge
                      key={selection.key}
                      variant='outline'
                      className='h-6 gap-1 text-xs'
                    >
                      {selection.label}
                      <button
                        type='button'
                        aria-label={`Remove filter ${selection.label}`}
                        onClick={() => update({ [selection.key]: undefined })}
                      >
                        <X className='size-3' />
                      </button>
                    </Badge>
                  ))}
                  <Button
                    variant='ghost'
                    size='sm'
                    onClick={() =>
                      update({
                        license: undefined,
                        expression: undefined,
                        pkg: undefined,
                      })
                    }
                  >
                    Clear all
                  </Button>
                </div>
              ) : (
                tab !== 'copyright' && (
                  <p className='text-muted-foreground text-sm'>
                    Select a row to filter the findings below.
                  </p>
                )
              )}

              <TabsContent value={tab} className='flex flex-col gap-4'>
                <QueryState query={queries[tab]} what='detected licenses'>
                  {tab === 'license' && (
                    <LicenseTable
                      rows={licensesQuery.data?.data ?? []}
                      categories={
                        configured ? infoQuery.data.categories : undefined
                      }
                      selected={search.license}
                      onSelect={(license) => toggle('license', license)}
                      onShowCopyrights={
                        configured
                          ? (license) =>
                              update({
                                tab: 'copyright',
                                license,
                                sortBy: undefined,
                              })
                          : undefined
                      }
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
                      onShowCopyrights={
                        configured
                          ? (expression) =>
                              update({
                                tab: 'copyright',
                                expression,
                                sortBy: undefined,
                              })
                          : undefined
                      }
                      {...sortProps}
                    />
                  )}
                  {tab === 'package' && (
                    <PackageTable
                      rows={packagesQuery.data?.data ?? []}
                      selected={search.pkg}
                      onSelect={(pkg) => toggle('pkg', pkg)}
                      onShowCopyrights={(pkg) =>
                        update({ tab: 'copyright', pkg, sortBy: undefined })
                      }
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
              </TabsContent>
            </Tabs>
          </CardContent>
        </Card>

        {tab !== 'copyright' && (
          <Card>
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
