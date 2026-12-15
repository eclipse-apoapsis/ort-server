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

import { keepPreviousData, queryOptions } from '@tanstack/react-query';

import type {
  GetRunCopyrightFindingsData,
  GetRunDetectedLicenseExpressionSummariesData,
  GetRunDetectedLicensePackageSummariesData,
  GetRunDetectedLicenseSummariesData,
  GetRunLicenseFindingsData,
  Options,
  PagedResponseDetectedCopyrightFinding,
  PagedResponseDetectedLicenseExpressionSummary,
  PagedResponseDetectedLicenseFinding,
  PagedResponseDetectedLicensePackageSummary,
  PagedResponseDetectedLicenseSummary,
} from '@/api';
import {
  getRunCopyrightFindingsQueryKey,
  getRunDetectedLicenseExpressionSummariesQueryKey,
  getRunDetectedLicensePackageSummariesQueryKey,
  getRunDetectedLicenseSummariesQueryKey,
  getRunLicenseFindingsQueryKey,
} from '@/api/@tanstack/react-query.gen';
import {
  getRunCopyrightFindings,
  getRunDetectedLicenseExpressionSummaries,
  getRunDetectedLicensePackageSummaries,
  getRunDetectedLicenseSummaries,
  getRunLicenseFindings,
} from '@/api/sdk.gen';
import {
  preparedDataRetryOptions,
  requestPreparedData,
} from '@/lib/prepared-data';

/*
 * Query options for the detected licenses of a run. The server prepares them when they are requested for the first
 * time. With the `Prefer: respond-async` header, it answers with `202 Accepted` until they are ready instead of keeping
 * the request open for a long time, so the request is repeated until then. While other filters are loaded, the previous
 * data stays visible.
 */

const preparedOptions = {
  ...preparedDataRetryOptions,
  placeholderData: keepPreviousData,
};

const headers = { Prefer: 'respond-async' };

export const getPreparedLicenseSummariesOptions = (
  options: Options<GetRunDetectedLicenseSummariesData>
) =>
  queryOptions({
    queryKey: getRunDetectedLicenseSummariesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunDetectedLicenseSummaries({
            ...options,
            ...queryKey[0],
            headers,
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedLicenseSummary;
    },
    ...preparedOptions,
  });

export const getPreparedExpressionSummariesOptions = (
  options: Options<GetRunDetectedLicenseExpressionSummariesData>
) =>
  queryOptions({
    queryKey: getRunDetectedLicenseExpressionSummariesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunDetectedLicenseExpressionSummaries({
            ...options,
            ...queryKey[0],
            headers,
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedLicenseExpressionSummary;
    },
    ...preparedOptions,
  });

export const getPreparedPackageSummariesOptions = (
  options: Options<GetRunDetectedLicensePackageSummariesData>
) =>
  queryOptions({
    queryKey: getRunDetectedLicensePackageSummariesQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunDetectedLicensePackageSummaries({
            ...options,
            ...queryKey[0],
            headers,
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedLicensePackageSummary;
    },
    ...preparedOptions,
  });

export const getPreparedLicenseFindingsOptions = (
  options: Options<GetRunLicenseFindingsData>
) =>
  queryOptions({
    queryKey: getRunLicenseFindingsQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunLicenseFindings({
            ...options,
            ...queryKey[0],
            headers,
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedLicenseFinding;
    },
    ...preparedOptions,
  });

export const getPreparedCopyrightFindingsOptions = (
  options: Options<GetRunCopyrightFindingsData>
) =>
  queryOptions({
    queryKey: getRunCopyrightFindingsQueryKey(options),
    queryFn: async ({ queryKey, signal }) => {
      const response = await requestPreparedData(
        () =>
          getRunCopyrightFindings({
            ...options,
            ...queryKey[0],
            headers,
            signal,
            throwOnError: true,
          }),
        signal
      );
      return response.data as PagedResponseDetectedCopyrightFinding;
    },
    ...preparedOptions,
  });
