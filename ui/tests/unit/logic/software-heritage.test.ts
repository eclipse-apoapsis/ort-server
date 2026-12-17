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

import { expect, it } from 'vitest';

import { buildSwhContentUrl } from '@/lib/software-heritage';

it('builds the URL of a file from the Git blob ID of its content', () => {
  const sha1git = '8baef1b4abc478178b004d62031cf7fe6db6f903';

  expect(buildSwhContentUrl(sha1git, 'src/main.ts', 10, 20)).toBe(
    `https://archive.softwareheritage.org/browse/content/sha1_git:${sha1git}/?path=src%2Fmain.ts#L10-L20`
  );
  expect(buildSwhContentUrl(sha1git, 'LICENSE', 3, 3)).toBe(
    `https://archive.softwareheritage.org/browse/content/sha1_git:${sha1git}/?path=LICENSE#L3`
  );
});
