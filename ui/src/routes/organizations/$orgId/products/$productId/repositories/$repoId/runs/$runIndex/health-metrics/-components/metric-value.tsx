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

import { ArrowDown } from 'lucide-react';

import type { HealthMetric } from '@/api';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { getHealthMetricCriticalityBackgroundColor } from '@/helpers/get-status-class';
import { describeValue, formatValue } from './health-metric-utils';

const clamp = (value: number, min: number, max: number) =>
  Math.min(Math.max(value, min), max);

// Draw a value against its scale in the color of its criticality: a scale of
// up to ten whole steps, such as the 0 to 10 of Scorecard, as one segment per
// step, and any other bounded scale as a bar. A reference value is marked on
// the bar. A value without an upper bound is shown as a number only.
const MetricScale = ({ metric }: { metric: HealthMetric }) => {
  const { value, minValue, maxValue, referenceValue } = metric;
  if (value == null || minValue == null || maxValue == null) return null;
  if (maxValue <= minValue) return null;

  const color = getHealthMetricCriticalityBackgroundColor(metric.criticality);
  const steps = maxValue - minValue;

  if (Number.isInteger(minValue) && Number.isInteger(maxValue) && steps <= 10) {
    const filled = Math.round(clamp(value - minValue, 0, steps));
    return (
      <span className='flex gap-0.5' aria-hidden>
        {Array.from({ length: steps }, (_, index) => (
          <span
            key={index}
            className={`h-3 w-1.5 rounded-[1px] ${index < filled ? color : 'bg-muted'}`}
          />
        ))}
      </span>
    );
  }

  const position = (at: number) =>
    `${clamp((at - minValue) / steps, 0, 1) * 100}%`;

  return (
    <span className='bg-muted relative h-2 w-20 rounded-full' aria-hidden>
      <span
        className={`absolute inset-y-0 left-0 rounded-full ${color}`}
        style={{ width: position(value) }}
      />
      {referenceValue != null && (
        <span
          className='bg-foreground absolute -inset-y-1 w-0.5 rounded-full'
          style={{ left: position(referenceValue) }}
        />
      )}
    </span>
  );
};

export const MetricValue = ({ metric }: { metric: HealthMetric }) => {
  if (metric.value == null) {
    return <span className='text-muted-foreground text-sm'>not computed</span>;
  }

  return (
    <Tooltip>
      <TooltipTrigger
        className='flex cursor-pointer items-center gap-2'
        aria-label={describeValue(metric)}
      >
        <MetricScale metric={metric} />
        {/* The value and the reference value use different fonts and sizes, so they are aligned on their baseline. */}
        <span className='flex items-baseline gap-2'>
          <span className='font-mono text-sm whitespace-nowrap tabular-nums'>
            {formatValue(metric.value)}
            {metric.maxValue != null && (
              <span className='text-muted-foreground'>
                /{formatValue(metric.maxValue)}
              </span>
            )}
          </span>
          {metric.referenceValue != null && (
            <span className='text-muted-foreground text-xs whitespace-nowrap tabular-nums'>
              ref {formatValue(metric.referenceValue)}
            </span>
          )}
        </span>
        {metric.higherIsBetter === false && (
          <ArrowDown className='text-muted-foreground h-3 w-3' aria-hidden />
        )}
      </TooltipTrigger>
      <TooltipContent className='max-w-80'>
        {describeValue(metric)}
      </TooltipContent>
    </Tooltip>
  );
};
