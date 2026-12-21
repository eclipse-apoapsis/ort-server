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
import { useNavigate } from '@tanstack/react-router';
import { Check } from 'lucide-react';

import { HelpButton } from '@/components/help/help-button';
import { Skeleton } from '@/components/ui/skeleton';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import type { DetectedLicensesSearchParameters } from '@/schemas';
import {
  getPreparedCopyrightFindingsOptions,
  getPreparedLicenseSummariesOptions,
} from './detected-licenses-queries';
import {
  applyPreset,
  clearPreset,
  DEFAULT_TAB,
  getActivePreset,
  getCopyrightFindingFilters,
  getLicenseFindingFilters,
  getPresets,
  PRESETS,
  type Preset,
} from './detected-licenses-state';

const routePath =
  '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/';

/** The query parameters to only read how many entries a list has. */
const COUNT_ONLY = { limit: 1 };

type CountQuery = {
  isPending: boolean;
  isError: boolean;
  data?: { pagination: { totalCount: number } };
};

/**
 * Filter presets for common questions about the detected licenses, each with the number of entries it shows. A preset
 * applies its filters, and removes them again while they are applied.
 */
export const DetectedLicensesPresets = ({
  runId,
  search,
  configured,
  categories,
}: {
  runId: number;
  search: DetectedLicensesSearchParameters;
  configured: boolean;
  /** The names of the license categories of the run. */
  categories: string[];
}) => {
  const navigate = useNavigate({ from: routePath });
  const path = { runId };
  const presets = getPresets(categories);
  const active = configured ? getActivePreset(search, categories) : undefined;

  // The counts keep the filters that do not belong to a preset, like the scanner, but not the selected rows.
  const searchFor = (key: Preset['key']) =>
    applyPreset(
      search,
      PRESETS.find((preset) => preset.key === key)!,
      categories
    );
  const licenseQuery = (key: Preset['key']) => ({
    path,
    query: {
      ...getLicenseFindingFilters(searchFor(key), configured),
      ...COUNT_ONLY,
    },
  });
  const enabled = (key: Preset['key']) =>
    configured && presets.some((preset) => preset.key === key);

  const counts: Record<Preset['key'], CountQuery> = {
    copyleft: useQuery({
      ...getPreparedLicenseSummariesOptions(licenseQuery('copyleft')),
      enabled: enabled('copyleft'),
    }),
    'non-open-source': useQuery({
      ...getPreparedLicenseSummariesOptions(licenseQuery('non-open-source')),
      enabled: enabled('non-open-source'),
    }),
    unclassified: useQuery({
      ...getPreparedLicenseSummariesOptions(licenseQuery('unclassified')),
      enabled: enabled('unclassified'),
    }),
    changed: useQuery({
      ...getPreparedLicenseSummariesOptions(licenseQuery('changed')),
      enabled: enabled('changed'),
    }),
    'missing-copyrights': useQuery({
      ...getPreparedCopyrightFindingsOptions({
        path,
        query: {
          ...getCopyrightFindingFilters(
            searchFor('missing-copyrights'),
            configured
          ),
          ...COUNT_ONLY,
        },
      }),
      enabled: enabled('missing-copyrights'),
    }),
  };

  const select = (key: string) => {
    const preset = PRESETS.find((preset) => preset.key === key);

    navigate({
      search: (prev: DetectedLicensesSearchParameters) => ({
        ...(preset
          ? {
              ...applyPreset(prev, preset, categories),
              // Each table can be sorted by other fields.
              sortBy:
                preset.search(categories).tab === (prev.tab ?? DEFAULT_TAB)
                  ? prev.sortBy
                  : undefined,
            }
          : clearPreset(prev)),
        page: undefined,
        findingsPage: undefined,
      }),
      replace: true,
      resetScroll: false,
    });
  };

  return (
    <div className='flex flex-wrap items-center gap-x-3 gap-y-2'>
      <div className='flex items-center gap-1'>
        <span className='label-caps'>Presets</span>
        <HelpButton topic='license-findings#presets' />
      </div>
      <ToggleGroup
        type='single'
        variant='outline'
        size='sm'
        aria-label='Presets'
        className='flex-wrap justify-start'
        value={active?.key ?? ''}
        onValueChange={select}
        disabled={!configured}
      >
        {presets.map((preset) => {
          const query = counts[preset.key];
          const total = query.data?.pagination.totalCount;

          return (
            <ToggleGroupItem
              key={preset.key}
              value={preset.key}
              // The outline toggle marks its selected item too faintly for a filter that decides what the page shows.
              className='group data-[state=on]:border-foreground data-[state=on]:bg-foreground data-[state=on]:text-background data-[state=on]:hover:bg-foreground/85 data-[state=on]:hover:text-background gap-2 px-3'
            >
              <Check className='hidden group-data-[state=on]:block' />
              {preset.title}
              {configured &&
                (query.isPending ? (
                  <Skeleton className='h-3 w-6' />
                ) : (
                  <span className='text-muted-foreground group-data-[state=on]:text-background/70 tabular-nums'>
                    {query.isError ? '—' : total}
                  </span>
                ))}
            </ToggleGroupItem>
          );
        })}
      </ToggleGroup>
      {!configured && (
        <span className='text-muted-foreground text-xs'>
          The presets need the evaluator or the reporter to finish.
        </span>
      )}
    </div>
  );
};
