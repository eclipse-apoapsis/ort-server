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

import { useQuery, useQueryClient } from '@tanstack/react-query';
import { useEffect, useRef } from 'react';

import {
  getRunCopyrightFindingsQueryKey,
  getRunDetectedLicenseExpressionSummariesQueryKey,
  getRunDetectedLicensePackageSummariesQueryKey,
  getRunDetectedLicensesInfoOptions,
  getRunDetectedLicenseSummariesQueryKey,
  getRunLicenseFindingsQueryKey,
} from '@/api/@tanstack/react-query.gen';
import { config } from '@/config';

/** The IDs of the queries for the lists that depend on the state of the detected licenses. */
const listQueryIds = new Set(
  [
    getRunCopyrightFindingsQueryKey,
    getRunDetectedLicenseExpressionSummariesQueryKey,
    getRunDetectedLicensePackageSummariesQueryKey,
    getRunDetectedLicenseSummariesQueryKey,
    getRunLicenseFindingsQueryKey,
  ].map((getQueryKey) => getQueryKey({ path: { runId: 0 } })[0]._id)
);

/**
 * Query the info about the detected licenses of a run and keep it current while the run is active: The scanner makes
 * the findings available, and the evaluator or reporter apply the configuration of the run to them. The info is
 * therefore polled until the run has finished, and the lists that depend on it are read again when its state changes.
 */
export const useDetectedLicensesInfo = (
  runId: number,
  runFinished: boolean
) => {
  const queryClient = useQueryClient();
  const query = useQuery({
    ...getRunDetectedLicensesInfoOptions({ path: { runId } }),
    refetchInterval: runFinished ? false : config.pollInterval,
  });
  const { refetch } = query;
  const state = query.data?.state;

  // A run can finish between two polls: fetch the final info once more, as polling stops.
  const runWasActive = useRef(false);
  useEffect(() => {
    if (!runFinished) {
      runWasActive.current = true;
    } else if (runWasActive.current) {
      runWasActive.current = false;
      void refetch();
    }
  }, [runFinished, refetch]);

  // Not all lists are requested with other filters when the state changes, but all of them have other content.
  const previousState = useRef(state);
  useEffect(() => {
    if (
      previousState.current !== undefined &&
      previousState.current !== state
    ) {
      void queryClient.invalidateQueries({
        predicate: ({ queryKey }) => {
          const key = queryKey[0] as
            { _id?: string; path?: { runId?: number } } | undefined;

          return (
            key?._id !== undefined &&
            listQueryIds.has(key._id) &&
            key.path?.runId === runId
          );
        },
      });
    }

    previousState.current = state;
  }, [queryClient, runId, state]);

  return query;
};
