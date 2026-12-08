/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import js from '@eslint/js';
import tsEslint from '@typescript-eslint/eslint-plugin';
import tsParser from '@typescript-eslint/parser';
import reactHooks from 'eslint-plugin-react-hooks';
import reactRefresh from 'eslint-plugin-react-refresh';
import { defineConfig } from 'eslint/config';
import globals from 'globals';

// A Tailwind class that writes a text size, line height, letter spacing or
// corner by hand, such as `text-[13px]`, `hover:leading-[1.1rem]`,
// `leading-[1.4]`, `rounded-tl-[2px]` or a line height after a font size, as
// in `text-sm/[17px]` or `text-sm/6`. `text-sm/[inherit]` keeps the line
// height of the parent and stays allowed. Classes that read a variable, such
// as `text-(--color-brand)`, and box sizes, such as `w-[13px]`, do not match.
// `\x2f` is a slash, which the selector syntax does not accept inside a
// pattern.
const handWrittenTypeOrShape =
  /(^|[\s:!])-?((text|leading|tracking|rounded(-[a-z]{1,2})?)-\[-?[0-9.]+(px|rem|em)\]|leading-\[[0-9.]+\]|text-(3xs|2xs|xs|sm|md|base|lg|[0-9]?xl)\x2f(?!\[inherit\]))/
    .source;

// A Tailwind class that sets a fixed palette color, such as `bg-blue-500`,
// `hover:text-white` or `border-t-[#fff]`, instead of a color token from the
// theme. Palette hues need a shade number, which keeps tokens such as
// `bg-neutral-soft` out of the match. The overlays behind dialogs, sheets and
// the rail drawer, `bg-black/50` and `bg-black/40`, darken whatever is behind
// them in both modes and stay allowed; the same shades in any other utility do
// not. `\x2f` is a slash, which the selector syntax does not accept inside a
// pattern.
const handWrittenColor =
  /(^|[\s:!])(?!bg-black\x2f[45]0(?![\w-]))(bg|text|border(-[xytrblse])?|fill|stroke|ring(-offset)?|inset-ring|outline|decoration|divide|from|via|to|accent|caret|shadow|inset-shadow|drop-shadow|text-shadow|placeholder)-((red|orange|amber|yellow|lime|green|emerald|teal|cyan|sky|blue|indigo|violet|purple|fuchsia|pink|rose|slate|gray|zinc|neutral|stone)-[0-9]{2,3}(?![\w-])|black(?![\w-])|white(?![\w-])|\[(#|(rgba?|hsla?|hwb|lab|lch|oklab|oklch|color)\())/
    .source;

export default defineConfig([
  {
    ignores: [
      'dist/',
      'coverage/',
      '.eslintrc.cjs',
      'src/api/',
      'src/routeTree.gen.ts',
    ],
  },
  js.configs.recommended,
  ...tsEslint.configs['flat/recommended'],
  reactHooks.configs.flat['recommended-latest'],
  {
    files: ['**/*.ts', '**/*.tsx'],
    languageOptions: {
      globals: {
        ...globals.browser,
      },
      parser: tsParser,
      parserOptions: {
        // Type information is needed by no-unnecessary-condition below.
        // openapi-ts.config.ts is not part of tsconfig.json, so it has to be
        // allowed separately for the project service to accept it.
        projectService: {
          allowDefaultProject: ['openapi-ts.config.ts'],
        },
        tsconfigRootDir: import.meta.dirname,
      },
    },
    plugins: {
      'react-refresh': reactRefresh,
    },
    rules: {
      'react-refresh/only-export-components': [
        'warn',
        {
          allowConstantExport: true,
          extraHOCs: ['createFileRoute', 'createRootRouteWithContext'],
        },
      ],
      'no-console': ['warn'],
      'no-restricted-syntax': [
        'error',
        {
          selector:
            'JSXElement[openingElement.name.name="Link"] JSXElement[openingElement.name.name="Button"]',
          message:
            'Do not nest a Button inside a Link, which renders an anchor. Use <Button asChild><Link …/></Button>.',
        },
        // The selectors cannot see types. They rely on React Hook Form results
        // being named `form`, as they are throughout the UI, and on `watch`
        // being destructured from `useForm()` or `useFormContext()`.
        {
          selector:
            'CallExpression[callee.object.name="form"][callee.property.name="watch"], VariableDeclarator[init.callee.name=/^use(Form|FormContext)$/] > ObjectPattern > Property[key.name="watch"]',
          message:
            'Do not use watch() from React Hook Form. Its value is not seen by React Compiler; use useWatch() instead.',
        },
        // Check string literals and the fixed parts of template literals, which
        // covers JSX attributes, `cn()` arguments and `cva()` variants.
        {
          selector: `Literal[value=/${handWrittenTypeOrShape}/], TemplateElement[value.raw=/${handWrittenTypeOrShape}/]`,
          message:
            'Use a named design token for this length; add one to the theme if the scale has no suitable value.',
        },
        {
          selector: `Literal[value=/${handWrittenColor}/], TemplateElement[value.raw=/${handWrittenColor}/]`,
          message:
            'Use a color token from the theme; add one if no token fits.',
        },
      ],
      // Report conditions that can never change the outcome, such as `?.` on a
      // value that is never nullish, so that the checks that do matter stand
      // out.
      '@typescript-eslint/no-unnecessary-condition': 'error',
      // Report code that React Compiler does not support yet, such as
      // `try … finally`. The compiler would silently skip the whole component.
      'react-hooks/todo': 'error',
    },
  },
]);
