/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { createFileRoute, redirect } from '@tanstack/react-router';

import { getRepositoryRunsOptions } from '@/api/@tanstack/react-query.gen';

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/'
)({
  // Open the runs of the repository, or the form for its first run when it has none. The runs are
  // asked for each time, as a cached answer may predate the first run or the deletion of the last.
  loader: async ({ params, context }) => {
    const runs = await context.queryClient.fetchQuery(
      getRepositoryRunsOptions({
        path: { repositoryId: Number.parseInt(params.repoId) },
        query: { limit: 1, sort: '-index' },
      })
    );

    throw redirect({
      to:
        runs.data.length > 0
          ? '/organizations/$orgId/products/$productId/repositories/$repoId/runs'
          : '/organizations/$orgId/products/$productId/repositories/$repoId/create-run',
      params,
      replace: true,
    });
  },
});
