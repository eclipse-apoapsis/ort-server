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

import { toJsxRuntime } from 'hast-util-to-jsx-runtime';
import { useEffect, useState, type ReactNode } from 'react';
import { Fragment, jsx, jsxs } from 'react/jsx-runtime';
import type { HighlighterCore } from 'shiki/core';

/** A language that the highlighter knows. */
export type HighlightLanguage = 'json';

let highlighterPromise: Promise<HighlighterCore> | undefined;

// Load the highlighter on first use, with only the languages and themes that the UI uses.
const loadHighlighter = () => {
  highlighterPromise ??= (async () => {
    const [{ createHighlighterCore }, { createJavaScriptRegexEngine }] =
      await Promise.all([
        import('shiki/core'),
        import('shiki/engine/javascript'),
      ]);

    return createHighlighterCore({
      themes: [
        import('shiki/themes/light-plus.mjs'),
        import('shiki/themes/dark-plus.mjs'),
      ],
      langs: [import('shiki/langs/json.mjs')],
      engine: createJavaScriptRegexEngine(),
    });
  })();

  return highlighterPromise;
};

/**
 * Return a function that highlights code as a `pre` element, or `undefined` while the
 * highlighter loads or if it cannot be loaded. Each token carries the colors of a light and a
 * dark theme, which `globals.css` chooses between.
 */
export const useHighlighter = () => {
  const [highlighter, setHighlighter] = useState<HighlighterCore>();

  useEffect(() => {
    let mounted = true;

    loadHighlighter().then(
      (loaded) => mounted && setHighlighter(loaded),
      // Without the highlighter the code is shown as plain text.
      () => {}
    );

    return () => {
      mounted = false;
    };
  }, []);

  if (!highlighter) return undefined;

  return (code: string, lang: HighlightLanguage): ReactNode =>
    toJsxRuntime(
      highlighter.codeToHast(code, {
        lang,
        themes: { light: 'light-plus', dark: 'dark-plus' },
        defaultColor: false,
        // The element around the code is the one that scrolls and takes the focus.
        tabindex: false,
      }),
      { Fragment, jsx, jsxs }
    );
};
