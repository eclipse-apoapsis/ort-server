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
import { describe, expect, it } from 'vitest';

import { StatisticsCard } from '@/components/statistics-card';
import { TooltipProvider } from '@/components/ui/tooltip';

const renderFigure = (props: Parameters<typeof StatisticsCard>[0]) =>
  render(
    <TooltipProvider>
      <StatisticsCard {...props} />
    </TooltipProvider>
  );

describe('StatisticsCard', () => {
  it('spells out severities most severe first', () => {
    renderFigure({
      title: 'Issues',
      value: 3,
      counts: [
        { key: 'HINT', count: 0, color: 'bg-muted-foreground' },
        { key: 'WARNING', count: 2, color: 'bg-warn-fill' },
        { key: 'ERROR', count: 1, color: 'bg-err' },
      ],
    });

    expect(screen.getByText('1 error · 2 warnings')).toBeInTheDocument();
  });

  it('keeps other keys in their order', () => {
    renderFigure({
      title: 'Packages',
      value: 1362,
      counts: [
        { key: 'Maven', count: 1160, color: 'bg-foreground' },
        { key: 'NPM', count: 202, color: 'bg-foreground/60' },
      ],
    });

    expect(screen.getByText('Maven 1160 · NPM 202')).toBeInTheDocument();
  });

  it('notes how many of the total are unresolved', () => {
    renderFigure({ title: 'Vulnerabilities', value: 12, total: 40 });

    expect(screen.getByText(/unresolved/)).toHaveTextContent(
      'unresolved of 40'
    );
  });

  it('notes only that all are unresolved when none are resolved', () => {
    renderFigure({ title: 'Vulnerabilities', value: 12, total: 12 });

    expect(screen.getByText(/unresolved/)).toHaveTextContent(/^unresolved$/);
  });
});
