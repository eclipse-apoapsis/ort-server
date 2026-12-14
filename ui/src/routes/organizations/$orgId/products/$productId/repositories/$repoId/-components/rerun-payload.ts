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

import type { OrtRun, PostRepositoryRun } from '@/api';
import { runToPayload } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex/config/-components/run-payload';

const withoutKeepAliveWorker = <T extends { keepAliveWorker?: boolean }>(
  config: T | null | undefined
) => config && { ...config, keepAliveWorker: undefined };

/**
 * The request that starts the run again, on the latest commit of its revision or, with
 * `onSameCommit`, on the commit the run resolved. Only superusers may keep workers alive, so the
 * options for that are left out for other users.
 */
export const rerunPayload = (
  run: OrtRun,
  onSameCommit: boolean,
  isSuperuser: boolean
): PostRepositoryRun => {
  const payload = runToPayload(run);
  const revision =
    onSameCommit && run.resolvedRevision ? run.resolvedRevision : run.revision;

  if (isSuperuser) return { ...payload, revision };

  const { analyzer, advisor, scanner, evaluator, reporter, notifier } =
    payload.jobConfigs;

  return {
    ...payload,
    revision,
    jobConfigs: {
      ...payload.jobConfigs,
      analyzer: analyzer && {
        ...analyzer,
        keepAliveWorker: undefined,
        keepAlivePhases: undefined,
      },
      advisor: withoutKeepAliveWorker(advisor),
      scanner: withoutKeepAliveWorker(scanner),
      evaluator: withoutKeepAliveWorker(evaluator),
      reporter: withoutKeepAliveWorker(reporter),
      notifier: withoutKeepAliveWorker(notifier),
    },
  };
};
