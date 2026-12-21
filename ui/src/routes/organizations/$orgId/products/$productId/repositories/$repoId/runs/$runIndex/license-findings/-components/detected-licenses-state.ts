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

import type {
  CopyrightFindingStatus,
  GetRunCopyrightFindingsData,
  GetRunLicenseFindingsData,
  Identifier,
  LicenseFindingStatus,
} from '@/api';
import { identifierToString } from '@/helpers/identifier-conversion';
import type {
  DetectedLicensesSearchParameters,
  PackageIdType,
} from '@/schemas';

export type DetectedLicensesTab =
  'license' | 'expression' | 'package' | 'copyright';

export const DEFAULT_TAB: DetectedLicensesTab = 'license';
export const DEFAULT_PAGE_SIZE = 10;

export const LICENSE_FINDING_STATUSES: LicenseFindingStatus[] = [
  'INCLUDED',
  'CURATED',
  'EXCLUDED',
  'REMOVED',
];

export const COPYRIGHT_FINDING_STATUSES: CopyrightFindingStatus[] = [
  'MATCHED',
  'UNMATCHED',
  'GARBAGE',
  'EXCLUDED',
];

export const licenseFindingStatusLabels: Record<LicenseFindingStatus, string> =
  {
    INCLUDED: 'Included',
    CURATED: 'Curated',
    EXCLUDED: 'Excluded',
    REMOVED: 'Removed',
  };

export const copyrightFindingStatusLabels: Record<
  CopyrightFindingStatus,
  string
> = {
  MATCHED: 'Matched',
  UNMATCHED: 'Unmatched',
  GARBAGE: 'Garbage',
  EXCLUDED: 'Excluded',
};

/** The findings that are part of the result of ORT, which are shown by default. */
export const DEFAULT_LICENSE_FINDING_STATUSES: LicenseFindingStatus[] = [
  'INCLUDED',
  'CURATED',
];

export const DEFAULT_COPYRIGHT_FINDING_STATUSES: CopyrightFindingStatus[] = [
  'MATCHED',
];

/** A set of statuses that answers a common question, offered as one choice instead of single statuses. */
export type FindingChoice<T extends string> = {
  value: string;
  label: string;
  description: string;
  statuses: T[];
};

export const LICENSE_FINDING_CHOICES: FindingChoice<LicenseFindingStatus>[] = [
  {
    value: 'result',
    label: 'In the result',
    description: 'Included and curated findings, which ORT reports.',
    statuses: DEFAULT_LICENSE_FINDING_STATUSES,
  },
  {
    value: 'changed',
    label: 'Changed by package configurations',
    description: 'Curated, excluded, and removed findings.',
    statuses: ['CURATED', 'EXCLUDED', 'REMOVED'],
  },
  {
    value: 'all',
    label: 'Everything the scanner found',
    description: 'Findings of all statuses.',
    statuses: LICENSE_FINDING_STATUSES,
  },
];

export const COPYRIGHT_FINDING_CHOICES: FindingChoice<CopyrightFindingStatus>[] =
  [
    {
      value: 'matched',
      label: 'Matched to a license',
      description: 'Copyrights that ORT puts into NOTICE files.',
      statuses: DEFAULT_COPYRIGHT_FINDING_STATUSES,
    },
    {
      value: 'missing',
      label: 'Missing from NOTICE files',
      description: 'Unmatched copyrights and copyright garbage.',
      statuses: ['UNMATCHED', 'GARBAGE'],
    },
    {
      value: 'all',
      label: 'All copyrights',
      description: 'Copyrights of all statuses.',
      statuses: COPYRIGHT_FINDING_STATUSES,
    },
  ];

/** Return the choice whose statuses are exactly the selected ones, or undefined for any other mix. */
export const getFindingChoice = <T extends string>(
  choices: FindingChoice<T>[],
  statuses: T[]
) =>
  choices.find(
    (choice) =>
      choice.statuses.length === statuses.length &&
      choice.statuses.every((status) => statuses.includes(status))
  );

type Sorting = { id: string; desc: boolean };

/** The fields each table can be sorted by on the server, and the sorting that is used by default. */
const SORTING: Record<
  DetectedLicensesTab | 'findings',
  { fields: string[]; default: Sorting[] }
> = {
  license: {
    fields: ['license', 'findingCount', 'packageCount'],
    default: [
      { id: 'packageCount', desc: true },
      { id: 'license', desc: false },
    ],
  },
  expression: {
    fields: ['expression', 'findingCount', 'packageCount'],
    default: [
      { id: 'packageCount', desc: true },
      { id: 'expression', desc: false },
    ],
  },
  package: {
    fields: ['identifier', 'findingCount', 'expressionCount'],
    default: [
      { id: 'findingCount', desc: true },
      { id: 'identifier', desc: false },
    ],
  },
  copyright: {
    fields: ['identifier', 'path', 'statement'],
    default: [
      { id: 'identifier', desc: false },
      { id: 'path', desc: false },
    ],
  },
  findings: {
    fields: ['identifier', 'path', 'expression'],
    default: [
      { id: 'identifier', desc: false },
      { id: 'path', desc: false },
    ],
  },
};

/**
 * Return the sorting of the table of the `tab`: the one from the `search`, if the table supports it, else its default.
 */
export const getSorting = (
  tab: DetectedLicensesTab,
  search: DetectedLicensesSearchParameters
): Sorting[] => {
  const sorting = (search.sortBy ?? []).filter((sort) =>
    SORTING[tab].fields.includes(sort.id)
  );

  return sorting.length > 0 ? sorting : SORTING[tab].default;
};

/**
 * Return the sort parameter for the `sorting`. Packages are sorted by what is shown for them according to the
 * `packageIdType`, so the sort field for the identifier is replaced if package URLs are shown.
 */
const toSortParameter = (sorting: Sorting[], packageIdType: PackageIdType) =>
  sorting
    .map((sort) => {
      const field =
        sort.id === 'identifier' && packageIdType === 'PURL' ? 'purl' : sort.id;

      return sort.desc ? `-${field}` : field;
    })
    .join(',');

export const getSortParameter = (
  tab: DetectedLicensesTab,
  search: DetectedLicensesSearchParameters,
  packageIdType: PackageIdType
) => toSortParameter(getSorting(tab, search), packageIdType);

export const getFindingsSortParameter = (packageIdType: PackageIdType) =>
  toSortParameter(SORTING.findings.default, packageIdType);

/**
 * Return the ID that is shown for a package or project according to the `packageIdType`. Projects have no package
 * URL, so their ORT identifier is always shown.
 */
export const getDisplayId = (
  subject: { identifier: Identifier; purl?: string | null },
  packageIdType: PackageIdType
) =>
  packageIdType === 'PURL' && subject.purl
    ? subject.purl
    : identifierToString(subject.identifier);

/** Return the filter for projects and packages as the `search` says. */
const getIsProject = (search: DetectedLicensesSearchParameters) =>
  search.subject ? search.subject === 'project' : undefined;

/** Return whether the `statuses` differ from the `defaults`, in any order. */
const differ = <T extends string>(statuses: T[], defaults: T[]) =>
  statuses.length !== defaults.length ||
  statuses.some((status) => !defaults.includes(status));

/** Return whether the `search` chooses other license findings than the default ones. */
export const hasLicenseFindingChoice = (
  search: DetectedLicensesSearchParameters
) =>
  differ(getLicenseFindingStatuses(search), DEFAULT_LICENSE_FINDING_STATUSES);

/** Return whether the `search` chooses other copyright findings than the default ones. */
export const hasCopyrightFindingChoice = (
  search: DetectedLicensesSearchParameters
) =>
  differ(
    getCopyrightFindingStatuses(search),
    DEFAULT_COPYRIGHT_FINDING_STATUSES
  );

/** Return the status filter, which is never empty, as that would show all findings instead of none. */
const getStatuses = <T extends string>(
  statuses: T[] | undefined,
  defaults: T[]
): T[] => (statuses && statuses.length > 0 ? statuses : defaults);

export const getLicenseFindingStatuses = (
  search: DetectedLicensesSearchParameters
) => getStatuses(search.status, DEFAULT_LICENSE_FINDING_STATUSES);

export const getCopyrightFindingStatuses = (
  search: DetectedLicensesSearchParameters
) => getStatuses(search.copyrightStatus, DEFAULT_COPYRIGHT_FINDING_STATUSES);

/** A filter preset for a common question about the detected licenses. */
export type Preset = {
  key:
    | 'non-open-source'
    | 'copyleft'
    | 'unclassified'
    | 'changed'
    | 'missing-copyrights';
  title: string;
  /** Return the search parameters of the preset, given the names of the categories of the run. */
  search: (categories: string[]) => DetectedLicensesSearchParameters;
};

/** Return the categories of copyleft licenses, which are recognized by their names. */
export const getCopyleftCategories = (categories: string[]) =>
  categories.filter((category) => category.toLowerCase().includes('copyleft'));

/** The categories and properties of licenses that are not open source licenses. */
const NON_OPEN_SOURCE_CATEGORIES = [
  'commercial',
  'free-restricted',
  'source-available',
  'proprietary-free',
  'property:no-modifications',
  'property:non-commercial',
  'property:nuclear-restriction',
];

/** Return the categories of licenses that are not open source, among the given ones. */
export const getNonOpenSourceCategories = (categories: string[]) =>
  categories.filter((category) =>
    NON_OPEN_SOURCE_CATEGORIES.includes(category)
  );

export const PRESETS: Preset[] = [
  // The licenses that are not open source come first, as they are the most problematic in open source software.
  {
    key: 'non-open-source',
    title: 'Not open source',
    search: (categories) => ({
      tab: 'license',
      categories: getNonOpenSourceCategories(categories),
    }),
  },
  {
    key: 'copyleft',
    title: 'Copyleft',
    search: (categories) => ({
      tab: 'license',
      categories: getCopyleftCategories(categories),
    }),
  },
  {
    key: 'unclassified',
    title: 'Not classified',
    search: () => ({ tab: 'license', uncategorized: true }),
  },
  {
    key: 'changed',
    title: 'Changed by configuration',
    search: () => ({
      tab: 'license',
      status: ['CURATED', 'EXCLUDED', 'REMOVED'],
    }),
  },
  {
    key: 'missing-copyrights',
    title: 'Missing from NOTICE files',
    search: () => ({
      tab: 'copyright',
      copyrightStatus: ['UNMATCHED', 'GARBAGE'],
    }),
  },
];

/** The search parameters that the presets set, cleared. */
const CLEARED_PRESET: DetectedLicensesSearchParameters = {
  categories: undefined,
  uncategorized: undefined,
  status: undefined,
  copyrightStatus: undefined,
};

/** Return the presets for a run with the given category names. A preset of categories the run lacks is left out. */
export const getPresets = (categories: string[]) =>
  PRESETS.filter(
    (preset) => preset.search(categories).categories?.length !== 0
  );

/**
 * Return the `search` with the `preset` applied. The filters of other presets and the selected rows are removed, as
 * they would narrow the result.
 */
export const applyPreset = (
  search: DetectedLicensesSearchParameters,
  preset: Preset,
  categories: string[]
): DetectedLicensesSearchParameters => ({
  ...search,
  ...CLEARED_PRESET,
  search: undefined,
  license: undefined,
  expression: undefined,
  pkg: undefined,
  violatedRule: undefined,
  ...preset.search(categories),
});

/** Return the `search` without the filters of any preset. */
export const clearPreset = (
  search: DetectedLicensesSearchParameters
): DetectedLicensesSearchParameters => ({ ...search, ...CLEARED_PRESET });

/** Return the values of the parameters that the presets set, normalized so that equal filters compare equal. */
const getPresetFilters = (search: DetectedLicensesSearchParameters) =>
  JSON.stringify([
    [...(search.categories ?? [])].sort(),
    search.uncategorized ?? false,
    [...getLicenseFindingStatuses(search)].sort(),
    [...getCopyrightFindingStatuses(search)].sort(),
  ]);

/** Return whether the `tab` lists copyrights, whose filters differ from those of the other tabs. */
const isCopyrightTab = (tab: DetectedLicensesTab | undefined) =>
  (tab ?? DEFAULT_TAB) === 'copyright';

/**
 * Return the preset whose filters are applied in the `search`, or undefined if there is none. A preset is only applied
 * while no other filter of the parameters that presets set is, and only on the tabs its filters apply to.
 */
export const getActivePreset = (
  search: DetectedLicensesSearchParameters,
  categories: string[]
) => {
  const filters = getPresetFilters(search);

  return getPresets(categories).find((preset) => {
    const presetSearch = preset.search(categories);

    return (
      isCopyrightTab(presetSearch.tab) === isCopyrightTab(search.tab) &&
      getPresetFilters(presetSearch) === filters
    );
  });
};

type LicenseFindingFilters = Pick<
  NonNullable<GetRunLicenseFindingsData['query']>,
  | 'status'
  | 'includeExcluded'
  | 'identifier'
  | 'isProject'
  | 'scanner'
  | 'category'
  | 'uncategorized'
  | 'hideNotChosen'
  | 'license'
  | 'expression'
>;

type CopyrightFindingFilters = Pick<
  NonNullable<GetRunCopyrightFindingsData['query']>,
  | 'status'
  | 'includeExcluded'
  | 'identifier'
  | 'isProject'
  | 'scanner'
  | 'license'
  | 'expression'
>;

/**
 * Return the query parameters that filter the license findings as the `search` says. If the configuration of the run
 * was not applied to the findings (`configured` is false), the filters that depend on it are left out.
 */
export const getLicenseFindingFilters = (
  search: DetectedLicensesSearchParameters,
  configured: boolean
): LicenseFindingFilters => ({
  status: configured ? getLicenseFindingStatuses(search).join(',') : undefined,
  includeExcluded: search.showExcluded ?? false,
  identifier: search.pkg,
  isProject: getIsProject(search),
  scanner: search.scanner,
  category:
    configured && search.categories?.length
      ? search.categories.join(',')
      : undefined,
  uncategorized: (configured && search.uncategorized) || undefined,
  hideNotChosen: (configured && search.hideNotChosen) || undefined,
  license: search.license,
  expression: search.expression,
});

/** Return the query parameters that filter the copyright findings as the `search` says. */
export const getCopyrightFindingFilters = (
  search: DetectedLicensesSearchParameters,
  configured: boolean
): CopyrightFindingFilters => ({
  status: configured
    ? getCopyrightFindingStatuses(search).join(',')
    : undefined,
  includeExcluded: search.showExcluded ?? false,
  identifier: search.pkg,
  isProject: getIsProject(search),
  scanner: search.scanner,
  license: configured ? search.license : undefined,
  expression: configured ? search.expression : undefined,
});

/** Return the query parameters for the page with the 1-based number `page`. */
export const getPaging = (page: number | undefined, pageSize: number) => ({
  limit: pageSize,
  offset: (Math.max(1, page ?? 1) - 1) * pageSize,
});

export type ExpressionToken =
  | { kind: 'operator'; text: string }
  | { kind: 'license'; text: string; notChosen: boolean };

/**
 * Split a license `expression` into its licenses and the operators and parentheses between them, and mark the licenses
 * that are in `notChosenLicenses`. A license with an exception, like `GPL-2.0-only WITH Classpath-exception-2.0`, is
 * a single license.
 */
export const tokenizeExpression = (
  expression: string,
  notChosenLicenses: string[] = []
): ExpressionToken[] =>
  expression
    .split(/(\(|\)|\s+AND\s+|\s+OR\s+)/)
    .map((token) => token.trim())
    .filter((token) => token !== '')
    .map((token) =>
      ['(', ')', 'AND', 'OR'].includes(token)
        ? { kind: 'operator', text: token }
        : {
            kind: 'license',
            text: token,
            notChosen: notChosenLicenses.includes(token),
          }
    );
