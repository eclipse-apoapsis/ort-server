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

import { Check, ChevronDown, Search, X } from 'lucide-react';
import { useEffect, useRef, useState } from 'react';

import type { LicenseCategory } from '@/api';
import { HelpButton } from '@/components/help/help-button';
import { Badge } from '@/components/ui/badge';
import { Button } from '@/components/ui/button';
import {
  Command,
  CommandEmpty,
  CommandGroup,
  CommandInput,
  CommandItem,
  CommandList,
} from '@/components/ui/command';
import {
  DropdownMenu,
  DropdownMenuCheckboxItem,
  DropdownMenuContent,
  DropdownMenuLabel,
  DropdownMenuRadioGroup,
  DropdownMenuRadioItem,
  DropdownMenuSeparator,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from '@/components/ui/popover';
import { Switch } from '@/components/ui/switch';
import { ToggleGroup, ToggleGroupItem } from '@/components/ui/toggle-group';
import { cn } from '@/lib/utils';
import type { DetectedLicensesSearchParameters } from '@/schemas';
import {
  COPYRIGHT_FINDING_CHOICES,
  COPYRIGHT_FINDING_STATUSES,
  copyrightFindingStatusLabels,
  getCopyrightFindingStatuses,
  getFindingChoice,
  getLicenseFindingStatuses,
  hasCopyrightFindingChoice,
  hasLicenseFindingChoice,
  LICENSE_FINDING_CHOICES,
  LICENSE_FINDING_STATUSES,
  licenseFindingStatusLabels,
  type DetectedLicensesTab,
  type FindingChoice,
} from './detected-licenses-state';

// The value of the scanner filter for the findings of all scanners, which cannot be the name of a scanner.
const ALL_SCANNERS = '*';

// The prefix of the categories that describe properties of a license rather than the kind of license it is.
const PROPERTY_PREFIX = 'property:';

/** A filter that is set, shown as a badge that removes it. */
type Filter = {
  key: string;
  // The search parameter that the filter sets.
  field: keyof DetectedLicensesSearchParameters;
  label: string;
  patch: DetectedLicensesSearchParameters;
};

/** Return the badge of a filter that is set: removing it applies `patch`, or else clears the `field` of the search. */
const badge = (
  isSet: unknown,
  field: keyof DetectedLicensesSearchParameters,
  label: string,
  patch?: DetectedLicensesSearchParameters
): Filter[] =>
  isSet
    ? [{ key: label, field, label, patch: patch ?? { [field]: undefined } }]
    : [];

const toggleValue = <T,>(list: T[], value: T, checked: boolean) =>
  checked ? [...list, value] : list.filter((v) => v !== value);

/** A selected row of the tables, which filters the findings. */
export type Selection = {
  key: 'license' | 'expression' | 'pkg';
  label: string;
};

/**
 * The choice of the findings to show: a set of statuses for a common question, or single statuses for any other mix.
 * The last selected status cannot be removed.
 */
const FindingChoiceMenu = <T extends string>({
  title,
  choices,
  statuses,
  labels,
  selected,
  disabled,
  onChange,
}: {
  title: string;
  choices: FindingChoice<T>[];
  statuses: T[];
  labels: Record<T, string>;
  selected: T[];
  disabled: boolean;
  onChange: (selected: T[]) => void;
}) => {
  const choice = getFindingChoice(choices, selected);

  return (
    <DropdownMenu>
      <DropdownMenuTrigger asChild>
        <Button variant='outline' size='sm' disabled={disabled}>
          <span className='text-muted-foreground'>{title}:</span>{' '}
          {choice?.label ?? 'Custom'}
          <ChevronDown className='text-muted-foreground' />
        </Button>
      </DropdownMenuTrigger>
      <DropdownMenuContent align='start' className='w-80'>
        <DropdownMenuRadioGroup
          value={choice?.value ?? ''}
          onValueChange={(value) => {
            const next = choices.find((c) => c.value === value);
            if (next) onChange(next.statuses);
          }}
        >
          {choices.map((c) => (
            <DropdownMenuRadioItem
              key={c.value}
              value={c.value}
              className='flex-col items-start gap-0'
            >
              <span>{c.label}</span>
              <span className='text-muted-foreground text-xs'>
                {c.description}
              </span>
            </DropdownMenuRadioItem>
          ))}
        </DropdownMenuRadioGroup>
        <DropdownMenuSeparator />
        <DropdownMenuLabel className='text-muted-foreground text-xs font-normal'>
          Statuses
        </DropdownMenuLabel>
        {statuses.map((status) => {
          const checked = selected.includes(status);

          return (
            <DropdownMenuCheckboxItem
              key={status}
              checked={checked}
              disabled={checked && selected.length === 1}
              // Keep the menu open, as several statuses are usually changed together.
              onSelect={(event) => event.preventDefault()}
              onCheckedChange={(value) =>
                onChange(toggleValue(selected, status, value === true))
              }
            >
              {labels[status]}
            </DropdownMenuCheckboxItem>
          );
        })}
      </DropdownMenuContent>
    </DropdownMenu>
  );
};

/** The menu to select license categories, with the categories for properties of licenses in a group of their own. */
const CategoryMenu = ({
  categories,
  selected,
  uncategorized,
  disabled,
  onChange,
}: {
  categories: LicenseCategory[];
  selected: string[];
  uncategorized: boolean;
  disabled: boolean;
  onChange: (patch: DetectedLicensesSearchParameters) => void;
}) => {
  const count = selected.length + (uncategorized ? 1 : 0);
  const kinds = categories.filter((c) => !c.name.startsWith(PROPERTY_PREFIX));
  const properties = categories.filter((c) =>
    c.name.startsWith(PROPERTY_PREFIX)
  );

  const item = (
    key: string,
    label: string,
    description: string,
    checked: boolean,
    onSelect: () => void
  ) => (
    <CommandItem
      key={key}
      value={label}
      title={description || undefined}
      onSelect={onSelect}
    >
      <span
        className={cn(
          'border-primary flex size-4 shrink-0 items-center justify-center rounded-sm border',
          checked
            ? 'bg-primary text-primary-foreground'
            : 'opacity-50 [&_svg]:invisible'
        )}
      >
        <Check className='size-3' />
      </span>
      <span className='flex min-w-0 flex-col'>
        <span className='truncate'>{label}</span>
        {description && (
          <span className='text-muted-foreground line-clamp-2 text-xs'>
            {description}
          </span>
        )}
      </span>
    </CommandItem>
  );

  const categoryItem = (category: LicenseCategory) =>
    item(
      category.name,
      category.name,
      category.description,
      selected.includes(category.name),
      () =>
        onChange({
          categories: toggleValue(
            selected,
            category.name,
            !selected.includes(category.name)
          ),
        })
    );

  return (
    <Popover>
      <PopoverTrigger asChild>
        <Button variant='outline' size='sm' disabled={disabled}>
          Categories
          {count > 0 && <Badge variant='secondary'>{count}</Badge>}
          <ChevronDown className='text-muted-foreground' />
        </Button>
      </PopoverTrigger>
      <PopoverContent align='start' className='w-80 p-0'>
        <Command>
          <CommandInput placeholder='Search categories' />
          <CommandList>
            <CommandEmpty>No categories found.</CommandEmpty>
            <CommandGroup heading='Categories'>
              {kinds.map(categoryItem)}
              {item(
                '',
                '(uncategorized)',
                'Licenses without a category in the license classifications.',
                uncategorized,
                () =>
                  onChange({ uncategorized: uncategorized ? undefined : true })
              )}
            </CommandGroup>
            {properties.length > 0 && (
              <CommandGroup heading='Properties'>
                {properties.map(categoryItem)}
              </CommandGroup>
            )}
          </CommandList>
        </Command>
      </PopoverContent>
    </Popover>
  );
};

/** What the search field searches on each tab. */
const SEARCH_PLACEHOLDERS: Record<DetectedLicensesTab, string> = {
  license: 'Search licenses',
  expression: 'Search expressions',
  package: 'Search packages and projects',
  copyright: 'Search copyrights',
};

/** The delay after the last keystroke before the table is searched, so that it is not searched for every letter. */
const SEARCH_DELAY_MS = 300;

/** A field to search the table of the open tab by name. */
const TableSearch = ({
  value,
  placeholder,
  onSearch,
}: {
  value?: string;
  placeholder: string;
  onSearch: (value: string | undefined) => void;
}) => {
  const [text, setText] = useState(value ?? '');
  const [searched, setSearched] = useState(value);
  const timer = useRef<ReturnType<typeof setTimeout>>(undefined);

  // Show the search of the URL if it changes elsewhere, such as when a preset clears it.
  if (value !== searched) {
    setSearched(value);
    setText(value ?? '');
  }

  useEffect(() => () => clearTimeout(timer.current), []);

  const search = (next: string, delay: number) => {
    setText(next);
    clearTimeout(timer.current);
    timer.current = setTimeout(() => {
      const trimmed = next.trim() || undefined;
      setSearched(trimmed);
      onSearch(trimmed);
    }, delay);
  };

  return (
    <div className='relative'>
      <Search className='text-muted-foreground pointer-events-none absolute top-1/2 left-2 size-4 -translate-y-1/2' />
      <Input
        type='search'
        aria-label={placeholder}
        placeholder={placeholder}
        className='h-8 w-64 pr-8 pl-8 [&::-webkit-search-cancel-button]:hidden'
        value={text}
        onChange={(event) => search(event.target.value, SEARCH_DELAY_MS)}
      />
      {text && (
        <Button
          variant='ghost'
          size='icon'
          className='absolute top-1/2 right-1 size-6 -translate-y-1/2'
          aria-label='Clear the search'
          onClick={() => search('', 0)}
        >
          <X className='size-3.5' />
        </Button>
      )}
    </div>
  );
};

/** The filters of the detected licenses: the choice of findings, the categories, the other filters, and badges for each set filter. */
export const DetectedLicensesFilters = ({
  search,
  tab,
  configured,
  scanners,
  categories,
  selections,
  update,
}: {
  search: DetectedLicensesSearchParameters;
  tab: DetectedLicensesTab;
  configured: boolean;
  scanners: string[];
  categories: LicenseCategory[];
  selections: Selection[];
  update: (patch: DetectedLicensesSearchParameters) => void;
}) => {
  const isCopyrightTab = tab === 'copyright';
  const selectedCategories = search.categories ?? [];
  // The filters that need the configuration of the run only apply to the license findings, and only once it is there.
  const licenseFiltersApply = configured && !isCopyrightTab;
  const hasScannerFilter = scanners.length > 1 || search.scanner !== undefined;

  const moreFilters = [
    ...badge(
      search.subject,
      'subject',
      search.subject === 'project' ? 'Projects only' : 'Packages only'
    ),
    ...badge(search.scanner, 'scanner', `Scanner: ${search.scanner}`),
    ...badge(
      search.showExcluded,
      'showExcluded',
      'With excluded packages and projects'
    ),
    ...badge(
      licenseFiltersApply && search.hideNotChosen,
      'hideNotChosen',
      'License choices applied'
    ),
  ];

  const badges = [
    ...selectedCategories.flatMap((category) =>
      badge(licenseFiltersApply, 'categories', `Category: ${category}`, {
        categories: toggleValue(selectedCategories, category, false),
      })
    ),
    ...badge(
      licenseFiltersApply && search.uncategorized,
      'uncategorized',
      'Category: (uncategorized)'
    ),
    ...moreFilters,
    ...selections.flatMap((selection) =>
      badge(true, selection.key, selection.label)
    ),
  ];

  // The choice of findings has no badge, as its menu shows it, but it counts as a filter to clear.
  const findingChoice =
    configured &&
    (isCopyrightTab
      ? hasCopyrightFindingChoice(search)
      : hasLicenseFindingChoice(search));
  const filterCount = badges.length + (findingChoice ? 1 : 0);

  return (
    <>
      <div className='flex flex-wrap items-center gap-2 text-sm'>
        <TableSearch
          key={tab}
          value={search.search}
          placeholder={SEARCH_PLACEHOLDERS[tab]}
          onSearch={(value) => update({ search: value })}
        />
        <div className='flex items-center gap-1'>
          {isCopyrightTab ? (
            <FindingChoiceMenu
              title='Copyrights'
              choices={COPYRIGHT_FINDING_CHOICES}
              statuses={COPYRIGHT_FINDING_STATUSES}
              labels={copyrightFindingStatusLabels}
              selected={getCopyrightFindingStatuses(search)}
              disabled={!configured}
              onChange={(copyrightStatus) => update({ copyrightStatus })}
            />
          ) : (
            <FindingChoiceMenu
              title='Findings'
              choices={LICENSE_FINDING_CHOICES}
              statuses={LICENSE_FINDING_STATUSES}
              labels={licenseFindingStatusLabels}
              selected={getLicenseFindingStatuses(search)}
              disabled={!configured}
              onChange={(status) => update({ status })}
            />
          )}
          <HelpButton
            topic={
              isCopyrightTab
                ? 'license-findings#copyright-status'
                : 'license-findings#finding-status'
            }
          />
        </div>

        {!isCopyrightTab && (
          <div className='flex items-center gap-1'>
            <CategoryMenu
              categories={categories}
              selected={selectedCategories}
              uncategorized={search.uncategorized ?? false}
              disabled={!configured}
              onChange={update}
            />
            <HelpButton topic='license-findings#license-categories' />
          </div>
        )}

        <Popover>
          <PopoverTrigger asChild>
            <Button variant='outline' size='sm'>
              More filters
              {moreFilters.length > 0 && (
                <Badge variant='secondary'>{moreFilters.length}</Badge>
              )}
              <ChevronDown className='text-muted-foreground' />
            </Button>
          </PopoverTrigger>
          <PopoverContent
            align='start'
            className='flex w-auto flex-col gap-4 text-sm'
          >
            <div className='flex flex-col items-start gap-2'>
              <span className='text-muted-foreground'>Show</span>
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
            {hasScannerFilter && (
              <div className='flex flex-col items-start gap-2'>
                <span className='text-muted-foreground'>Scanner</span>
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
            <Label className='font-normal'>
              <Switch
                checked={search.showExcluded ?? false}
                onCheckedChange={(checked) =>
                  update({ showExcluded: checked || undefined })
                }
              />
              Include excluded packages and projects
            </Label>
            {!isCopyrightTab && (
              <div className='flex items-center gap-1'>
                <Label className='font-normal'>
                  <Switch
                    checked={(configured && search.hideNotChosen) ?? false}
                    disabled={!configured}
                    onCheckedChange={(checked) =>
                      update({ hideNotChosen: checked || undefined })
                    }
                  />
                  Apply license choices
                </Label>
                <HelpButton topic='license-findings#license-choices' />
              </div>
            )}
          </PopoverContent>
        </Popover>
        {filterCount > 0 && (
          // The amber border warns that filters hide part of the findings and sets it apart from the filters it clears.
          <Button
            variant='outline'
            size='sm'
            className='border-warn'
            onClick={() =>
              // Every filter returns to its default, also those of the other tabs.
              update({
                ...Object.fromEntries(
                  badges.map((badge) => [badge.field, undefined])
                ),
                categories: undefined,
                uncategorized: undefined,
                hideNotChosen: undefined,
                // Without the configuration, the selected license and expression have no badge on the copyrights tab.
                license: undefined,
                expression: undefined,
                status: undefined,
                copyrightStatus: undefined,
              })
            }
          >
            <X />
            Clear {filterCount} {filterCount === 1 ? 'filter' : 'filters'}
          </Button>
        )}
      </div>

      {badges.length > 0 ? (
        <div className='flex flex-wrap items-center gap-2'>
          {badges.map((badge) => (
            <Badge
              key={badge.key}
              variant='outline'
              className='h-6 gap-1 text-xs'
            >
              {badge.label}
              <button
                type='button'
                aria-label={`Remove filter ${badge.label}`}
                onClick={() => update(badge.patch)}
              >
                <X className='size-3' />
              </button>
            </Badge>
          ))}
        </div>
      ) : (
        !isCopyrightTab && (
          <p className='text-muted-foreground text-sm'>
            Select a row to filter the findings below.
          </p>
        )
      )}
    </>
  );
};
