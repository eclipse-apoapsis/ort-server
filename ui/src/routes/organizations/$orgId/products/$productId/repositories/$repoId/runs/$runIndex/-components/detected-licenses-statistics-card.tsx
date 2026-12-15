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

import { useQuery } from '@tanstack/react-query';

import type { JobStatus } from '@/api';
import { StatisticsCard } from '@/components/statistics-card';
import { isJobFinished, jobStatusTexts } from '@/helpers/job-helpers';
import { getPreparedLicenseSummariesOptions } from '../license-findings/-components/detected-licenses-queries';
import { getLicenseFindingFilters } from '../license-findings/-components/detected-licenses-state';
import { useDetectedLicensesInfo } from '../license-findings/-components/use-detected-licenses-info';

type DetectedLicensesStatisticsCardProps = {
  /** Whether the run has a scanner job. */
  jobIncluded?: boolean;
  /** The status of the scanner job. */
  status: JobStatus | undefined;
  runId: number;
  /** Whether the run has finished. Until then, the evaluator or reporter can still categorize the licenses. */
  runFinished: boolean;
};

const TITLE = 'Detected Licenses';

/** The query parameters to only read how many entries a list has. */
const COUNT_ONLY = { limit: 1 };

const DetectedLicensesStatisticsCardInner = ({
  runId,
  runFinished,
}: Pick<DetectedLicensesStatisticsCardProps, 'runId' | 'runFinished'>) => {
  const path = { runId };
  const { data: info, isError: isInfoError } = useDetectedLicensesInfo(
    runId,
    runFinished
  );
  const available = info !== undefined && info.state !== 'NOT_AVAILABLE';
  const configured = info?.state === 'CONFIGURED';

  // The filters are those that the page for the detected licenses uses by default, so that the numbers match. The
  // queries do not suspend, as the server prepares the detected licenses when they are requested for the first time,
  // and the other figures of the run should not wait for that.
  const filters = getLicenseFindingFilters({}, configured);
  const licenses = useQuery({
    ...getPreparedLicenseSummariesOptions({
      path,
      query: { ...filters, ...COUNT_ONLY },
    }),
    enabled: available,
  });
  const uncategorized = useQuery({
    ...getPreparedLicenseSummariesOptions({
      path,
      query: { ...filters, uncategorized: true, ...COUNT_ONLY },
    }),
    enabled: configured,
  });

  if (isInfoError || licenses.isError) {
    return (
      <StatisticsCard title={TITLE} value='-' description='Could not load' />
    );
  }

  if (info?.state === 'NOT_AVAILABLE') {
    return (
      <StatisticsCard title={TITLE} value='-' description='Not available' />
    );
  }

  if (!licenses.data) {
    return <StatisticsCard title={TITLE} value='...' description='Loading' />;
  }

  const uncategorizedCount = uncategorized.data?.pagination.totalCount ?? 0;

  return (
    <StatisticsCard
      title={TITLE}
      value={licenses.data.pagination.totalCount}
      description={
        uncategorizedCount > 0
          ? `${uncategorizedCount} without a category`
          : undefined
      }
    />
  );
};

/**
 * The number of licenses that were detected in the packages and projects of a run, and how many of them have no
 * license category.
 */
export const DetectedLicensesStatisticsCard = ({
  jobIncluded,
  status,
  runId,
  runFinished,
}: DetectedLicensesStatisticsCardProps) => {
  if (!isJobFinished(status)) {
    const { value, description } = jobStatusTexts(
      status,
      jobIncluded,
      undefined
    );

    return (
      <StatisticsCard title={TITLE} value={value} description={description} />
    );
  }

  return (
    <DetectedLicensesStatisticsCardInner
      runId={runId}
      runFinished={runFinished}
    />
  );
};
