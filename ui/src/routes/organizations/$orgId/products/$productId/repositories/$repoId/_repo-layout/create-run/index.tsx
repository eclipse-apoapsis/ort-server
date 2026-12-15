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

import { useQuery } from '@tanstack/react-query';
import { createFileRoute } from '@tanstack/react-router';
import { useEffect, useState } from 'react';
import { z } from 'zod';

import type { PostRepositoryRun } from '@/api';
import { getAvailableRepositorySecrets, getRepositoryRun } from '@/api/sdk.gen';
import { withRepositoryPermission } from '@/components/authorization';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator';
import {
  createRunDefaultPluginsOptions,
  createRunPluginsOptions,
  useCreateRunPlugins,
} from '@/hooks/use-create-run-plugins';
import { useStartRun } from '@/hooks/use-start-run';
import { useUser } from '@/hooks/use-user.ts';
import { toast, toastError } from '@/lib/toast';
import {
  analyzedRunProjectsOptions,
  type AnalyzedRunProjects,
} from './-components/analyzed-run-projects';
import { CreateRunForm } from './-components/create-run-form';
import { getProjectSuggestions } from './-components/project-suggestions';

const selectProjectSuggestions = (projects: AnalyzedRunProjects | null) =>
  projects && getProjectSuggestions(projects);

const CreateRunPage = () => {
  const params = Route.useParams();
  const { ortRun, secrets } = Route.useLoaderData();
  const isSuperuser = useUser().isSuperuser || false;
  const permissions = Route.useRouteContext().permissions;

  // The config context influences which plugins are available for the
  // repository. It is initialized from the run being rerun (if any) and can be
  // changed via the corresponding form field, which reloads the plugins.
  const [configContext, setConfigContext] = useState(
    ortRun?.data?.jobConfigContext ?? ''
  );

  const {
    plugins,
    defaultPlugins,
    pluginsLoading,
    pluginsLoadFailed,
    pluginsError,
    defaultPluginsError,
  } = useCreateRunPlugins(Number.parseInt(params.repoId), configContext);

  // The suggestions for includes and excludes work without the projects, so a failure to load
  // them only leaves out the suggestions based on them.
  const projectSuggestions = useQuery({
    ...analyzedRunProjectsOptions(
      Number.parseInt(params.repoId),
      ortRun?.data ?? null
    ),
    select: selectProjectSuggestions,
  });

  useEffect(() => {
    if (pluginsError) toastError('Unable to load plugins', pluginsError);
  }, [pluginsError]);

  useEffect(() => {
    if (defaultPluginsError)
      toastError('Unable to load default plugins', defaultPluginsError);
  }, [defaultPluginsError]);

  const { startRun, isStarting, isLoading, loadError } = useStartRun({
    ...params,
    onStarted() {
      toast.info('Create Run', {
        description: 'New run created successfully for this repository.',
      });
    },
    onError(error) {
      toastError(error.message, error);
    },
  });

  const submitRun = async (payload: PostRepositoryRun) => {
    await startRun(payload);
  };

  if (loadError) {
    return <LoadError what='the run form' error={loadError} />;
  }

  if (isLoading) {
    return <LoadingIndicator />;
  }

  return (
    <CreateRunForm
      defaultPlugins={defaultPlugins}
      isSubmitting={isStarting}
      isSuperuser={isSuperuser}
      onConfigContextChange={setConfigContext}
      onSubmit={submitRun}
      permissions={permissions}
      plugins={plugins}
      pluginsLoading={pluginsLoading}
      pluginsLoadFailed={pluginsLoadFailed}
      projectSuggestions={projectSuggestions.data}
      projectSuggestionsLoading={projectSuggestions.isPending}
      rerun={ortRun?.data ?? null}
      secrets={secrets.data ?? []}
    />
  );
};

const rerunIndexSchema = z.object({
  rerunIndex: z.number().optional(),
});

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/'
)({
  // This is used to access the search params in the loader.
  // As search params, we use the index of the ORT run on which this run will be based.
  loaderDeps: ({ search: { rerunIndex } }) => ({ rerunIndex }),
  // The loader fetches the ORT Run that is being rerun.
  // It is important to notice that if no rerunIndex is provided to this route,
  // the query will not be run. This corresponds to the "New run" case, where a new
  // ORT Run is created from scratch, using all defaults.
  loader: async ({ params, deps: { rerunIndex }, context }) => {
    const repositoryId = Number.parseInt(params.repoId);
    const ortRun =
      rerunIndex !== undefined
        ? await getRepositoryRun({
            path: { repositoryId, ortRunIndex: rerunIndex },
          })
        : null;

    // Start loading the plugins and the default plugins without blocking the
    // page. For reruns, use the original run's config context for the initial
    // fetch.
    const configContext = ortRun?.data?.jobConfigContext || undefined;
    void context.queryClient.prefetchQuery(
      createRunPluginsOptions(repositoryId, configContext)
    );
    void context.queryClient.prefetchQuery(
      createRunDefaultPluginsOptions(repositoryId, configContext)
    );
    // Also start loading the projects that the suggestions for includes and excludes are based on.
    void context.queryClient.prefetchQuery(
      analyzedRunProjectsOptions(repositoryId, ortRun?.data ?? null)
    );

    const secrets = await getAvailableRepositorySecrets({
      path: { repositoryId },
    });

    return { ortRun, secrets };
  },
  component: withRepositoryPermission('TRIGGER_ORT_RUN', CreateRunPage),
  validateSearch: rerunIndexSchema,
});
