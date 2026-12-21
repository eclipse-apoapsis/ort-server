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
