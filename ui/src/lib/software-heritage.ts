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

const SWH_BROWSE_BASE = 'https://archive.softwareheritage.org/browse/content/';

const formatLineFragment = (startLine: number, endLine: number) =>
  startLine === endLine ? `L${startLine}` : `L${startLine}-L${endLine}`;

/**
 * Build a Software Heritage browse URL for the line range of the file with
 * the given `sha1git`, which is the Git blob ID of its content. This
 * identifies the content independently of where it was archived from, so it
 * works for all files Software Heritage has archived. The `path` is only used
 * to show the name of the file.
 */
export function buildSwhContentUrl(
  sha1git: string,
  path: string,
  startLine: number,
  endLine: number
): string {
  const params = new URLSearchParams({ path });

  return `${SWH_BROWSE_BASE}sha1_git:${sha1git}/?${params.toString()}#${formatLineFragment(startLine, endLine)}`;
}
