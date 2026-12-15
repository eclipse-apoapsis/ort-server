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

import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useNavigate } from '@tanstack/react-router';

import type { OrtRun, PostRepositoryRun } from '@/api';
import {
  getOrganizationOptions,
  getProductOptions,
  getRepositoryOptions,
  postRepositoryRunMutation,
} from '@/api/@tanstack/react-query.gen';
import { ApiError } from '@/lib/api-error';
import { runCreated } from '@/lib/entity-cache';
import { buildRecentRun, useHomeRecentRunActions } from '@/providers/home-data';

type UseStartRunOptions = {
  orgId: string;
  productId: string;
  repoId: string;
  /** Whether to load the organization, product and repository that a started run is recorded with. */
  enabled?: boolean;
  /** Called after the new run has been recorded and opened. */
  onStarted?: (run: OrtRun) => void;
  onError?: (error: ApiError) => void;
};

/**
 * Start runs of a repository. A started run is recorded among the recent runs of the home page,
 * the cached runs of the repository are refreshed, and the new run is opened.
 */
export function useStartRun({
  orgId,
  productId,
  repoId,
  enabled = true,
  onStarted,
  onError,
}: UseStartRunOptions) {
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const { recordRecentRun } = useHomeRecentRunActions();
  const repositoryId = Number.parseInt(repoId);

  const organization = useQuery({
    ...getOrganizationOptions({
      path: { organizationId: Number.parseInt(orgId) },
    }),
    enabled,
  });

  const product = useQuery({
    ...getProductOptions({
      path: { productId: Number.parseInt(productId) },
    }),
    enabled,
  });

  const repository = useQuery({
    ...getRepositoryOptions({ path: { repositoryId } }),
    enabled,
  });

  const mutation = useMutation({
    ...postRepositoryRunMutation(),
    onSuccess(run) {
      if (organization.data && product.data && repository.data) {
        recordRecentRun(
          buildRecentRun(organization.data, product.data, repository.data, run)
        );
      }

      runCreated(queryClient, run.repositoryId);
      navigate({
        to: '/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex',
        params: { orgId, productId, repoId, runIndex: run.index.toString() },
      });
      onStarted?.(run);
    },
    onError(error: ApiError) {
      onError?.(error);
    },
  });

  return {
    startRun: (payload: PostRepositoryRun) =>
      mutation.mutateAsync({ path: { repositoryId }, body: payload }),
    isStarting: mutation.isPending,
    isLoading:
      organization.isPending || product.isPending || repository.isPending,
    // Only a failed first load is an error of the form. A failed later reload keeps the loaded
    // data, and with it the form and the changes in it.
    loadError: [organization, product, repository].find(
      (query) => query.isLoadingError
    )?.error,
  };
}
