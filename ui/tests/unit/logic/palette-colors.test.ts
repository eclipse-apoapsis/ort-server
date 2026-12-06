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

// Every color in the UI comes from a theme token, so a fixed Tailwind palette color is a mistake.
// Palette hues need a shade number, which keeps tokens such as `bg-neutral-soft` out of the match.
const PALETTE_COLOR =
  /(?<![\w-])(?:[\w-]+:|\[[^\]]*\]:)*(?:bg|text|border|fill|stroke|ring|outline|decoration|divide|from|via|to|accent|caret|shadow)-(?:(?:red|orange|amber|yellow|lime|green|emerald|teal|cyan|sky|blue|indigo|violet|purple|fuchsia|pink|rose|slate|gray|zinc|neutral|stone)-\d{2,3}|black|white)(?:\/\d+)?(?![\w-])/g;

// The overlays behind dialogs, sheets and the rail drawer darken whatever is behind them in
// both modes.
const ALLOWED = new Set(['bg-black/50', 'bg-black/40']);

const sources = import.meta.glob<string>(
  ['/src/**/*.{ts,tsx}', '!/src/api/**', '!/src/routeTree.gen.ts'],
  { query: '?raw', import: 'default', eager: true }
);

describe('UI source', () => {
  it('uses no fixed Tailwind palette colors', () => {
    const found = Object.entries(sources).flatMap(([file, source]) =>
      source.split('\n').flatMap((line, index) =>
        [...line.matchAll(PALETTE_COLOR)]
          .map(([match]) => match)
          .filter((match) => !ALLOWED.has(match))
          .map((match) => `${file}:${index + 1}: ${match}`)
      )
    );

    expect(Object.keys(sources).length).toBeGreaterThan(100);
    expect(found).toEqual([]);
  });
});
