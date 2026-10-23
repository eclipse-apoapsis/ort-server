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

import type { Criticality, HealthMetric, PackageHealthMetrics } from '@/api';
import { zCriticality } from '@/api/zod.gen';
import { Badge } from '@/components/ui/badge';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { getHealthMetricCriticalityBackgroundColor } from '@/helpers/get-status-class';
import { describeValue, formatValue } from './health-metric-utils';

export const CriticalityBadge = ({
  criticality,
}: {
  criticality: Criticality | null | undefined;
}) => (
  <Badge
    className={`${getHealthMetricCriticalityBackgroundColor(criticality)} whitespace-nowrap`}
    variant='small'
  >
    {criticality ?? 'NOT RATED'}
  </Badge>
);

// Show the count for every criticality, also when it is zero, so that the
// counts line up from one package to the next.
export const CriticalityCounts = ({
  counts,
}: {
  counts: PackageHealthMetrics['criticalityCounts'];
}) => (
  <div className='flex gap-1'>
    {[...zCriticality.options].reverse().map((criticality) => {
      const count = counts[criticality] ?? 0;
      return (
        <Tooltip key={criticality}>
          <TooltipTrigger asChild>
            <Badge
              className={`w-8 cursor-pointer justify-center px-0 tabular-nums ${
                count > 0
                  ? getHealthMetricCriticalityBackgroundColor(criticality)
                  : 'bg-muted text-muted-foreground'
              }`}
              variant='small'
            >
              {count}
            </Badge>
          </TooltipTrigger>
          <TooltipContent>
            {count} {criticality}
          </TooltipContent>
        </Tooltip>
      );
    })}
  </div>
);

// The overall score of a package as reported by one advisor, such as the
// aggregate score of Scorecard, in the color of its criticality.
export const OverallScore = ({ score }: { score: HealthMetric }) => (
  <Tooltip>
    <TooltipTrigger asChild>
      <Badge
        className={`${getHealthMetricCriticalityBackgroundColor(score.criticality)} cursor-pointer whitespace-nowrap tabular-nums`}
        variant='small'
      >
        {score.value == null ? 'no score' : formatValue(score.value)}
        {score.value != null &&
          score.maxValue != null &&
          `/${formatValue(score.maxValue)}`}
      </Badge>
    </TooltipTrigger>
    <TooltipContent className='max-w-80'>
      <div className='font-semibold'>{score.name}</div>
      {score.documentation && <div>{score.documentation}</div>}
      <div>{describeValue(score)}</div>
    </TooltipContent>
  </Tooltip>
);
