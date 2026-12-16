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

import { createContext, useContext } from 'react';

/**
 * A request to show the form field at `path`, for example when its error is picked from a list
 * of errors. A field can be hidden in a closed disclosure, which then opens. Each request has a
 * new `id`, so that the same field can be asked for again.
 */
export type RevealFieldRequest = { path: string; id: number };

export const RevealFieldContext = createContext<RevealFieldRequest | null>(
  null
);

/**
 * The latest request to show a field at or below one of the given form paths, with the path of
 * the field relative to the matching one.
 */
export const useRevealFieldRequest = (
  paths: readonly (string | undefined)[]
) => {
  const request = useContext(RevealFieldContext);
  if (!request) return undefined;
  for (const path of paths) {
    if (path === undefined) continue;
    if (request.path === path) return { id: request.id, subpath: '' };
    if (request.path.startsWith(`${path}.`)) {
      return { id: request.id, subpath: request.path.slice(path.length + 1) };
    }
  }
  return undefined;
};
