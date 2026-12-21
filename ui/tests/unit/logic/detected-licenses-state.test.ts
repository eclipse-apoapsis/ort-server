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

import { describe, expect, it } from 'vitest';

import {
  applyPreset,
  COPYRIGHT_FINDING_CHOICES,
  getActivePreset,
  getCopyleftCategories,
  getCopyrightFindingFilters,
  getDisplayId,
  getFindingChoice,
  getFindingsSortParameter,
  getLicenseFindingFilters,
  getPaging,
  getPresets,
  getSorting,
  getSortParameter,
  LICENSE_FINDING_CHOICES,
  PRESETS,
  tokenizeExpression,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/license-findings/-components/detected-licenses-state';

describe('license finding filters', () => {
  it('shows the included and curated findings of packages that are not excluded by default', () => {
    expect(getLicenseFindingFilters({}, true)).toEqual({
      status: 'INCLUDED,CURATED',
      includeExcluded: false,
    });
  });

  it('uses the filters and the selection of the search', () => {
    expect(
      getLicenseFindingFilters(
        {
          status: ['REMOVED', 'EXCLUDED'],
          showExcluded: true,
          categories: ['copyleft', 'copyleft-limited'],
          uncategorized: true,
          hideNotChosen: true,
          license: 'MIT',
          expression: 'Apache-2.0 OR MIT',
          pkg: 'Maven:com.example:lib:1.0',
        },
        true
      )
    ).toEqual({
      status: 'REMOVED,EXCLUDED',
      includeExcluded: true,
      category: 'copyleft,copyleft-limited',
      uncategorized: true,
      hideNotChosen: true,
      license: 'MIT',
      expression: 'Apache-2.0 OR MIT',
      identifier: 'Maven:com.example:lib:1.0',
    });
  });

  it('falls back to the default statuses if none is selected', () => {
    expect(getLicenseFindingFilters({ status: [] }, true).status).toBe(
      'INCLUDED,CURATED'
    );
  });

  it('leaves out the filters that need the configuration if it was not applied', () => {
    expect(
      getLicenseFindingFilters(
        {
          status: ['REMOVED'],
          categories: ['copyleft'],
          uncategorized: true,
          hideNotChosen: true,
          license: 'MIT',
        },
        false
      )
    ).toEqual({ includeExcluded: false, license: 'MIT' });
  });
});

describe('copyright finding filters', () => {
  it('shows the matched copyrights by default', () => {
    expect(getCopyrightFindingFilters({}, true)).toEqual({
      status: 'MATCHED',
      includeExcluded: false,
    });
  });

  it('follows the selected license, expression, and package', () => {
    expect(
      getCopyrightFindingFilters(
        {
          copyrightStatus: ['UNMATCHED', 'GARBAGE'],
          license: 'MIT',
          expression: 'Apache-2.0 OR MIT',
          pkg: 'Maven:com.example:lib:1.0',
        },
        true
      )
    ).toEqual({
      status: 'UNMATCHED,GARBAGE',
      includeExcluded: false,
      license: 'MIT',
      expression: 'Apache-2.0 OR MIT',
      identifier: 'Maven:com.example:lib:1.0',
    });
  });

  it('only filters by package if the configuration was not applied', () => {
    expect(
      getCopyrightFindingFilters(
        {
          copyrightStatus: ['GARBAGE'],
          license: 'MIT',
          pkg: 'Maven:com.example:lib:1.0',
        },
        false
      )
    ).toEqual({
      includeExcluded: false,
      identifier: 'Maven:com.example:lib:1.0',
    });
  });
});

describe('sorting', () => {
  it('uses the default sorting of each table', () => {
    expect(getSortParameter('license', {}, 'ORT_ID')).toBe(
      '-packageCount,license'
    );
    expect(getSortParameter('expression', {}, 'ORT_ID')).toBe(
      '-packageCount,expression'
    );
    expect(getSortParameter('package', {}, 'ORT_ID')).toBe(
      '-findingCount,identifier'
    );
    expect(getSortParameter('copyright', {}, 'ORT_ID')).toBe('identifier,path');
    expect(getFindingsSortParameter('ORT_ID')).toBe('identifier,path');
  });

  it('uses the sorting of the search', () => {
    const search = { sortBy: [{ id: 'findingCount', desc: false }] };

    expect(getSorting('license', search)).toEqual(search.sortBy);
    expect(getSortParameter('license', search, 'ORT_ID')).toBe('findingCount');
  });

  it('ignores a sorting that the table does not support', () => {
    const search = { sortBy: [{ id: 'packageCount', desc: true }] };

    expect(getSortParameter('package', search, 'ORT_ID')).toBe(
      '-findingCount,identifier'
    );
  });
});

describe('package URLs', () => {
  const identifier = {
    type: 'Maven',
    namespace: 'com.example',
    name: 'lib',
    version: '1.0',
  };
  const purl = 'pkg:maven/com.example/lib@1.0';

  it('sorts by the package URL instead of the identifier if package URLs are shown', () => {
    expect(getSortParameter('package', {}, 'PURL')).toBe('-findingCount,purl');
    expect(getSortParameter('copyright', {}, 'PURL')).toBe('purl,path');
    expect(getFindingsSortParameter('PURL')).toBe('purl,path');
    expect(
      getSortParameter(
        'package',
        { sortBy: [{ id: 'identifier', desc: true }] },
        'PURL'
      )
    ).toBe('-purl');
  });

  it('shows the package URL of a package if package URLs are shown', () => {
    expect(getDisplayId({ identifier, purl }, 'PURL')).toBe(purl);
    expect(getDisplayId({ identifier, purl }, 'ORT_ID')).toBe(
      'Maven:com.example:lib:1.0'
    );
  });

  it('shows the identifier of a project, which has no package URL', () => {
    expect(getDisplayId({ identifier, purl: null }, 'PURL')).toBe(
      'Maven:com.example:lib:1.0'
    );
  });
});

describe('the filter for projects and packages', () => {
  it('is not set by default', () => {
    expect(getLicenseFindingFilters({}, true).isProject).toBeUndefined();
    expect(getCopyrightFindingFilters({}, true).isProject).toBeUndefined();
  });

  it('is set for the license and the copyright findings', () => {
    expect(
      getLicenseFindingFilters({ subject: 'project' }, true).isProject
    ).toBe(true);
    expect(
      getCopyrightFindingFilters({ subject: 'package' }, false).isProject
    ).toBe(false);
  });
});

describe('the filter for the scanner', () => {
  it('is not set by default', () => {
    expect(getLicenseFindingFilters({}, true).scanner).toBeUndefined();
    expect(getCopyrightFindingFilters({}, true).scanner).toBeUndefined();
  });

  it('is set for the license and the copyright findings', () => {
    const search = { scanner: 'ScanCode' };

    expect(getLicenseFindingFilters(search, false).scanner).toBe('ScanCode');
    expect(getCopyrightFindingFilters(search, false).scanner).toBe('ScanCode');
  });
});

describe('paging', () => {
  it('requests the first page by default', () => {
    expect(getPaging(undefined, 10)).toEqual({ limit: 10, offset: 0 });
  });

  it('requests the selected page', () => {
    expect(getPaging(3, 20)).toEqual({ limit: 20, offset: 40 });
  });
});

describe('finding choices', () => {
  it('finds the choice for exactly its statuses, in any order', () => {
    expect(
      getFindingChoice(LICENSE_FINDING_CHOICES, [
        'REMOVED',
        'CURATED',
        'EXCLUDED',
      ])?.value
    ).toBe('changed');
    expect(
      getFindingChoice(COPYRIGHT_FINDING_CHOICES, ['GARBAGE', 'UNMATCHED'])
        ?.value
    ).toBe('missing');
  });

  it('finds no choice for any other mix of statuses', () => {
    expect(
      getFindingChoice(LICENSE_FINDING_CHOICES, ['INCLUDED', 'REMOVED'])
    ).toBeUndefined();
    expect(
      getFindingChoice(LICENSE_FINDING_CHOICES, ['CURATED', 'EXCLUDED'])
    ).toBeUndefined();
  });
});

describe('presets', () => {
  const categories = ['copyleft-LGPL', 'copyleft-strong', 'permissive'];
  const copyleft = PRESETS.find((preset) => preset.key === 'copyleft')!;

  it('selects the categories of copyleft licenses by their names', () => {
    expect(getCopyleftCategories(categories)).toEqual([
      'copyleft-LGPL',
      'copyleft-strong',
    ]);
    expect(getCopyleftCategories(['Weak-Copyleft', 'permissive'])).toEqual([
      'Weak-Copyleft',
    ]);
  });

  it('leaves out a preset of categories the run lacks', () => {
    expect(getPresets(categories).map((preset) => preset.key)).not.toContain(
      'non-open-source'
    );
    expect(
      getPresets([...categories, 'source-available']).map(
        (preset) => preset.key
      )
    ).toContain('non-open-source');
  });

  it('finds the preset whose filters are applied, keeping the other filters', () => {
    const search = applyPreset(
      { scanner: 'ScanCode', license: 'MIT', uncategorized: true },
      copyleft,
      categories
    );

    expect(search).toMatchObject({ scanner: 'ScanCode', tab: 'license' });
    expect(search.license).toBeUndefined();
    expect(search.uncategorized).toBeUndefined();
    expect(getActivePreset(search, categories)?.key).toBe('copyleft');
  });

  it('finds a preset only on the tabs its filters apply to', () => {
    const search = applyPreset({}, copyleft, categories);

    expect(
      getActivePreset({ ...search, tab: 'expression' }, categories)?.key
    ).toBe('copyleft');
    expect(
      getActivePreset({ ...search, tab: 'copyright' }, categories)
    ).toBeUndefined();

    const missingCopyrights = PRESETS.find(
      (preset) => preset.key === 'missing-copyrights'
    )!;
    const copyrightSearch = applyPreset({}, missingCopyrights, categories);

    expect(getActivePreset(copyrightSearch, categories)?.key).toBe(
      'missing-copyrights'
    );
    expect(
      getActivePreset({ ...copyrightSearch, tab: 'license' }, categories)
    ).toBeUndefined();
  });

  it('finds no preset if another filter of the questions is set', () => {
    const search = applyPreset({}, copyleft, categories);

    expect(
      getActivePreset(
        { ...search, categories: [...search.categories!, 'permissive'] },
        categories
      )
    ).toBeUndefined();
    expect(getActivePreset({}, categories)).toBeUndefined();
  });
});

describe('license expression tokens', () => {
  it('splits an expression into licenses and operators', () => {
    expect(tokenizeExpression('(Apache-2.0 OR MIT) AND BSD-3-Clause')).toEqual([
      { kind: 'operator', text: '(' },
      { kind: 'license', text: 'Apache-2.0', notChosen: false },
      { kind: 'operator', text: 'OR' },
      { kind: 'license', text: 'MIT', notChosen: false },
      { kind: 'operator', text: ')' },
      { kind: 'operator', text: 'AND' },
      { kind: 'license', text: 'BSD-3-Clause', notChosen: false },
    ]);
  });

  it('marks the licenses that were not chosen', () => {
    expect(tokenizeExpression('Apache-2.0 OR MIT', ['Apache-2.0'])).toEqual([
      { kind: 'license', text: 'Apache-2.0', notChosen: true },
      { kind: 'operator', text: 'OR' },
      { kind: 'license', text: 'MIT', notChosen: false },
    ]);
  });

  it('keeps a license with an exception together', () => {
    expect(
      tokenizeExpression('GPL-2.0-only WITH Classpath-exception-2.0 OR MIT')
    ).toEqual([
      {
        kind: 'license',
        text: 'GPL-2.0-only WITH Classpath-exception-2.0',
        notChosen: false,
      },
      { kind: 'operator', text: 'OR' },
      { kind: 'license', text: 'MIT', notChosen: false },
    ]);
  });
});
