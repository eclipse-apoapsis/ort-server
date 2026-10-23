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

import type { AdvisorHealthMetrics, HealthMetric } from '@/api';
import { compareHealthMetricCriticality } from '@/helpers/get-status-class';

export const formatValue = (value: number) =>
  Number.isInteger(value)
    ? value.toString()
    : Number(value.toFixed(2)).toString();

export const isComputed = (metric: HealthMetric) => metric.value != null;

// A plain-English description of a value, its scale, its reference value and
// its direction, used as the accessible label and the tooltip of a value.
export const describeValue = (metric: HealthMetric) => {
  if (metric.value == null) return 'The advisor could not compute this value.';
  const parts = [formatValue(metric.value)];
  if (metric.minValue != null && metric.maxValue != null) {
    parts.push(
      ` on a scale from ${formatValue(metric.minValue)} to ${formatValue(metric.maxValue)}`
    );
  } else if (metric.minValue != null) {
    parts.push(
      `, at least ${formatValue(metric.minValue)}, with no upper bound`
    );
  }
  if (metric.referenceValue != null) {
    parts.push(
      `, rated against a reference value of ${formatValue(metric.referenceValue)}`
    );
  }
  parts.push('.');
  if (metric.higherIsBetter === true) parts.push(' Higher values are better.');
  if (metric.higherIsBetter === false) parts.push(' Lower values are better.');
  return parts.join('');
};

export const sortByAdvisorName = (results: AdvisorHealthMetrics[]) =>
  [...results].sort((a, b) => a.advisor.name.localeCompare(b.advisor.name));

export const sortByCriticality = (metrics: HealthMetric[]) =>
  [...metrics].sort(
    (a, b) =>
      compareHealthMetricCriticality(b.criticality, a.criticality) ||
      a.name.localeCompare(b.name)
  );
