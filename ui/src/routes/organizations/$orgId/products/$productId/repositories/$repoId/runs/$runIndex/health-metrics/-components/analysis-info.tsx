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

import type { HealthSummary } from '@/api';
import { TimestampWithUTC } from '@/components/timestamp-with-utc';

const ONE_YEAR_MS = 365 * 24 * 60 * 60 * 1000;

// When, at which revision and with which version of its tool the advisor
// analyzed the repository of the package.
export const AnalysisInfo = ({
  summary,
  runCreatedAt,
}: {
  summary: HealthSummary;
  runCreatedAt: string;
}) => {
  const { analyzedAt, analyzedRevision, toolVersion } = summary;
  if (!analyzedAt && !analyzedRevision && !toolVersion) return null;
  // An analysis that was already old when the run was created may no longer
  // describe the project.
  const isOld =
    analyzedAt != null &&
    new Date(runCreatedAt).getTime() - new Date(analyzedAt).getTime() >
      ONE_YEAR_MS;

  return (
    <div className='text-muted-foreground flex flex-wrap items-baseline gap-x-1 text-xs'>
      {analyzedAt && (
        <span>
          Analyzed{' '}
          <TimestampWithUTC
            timestamp={analyzedAt}
            label='Time of the analysis'
          />
        </span>
      )}
      {analyzedRevision && (
        <span>
          at revision{' '}
          <span className='font-mono' title={analyzedRevision}>
            {analyzedRevision.slice(0, 7)}
          </span>
        </span>
      )}
      {toolVersion && <span>with version {toolVersion}</span>}
      {isOld && (
        <span className='text-amber-600 dark:text-amber-400'>
          (more than a year before this run)
        </span>
      )}
    </div>
  );
};
