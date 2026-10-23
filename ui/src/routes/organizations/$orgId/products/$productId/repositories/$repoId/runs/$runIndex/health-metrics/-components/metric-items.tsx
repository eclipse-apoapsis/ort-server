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

import { ExternalLink } from 'lucide-react';

import type { HealthMetric } from '@/api';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { getHealthMetricCriticalityBackgroundColor } from '@/helpers/get-status-class';
import { formatValue } from './health-metric-utils';
import { MetricValue } from './metric-value';

// The documentation is the same for every package, so it is kept out of the
// way in a tooltip on the metric name.
const MetricName = ({ metric }: { metric: HealthMetric }) => {
  const name = metric.documentation ? (
    <Tooltip>
      <TooltipTrigger className='cursor-pointer text-left font-semibold underline decoration-dotted underline-offset-4'>
        {metric.name}
      </TooltipTrigger>
      <TooltipContent className='max-w-80'>
        {metric.documentation}
      </TooltipContent>
    </Tooltip>
  ) : (
    <span className='font-semibold'>{metric.name}</span>
  );

  // The icon is centered on the first line, so that it stays next to the
  // start of a name that wraps.
  return (
    <span className='inline-flex items-start gap-1'>
      {name}
      {metric.documentationLink && (
        <a
          href={metric.documentationLink}
          target='_blank'
          rel='noopener noreferrer'
          className='text-muted-foreground hover:text-foreground flex h-6 shrink-0 items-center'
          aria-label={`Documentation of ${metric.name}`}
        >
          <ExternalLink className='h-3 w-3' />
        </a>
      )}
    </span>
  );
};

const MetricDetails = ({ details }: { details: string[] }) => (
  <details className='mt-1'>
    <summary className='text-muted-foreground hover:text-foreground w-fit cursor-pointer text-xs'>
      {details.length} detail{details.length === 1 ? '' : 's'}
    </summary>
    <ul className='bg-muted mt-1 max-h-60 overflow-y-auto rounded-md px-3 py-2 font-mono text-xs break-all'>
      {details.map((detail, index) => (
        <li key={index} className='py-0.5'>
          {detail}
        </li>
      ))}
    </ul>
  </details>
);

// A metric that needs attention gets a line of its own with its reason.
export const AttentionMetric = ({ metric }: { metric: HealthMetric }) => (
  <li className='grid grid-cols-[minmax(0,1fr)_auto] items-start gap-x-4 py-2'>
    <div className='min-w-0'>
      <MetricName metric={metric} />
      {metric.reason && (
        <div className='text-muted-foreground text-sm'>{metric.reason}</div>
      )}
      {(metric.details?.length ?? 0) > 0 && (
        <MetricDetails details={metric.details ?? []} />
      )}
    </div>
    <span className='flex h-6 items-center'>
      <MetricValue metric={metric} />
    </span>
  </li>
);

// Metrics of low criticality are fine, so they are only listed by name and
// value, with the reason on hover.
export const LowMetric = ({ metric }: { metric: HealthMetric }) => {
  const chip = (
    <span className='bg-muted inline-flex items-baseline gap-1.5 rounded-md px-2 py-0.5 text-sm'>
      <span
        className={`h-2 w-2 self-center rounded-full ${getHealthMetricCriticalityBackgroundColor(metric.criticality)}`}
        aria-hidden
      />
      {metric.name}
      {metric.value != null && (
        <span className='text-muted-foreground font-mono tabular-nums'>
          {formatValue(metric.value)}
          {metric.maxValue != null && `/${formatValue(metric.maxValue)}`}
        </span>
      )}
    </span>
  );

  const description = metric.reason ?? metric.documentation;
  if (!description) return <li>{chip}</li>;

  return (
    <li>
      <Tooltip>
        <TooltipTrigger className='cursor-pointer'>{chip}</TooltipTrigger>
        <TooltipContent className='max-w-80'>{description}</TooltipContent>
      </Tooltip>
    </li>
  );
};

// A metric the advisor could not compute has no value, but its reason tells
// whether the check does not apply, such as "no releases found", or failed.
export const NotComputedMetric = ({ metric }: { metric: HealthMetric }) => (
  <li className='py-1.5'>
    <MetricName metric={metric} />
    {metric.reason && (
      <div className='text-muted-foreground text-sm break-words'>
        {metric.reason}
      </div>
    )}
  </li>
);
