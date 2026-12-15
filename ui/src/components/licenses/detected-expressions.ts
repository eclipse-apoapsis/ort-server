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

import { queryOptions } from '@tanstack/react-query';

import {
  getRunDetectedLicenseExpressionSummaries,
  type PagedResponseDetectedLicenseExpressionSummary,
} from '@/api';
import { getRunDetectedLicenseExpressionSummariesQueryKey } from '@/api/@tanstack/react-query.gen';
import {
  preparedDataRetryOptions,
  requestPreparedData,
} from '@/lib/prepared-data';

/** The maximum number of license expressions that are shown for a package or project. */
const MAX_EXPRESSIONS = 100;

/**
 * Query options for the license expressions that were detected in the package or project with the ORT `identifier` in
 * the run with the `runId`. Only the findings that ORT uses are regarded, so not those that are excluded by a path
 * exclude or removed by a license finding curation, and curated findings count with the license of the curation.
 *
 * The server prepares the detected licenses when they are requested for the first time. With the `Prefer:
 * respond-async` header, it answers with `202 Accepted` until they are ready instead of keeping the request open for a
 * long time, so the request is repeated until then.
 */
export const getDetectedExpressionsOptions = (
  runId: number,
  identifier: string
) => {
  const options = {
    path: { runId },
    query: {
      identifier,
      status: 'INCLUDED,CURATED',
      sort: 'expression',
      limit: MAX_EXPRESSIONS,
    },
  };

  return queryOptions({
    queryKey: getRunDetectedLicenseExpressionSummariesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunDetectedLicenseExpressionSummaries({
            ...options,
            ...queryKey[0],
            headers: { Prefer: 'respond-async' },
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedLicenseExpressionSummary;
    },
    select: (page) => page.data.map((summary) => summary.expression),
    ...preparedDataRetryOptions,
  });
};
