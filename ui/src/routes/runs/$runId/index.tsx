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
import { AxiosError } from 'axios';

import { getRun } from '@/api';
import { NotFoundPage } from '@/components/error-component';
import { NotFoundError } from '@/components/not-found-error';

export const Route = createFileRoute('/runs/$runId/')({
  beforeLoad: async ({ params }) => {
    const ortRun = await getRun({
      path: { runId: Number.parseInt(params.runId) },
      throwOnError: true,
    }).then(
      ({ data }) => data,
      (error) => {
        // Only a missing run is not found; any other failure goes to the error page.
        if (error instanceof AxiosError && error.status === 404) {
          throw new NotFoundError(params.runId);
        }
        throw error;
      }
    );

    throw redirect({
      to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
      params: {
        orgId: ortRun.organizationId.toString(),
        productId: ortRun.productId.toString(),
        repoId: ortRun.repositoryId.toString(),
        runIndex: ortRun.index.toString(),
      },
    });
  },
  errorComponent: ({ error }) => {
    if (error instanceof NotFoundError) {
      return (
        <NotFoundPage
          description={`There is no run with ID ${error.message}.`}
        />
      );
    }

    throw error;
  },
});
