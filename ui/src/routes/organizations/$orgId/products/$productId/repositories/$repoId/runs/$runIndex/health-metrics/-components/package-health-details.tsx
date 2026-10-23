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

import type { AdvisorHealthMetrics, PackageHealthMetrics } from '@/api';
import { zCriticality } from '@/api/zod.gen';
import { AnalysisInfo } from './analysis-info';
import { CriticalityBadge, OverallScore } from './criticality-badges';
import {
  isComputed,
  sortByAdvisorName,
  sortByCriticality,
} from './health-metric-utils';
import { AttentionMetric, LowMetric, NotComputedMetric } from './metric-items';

const AdvisorMetrics = ({
  result,
  runCreatedAt,
}: {
  result: AdvisorHealthMetrics;
  runCreatedAt: string;
}) => {
  const { advisor, summary, metrics } = result;
  const computed = sortByCriticality(metrics.filter(isComputed));
  const notComputed = metrics
    .filter((metric) => !isComputed(metric))
    .sort((a, b) => a.name.localeCompare(b.name));
  const attention = computed.filter(
    (metric) => metric.criticality !== 'LOW' && metric.criticality != null
  );
  const low = computed.filter((metric) => !attention.includes(metric));
  const attentionGroups = [...zCriticality.options]
    .reverse()
    .map(
      (criticality) =>
        [
          criticality,
          attention.filter((metric) => metric.criticality === criticality),
        ] as const
    )
    .filter(([, group]) => group.length > 0);

  return (
    // The section spans two rows of the grid of the package, one for the header
    // and one for the metrics, so that the headers of the advisors side by side
    // share a row and their borders line up, whatever each advisor reports.
    <section className='row-span-2 grid min-w-0 grid-rows-subgrid gap-y-2'>
      <header className='flex flex-col gap-1 border-b pb-2'>
        <div className='flex items-baseline justify-between gap-2'>
          <h3 className='flex items-center gap-2 font-semibold'>
            {advisor.name}
            {summary?.overallScore && (
              <OverallScore score={summary.overallScore} />
            )}
          </h3>
          <span className='text-muted-foreground text-sm'>
            {attention.length} of {computed.length} metrics need attention
            {notComputed.length > 0 && `, ${notComputed.length} not computed`}
          </span>
        </div>
        {summary && (
          <AnalysisInfo summary={summary} runCreatedAt={runCreatedAt} />
        )}
      </header>
      <div className='flex min-w-0 flex-col gap-2'>
        {attentionGroups.map(([criticality, group]) => (
          <div key={criticality} className='flex flex-col pt-1'>
            <div className='flex items-center gap-2'>
              <CriticalityBadge criticality={criticality} />
              <span className='text-muted-foreground text-xs'>
                {group.length} metric{group.length === 1 ? '' : 's'}
              </span>
            </div>
            <ul className='divide-y'>
              {group.map((metric) => (
                <AttentionMetric key={metric.name} metric={metric} />
              ))}
            </ul>
          </div>
        ))}
        {low.length > 0 && (
          <div className='flex flex-col gap-1.5 pt-1'>
            <span className='text-muted-foreground text-xs font-medium'>
              Low criticality or not rated
            </span>
            <ul className='flex flex-wrap gap-1.5'>
              {low.map((metric) => (
                <LowMetric key={metric.name} metric={metric} />
              ))}
            </ul>
          </div>
        )}
        {notComputed.length > 0 && (
          <div className='flex flex-col pt-1'>
            <span className='text-muted-foreground text-xs font-medium'>
              Not computed by the advisor
            </span>
            <ul className='divide-y'>
              {notComputed.map((metric) => (
                <NotComputedMetric key={metric.name} metric={metric} />
              ))}
            </ul>
          </div>
        )}
      </div>
    </section>
  );
};

// The health metrics of a package, with a section for each advisor.
export const PackageHealthDetails = ({
  item,
  runCreatedAt,
}: {
  item: PackageHealthMetrics;
  runCreatedAt: string;
}) => {
  // Show the advisor with the most metrics first, as it has the most to say.
  const results = sortByAdvisorName(item.advisorResults).sort(
    (a, b) => b.metrics.length - a.metrics.length
  );

  return (
    <div className='grid gap-x-10 gap-y-6 px-2 py-4 xl:grid-cols-[minmax(0,3fr)_minmax(0,2fr)]'>
      {results.map((result) => (
        <AdvisorMetrics
          key={result.advisor.name}
          result={result}
          runCreatedAt={runCreatedAt}
        />
      ))}
    </div>
  );
};
