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

import { useEffect, useRef } from 'react';

type WatchedRun = { id: number; finishedAt?: string | null };

type RunQuery = { refetch: () => unknown; isFetching: boolean };

/**
 * Fetch a query about a run once more when the run finishes. Queries about a run poll only while
 * it runs, and it can finish between two polls, which would leave its last results unfetched.
 * A request still on its way when the run finishes may answer with results from before, so the
 * last fetch waits for it. Only a run that was seen running counts, not another run taking its
 * place.
 */
export const useRefetchWhenFinished = (
  run: WatchedRun | undefined,
  query: RunQuery
) => {
  const runId = run?.id;
  const finished = Boolean(run?.finishedAt);
  const { refetch, isFetching } = query;

  const watched = useRef<{ id: number; running: boolean }>(undefined);
  const pending = useRef(false);

  useEffect(() => {
    if (runId !== watched.current?.id) {
      watched.current =
        runId === undefined ? undefined : { id: runId, running: !finished };
      pending.current = false;
    } else if (watched.current?.running && finished) {
      watched.current.running = false;
      pending.current = true;
    }

    if (pending.current && !isFetching) {
      pending.current = false;
      void refetch();
    }
  }, [runId, finished, isFetching, refetch]);
};
