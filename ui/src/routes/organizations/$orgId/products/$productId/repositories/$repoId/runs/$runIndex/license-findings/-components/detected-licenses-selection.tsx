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

import { useQuery } from '@tanstack/react-query';
import { X } from 'lucide-react';

import type { LicenseCategory } from '@/api';
import { LoadError } from '@/components/load-error';
import { Button } from '@/components/ui/button';
import { Skeleton } from '@/components/ui/skeleton';
import { identifierToString } from '@/helpers/identifier-conversion';
import { cn } from '@/lib/utils';
import type { PackageIdType } from '@/schemas';
import type { Selection } from './detected-licenses-filters';
import {
  getPreparedExpressionSummariesOptions,
  getPreparedLicenseSummariesOptions,
  getPreparedPackageSummariesOptions,
} from './detected-licenses-queries';
import {
  getDisplayId,
  getLicenseFindingFilters,
} from './detected-licenses-state';
import { CategoryBadges } from './detected-licenses-tables';

/** How many entries each list of the panel shows. */
const LIST_SIZE = 5;

const SORT = '-findingCount';

type SelectionKey = Selection['key'];

type Entry = { key: SelectionKey; value: string; label: string; count: number };

const nouns: Record<SelectionKey, string> = {
  license: 'license',
  expression: 'expression',
  pkg: 'package',
};

const plural = (count: number, noun: string) =>
  `${count} ${noun}${count === 1 ? '' : 's'}`;

/** One list of the panel: the entries with the most findings, and how many there are in total. */
const SelectionList = ({
  title,
  query,
  entries,
  isSelected,
  onSelect,
}: {
  title: string;
  query: {
    isPending: boolean;
    isError: boolean;
    error: unknown;
    data?: { pagination: { totalCount: number } };
  };
  entries: Entry[];
  isSelected: (entry: Entry) => boolean;
  onSelect: (entry: Entry) => void;
}) => (
  <section className='flex flex-col gap-1'>
    <h3 className='label-caps flex items-baseline justify-between gap-2'>
      <span>{title}</span>
      {query.data && <span>{query.data.pagination.totalCount}</span>}
    </h3>
    {query.isPending ? (
      <div className='flex flex-col gap-1'>
        <Skeleton className='h-5 w-full' />
        <Skeleton className='h-5 w-3/4' />
      </div>
    ) : query.isError ? (
      <LoadError what={title.toLowerCase()} error={query.error} />
    ) : entries.length === 0 ? (
      <p className='text-muted-foreground text-sm'>None.</p>
    ) : (
      <ul className='flex flex-col'>
        {entries.map((entry) => {
          const selected = isSelected(entry);

          return (
            <li key={entry.value}>
              <button
                type='button'
                aria-pressed={selected}
                aria-label={`${entry.label}, ${plural(entry.count, 'finding')}`}
                title={entry.label}
                className={cn(
                  'hover:bg-muted/70 flex w-full items-baseline justify-between gap-3 rounded-xs px-1 py-1 text-left text-sm',
                  selected && 'bg-muted'
                )}
                onClick={() => onSelect(entry)}
              >
                <span className='truncate font-mono text-xs'>
                  {entry.label}
                </span>
                <span className='text-muted-foreground shrink-0 text-xs'>
                  {entry.count}
                </span>
              </button>
            </li>
          );
        })}
      </ul>
    )}
  </section>
);

/**
 * The panel beside the table that shows what the selected license, expression, or package contains: the two other
 * kinds of subjects among its findings, with the most findings first. Selecting an entry narrows the selection.
 */
export const DetectedLicensesSelection = ({
  selection,
  value,
  runId,
  filters,
  findingsTotal,
  categories,
  allCategories,
  packageIdType,
  isSelected,
  onSelect,
  onClose,
  onShowFindings,
  onShowCopyrights,
}: {
  selection: SelectionKey;
  /** The selected license or expression, or the shown identifier of the selected package. */
  value: string;
  runId: number;
  /** The filters of the license findings, which include the selection. */
  filters: ReturnType<typeof getLicenseFindingFilters>;
  findingsTotal?: number;
  /** The categories of the selected license, if they are known. */
  categories?: string[];
  /** The license categories of the run, or undefined if they are not known. */
  allCategories?: LicenseCategory[];
  packageIdType: PackageIdType;
  isSelected: (key: SelectionKey, value: string) => boolean;
  onSelect: (key: SelectionKey, value: string) => void;
  onClose: () => void;
  onShowFindings: () => void;
  onShowCopyrights?: () => void;
}) => {
  const options = {
    path: { runId },
    query: { ...filters, limit: LIST_SIZE, offset: 0, sort: SORT },
  };

  const licensesQuery = useQuery({
    ...getPreparedLicenseSummariesOptions(options),
    enabled: selection !== 'license',
  });
  const expressionsQuery = useQuery({
    ...getPreparedExpressionSummariesOptions(options),
    enabled: selection !== 'expression',
  });
  const packagesQuery = useQuery({
    ...getPreparedPackageSummariesOptions(options),
    enabled: selection !== 'pkg',
  });

  const lists = {
    license: {
      title: 'Licenses',
      query: licensesQuery,
      entries: (licensesQuery.data?.data ?? []).map((row) => ({
        key: 'license' as const,
        value: row.license,
        label: row.license,
        count: row.findingCount,
      })),
    },
    expression: {
      title: 'Expressions',
      query: expressionsQuery,
      entries: (expressionsQuery.data?.data ?? []).map((row) => ({
        key: 'expression' as const,
        value: row.expression,
        label: row.expression,
        count: row.findingCount,
      })),
    },
    pkg: {
      title: 'Packages',
      query: packagesQuery,
      entries: (packagesQuery.data?.data ?? []).map((row) => ({
        key: 'pkg' as const,
        value: identifierToString(row.identifier),
        label: getDisplayId(row, packageIdType),
        count: row.findingCount,
      })),
    },
  };
  const shown = (['license', 'expression', 'pkg'] as const).filter(
    (key) => key !== selection
  );

  const packagesTotal =
    selection !== 'pkg' ? packagesQuery.data?.pagination.totalCount : undefined;
  const summary = [
    findingsTotal !== undefined && plural(findingsTotal, 'finding'),
    packagesTotal !== undefined && `in ${plural(packagesTotal, 'package')}`,
  ]
    .filter(Boolean)
    .join(' ');

  return (
    <aside
      aria-label={`Selected ${nouns[selection]}`}
      className='flex flex-col gap-4 border-t pt-4 text-sm xl:border-t-0 xl:border-l xl:pt-0 xl:pl-6'
    >
      <div className='flex items-start justify-between gap-2'>
        <div className='flex min-w-0 flex-col gap-1'>
          <h3 className='font-mono text-sm font-medium break-all'>{value}</h3>
          {summary && <p className='text-muted-foreground'>{summary}</p>}
          {selection === 'license' && categories && (
            <CategoryBadges
              categories={categories}
              descriptions={
                allCategories &&
                new Map(allCategories.map((c) => [c.name, c.description]))
              }
            />
          )}
        </div>
        <Button
          variant='ghost'
          size='icon'
          className='shrink-0'
          aria-label={`Clear the selected ${nouns[selection]}`}
          onClick={onClose}
        >
          <X />
        </Button>
      </div>

      {shown.map((key) => (
        <SelectionList
          key={key}
          {...lists[key]}
          isSelected={(entry) => isSelected(entry.key, entry.value)}
          onSelect={(entry) => onSelect(entry.key, entry.value)}
        />
      ))}

      <div className='flex flex-wrap gap-x-4 gap-y-1'>
        <Button
          variant='link'
          size='sm'
          className='h-auto p-0'
          onClick={onShowFindings}
        >
          {findingsTotal !== undefined
            ? `Show the ${plural(findingsTotal, 'finding')}`
            : 'Show the findings'}
        </Button>
        {onShowCopyrights && (
          <Button
            variant='link'
            size='sm'
            className='h-auto p-0'
            onClick={onShowCopyrights}
          >
            Copyrights
          </Button>
        )}
      </div>
    </aside>
  );
};
