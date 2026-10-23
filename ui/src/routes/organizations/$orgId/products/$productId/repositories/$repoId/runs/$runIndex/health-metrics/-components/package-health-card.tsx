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

import type { ComponentProps } from 'react';

import type { PackageHealthMetrics } from '@/api';
import { useUserSettingsStore } from '@/store/user-settings.store';
import { RunPackageLink } from '../../-components/run-package-link';
import { CriticalityCounts, OverallScore } from './criticality-badges';
import { isComputed, sortByAdvisorName } from './health-metric-utils';

// Component to render a single package card in the list.
export const PackageHealthCard = ({
  item,
  params,
}: {
  item: PackageHealthMetrics;
  params: ComponentProps<typeof RunPackageLink>['params'];
}) => {
  const packageIdType = useUserSettingsStore((state) => state.packageIdType);

  return (
    <div className='flex flex-col gap-1'>
      <div className='flex items-center justify-between gap-2'>
        <div className='min-w-0 flex-1'>
          <RunPackageLink
            identifier={item.identifier}
            purl={item.purl}
            packageIdType={packageIdType}
            params={params}
            linkProjectWhenPurlIsNull
            copyClassName='h-5 px-2 align-middle'
          />
        </div>
        <CriticalityCounts counts={item.criticalityCounts} />
      </div>
      <div className='text-muted-foreground flex flex-wrap items-center gap-x-4 gap-y-1'>
        {sortByAdvisorName(item.advisorResults).map(
          ({ advisor, summary, metrics }) => {
            const notComputed = metrics.filter(
              (metric) => !isComputed(metric)
            ).length;
            return (
              <span key={advisor.name} className='flex items-center gap-1.5'>
                {advisor.name}
                {summary?.overallScore && (
                  <OverallScore score={summary.overallScore} />
                )}
                <span>
                  {metrics.length - notComputed} metrics
                  {notComputed > 0 && `, ${notComputed} not computed`}
                </span>
              </span>
            );
          }
        )}
      </div>
    </div>
  );
};
