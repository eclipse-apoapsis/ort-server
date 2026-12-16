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

import type { PreconfiguredPluginDescriptor } from '@/api';
import type { IncludeExcludeType } from './includes-excludes';

// One-line summaries of the current values of the sections of the run form.

/** Format a count with the singular or plural form of a noun, for example "1 parameter". */
export const pluralize = (
  count: number,
  singular: string,
  plural = `${singular}s`
) => `${count} ${count === 1 ? singular : plural}`;

/** Join the non-empty parts of a summary. */
const joinParts = (parts: (string | false | undefined)[]) =>
  parts.filter(Boolean).join(' · ');

/** Join the display names of the selected plugins, or return `empty` if none is selected. */
export const summarizePlugins = (
  selectedIds: readonly string[] | undefined,
  plugins: readonly PreconfiguredPluginDescriptor[],
  empty: string
) =>
  selectedIds && selectedIds.length > 0
    ? selectedIds
        .map(
          (id) => plugins.find((plugin) => plugin.id === id)?.displayName || id
        )
        .join(', ')
    : empty;

export const summarizeSource = ({
  revision,
  path,
  jobConfigContext,
  ruleSet,
}: {
  revision?: string;
  path?: string;
  jobConfigContext?: string;
  ruleSet?: string;
}) =>
  joinParts([
    revision || 'Default branch',
    path && `Path ${path}`,
    jobConfigContext && `Context ${jobConfigContext}`,
    ruleSet && `Rule set ${ruleSet}`,
  ]);

/** Name up to three keys of a list of key and value pairs, or else count them. */
export const summarizeKeyValues = (
  rows: readonly { key?: string }[] | undefined,
  noun: string
) => {
  if (!rows || rows.length === 0) return `No ${noun}s`;
  const keys = rows.map((row) => row.key).filter(Boolean);
  return keys.length > 0 && keys.length <= 3
    ? keys.join(', ')
    : pluralize(rows.length, noun);
};

/** Count the scope and path includes and excludes, for example "2 scope excludes · 1 path include". */
export const summarizeIncludesExcludes = (
  scopes: readonly { type: IncludeExcludeType }[] | undefined,
  paths: readonly { type: IncludeExcludeType }[] | undefined
) => {
  const count = (
    entries: readonly { type: IncludeExcludeType }[] | undefined,
    noun: string,
    type: IncludeExcludeType
  ) => {
    const matching = (entries ?? []).filter((entry) => entry.type === type);
    return matching.length > 0 && pluralize(matching.length, `${noun} ${type}`);
  };

  return (
    joinParts([
      count(scopes, 'scope', 'exclude'),
      count(scopes, 'scope', 'include'),
      count(paths, 'path', 'exclude'),
      count(paths, 'path', 'include'),
    ]) || 'Everything included'
  );
};

export const summarizeAnalyzer = ({
  packageManagers,
  packageCurationProviders,
  environmentVariables,
}: {
  packageManagers?: readonly string[];
  packageCurationProviders?: readonly string[];
  environmentVariables?: readonly unknown[];
}) =>
  joinParts([
    pluralize(packageManagers?.length ?? 0, 'package manager'),
    (packageCurationProviders?.length ?? 0) > 0 &&
      pluralize(packageCurationProviders!.length, 'curation provider'),
    (environmentVariables?.length ?? 0) > 0 &&
      pluralize(environmentVariables!.length, 'environment variable'),
  ]);

export const summarizeNotifier = (
  recipientAddresses: readonly { email?: string }[] | undefined
) => {
  const emails = (recipientAddresses ?? [])
    .map((recipient) => recipient.email)
    .filter(Boolean);
  if (emails.length === 0) return 'No recipients';
  return emails.length <= 2
    ? emails.join(', ')
    : pluralize(emails.length, 'recipient');
};
