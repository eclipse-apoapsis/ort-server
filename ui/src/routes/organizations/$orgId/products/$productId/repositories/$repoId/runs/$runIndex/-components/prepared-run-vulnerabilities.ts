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
  getRunVulnerabilities,
  type GetRunVulnerabilitiesData,
  type Options,
  type PagedResponseVulnerabilityWithDetails,
} from '@/api';
import { getRunVulnerabilitiesQueryKey } from '@/api/@tanstack/react-query.gen';
import {
  preparedDataRetryOptions,
  requestPreparedData,
} from '@/lib/prepared-data';

/**
 * Query options for the vulnerabilities of a run. The server prepares the vulnerabilities when they are requested for
 * the first time. With the `Prefer: respond-async` header, it answers with `202 Accepted` until they are ready instead
 * of keeping the request open for a long time, so the request is repeated until then.
 */
export const getPreparedRunVulnerabilitiesOptions = (
  options: Options<GetRunVulnerabilitiesData>
) =>
  queryOptions({
    queryKey: getRunVulnerabilitiesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunVulnerabilities({
            ...options,
            ...queryKey[0],
            headers: { Prefer: 'respond-async' },
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseVulnerabilityWithDetails;
    },
    ...preparedDataRetryOptions,
  });
