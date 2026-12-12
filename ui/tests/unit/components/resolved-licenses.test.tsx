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
// @vitest-environment jsdom

import { render, screen } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';

import {
  AppliedLicenseChoices,
  EffectiveLicense,
} from '@/components/licenses/resolved-licenses';

vi.mock('@/components/licenses/spdx-expression-badge-group', () => ({
  SpdxExpressionBadgeGroup: ({ expression }: { expression: string }) => (
    <span data-testid='badge'>{expression}</span>
  ),
}));

describe('EffectiveLicense', () => {
  it('shows the effective license', () => {
    render(
      <EffectiveLicense
        resolvedLicenses={{ effectiveLicense: 'Apache-2.0 AND MIT' }}
      />
    );

    expect(screen.getByText('Effective License:')).toBeVisible();
    expect(screen.getByTestId('badge')).toHaveTextContent('Apache-2.0 AND MIT');
  });

  it('shows that an item without licenses has no effective license', () => {
    render(<EffectiveLicense resolvedLicenses={{}} />);

    expect(screen.queryByTestId('badge')).not.toBeInTheDocument();
    expect(screen.getByText('None')).toBeVisible();
  });

  it('shows that the effective license of an item with licenses was not determined', () => {
    render(
      <EffectiveLicense
        resolvedLicenses={{ declaredLicense: 'MIT OR Apache-2.0' }}
      />
    );

    expect(screen.queryByTestId('badge')).not.toBeInTheDocument();
    expect(screen.getByText('Not determined')).toBeVisible();
  });
});

describe('AppliedLicenseChoices', () => {
  it('shows the applied license choices in their order', () => {
    render(
      <AppliedLicenseChoices
        choices={[
          {
            given: 'MIT OR Apache-2.0',
            choice: 'MIT',
            comment: 'A comment.',
            source: 'PACKAGE',
          },
          { choice: 'BSD-3-Clause', source: 'REPOSITORY' },
        ]}
      />
    );

    const [first, second] = screen.getAllByRole('listitem');

    expect(first).toHaveTextContent(
      'MIT OR Apache-2.0→MIT(configured for this item)A comment.'
    );
    expect(second).toHaveTextContent(
      'BSD-3-Clause(configured for the repository)'
    );
  });
});
