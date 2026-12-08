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

// @vitest-environment jsdom

import { render, screen, within } from '@testing-library/react';
import { describe, expect, it } from 'vitest';

import { RunTimeline } from '@/components/run-timeline';

const finishedJob = (startedAt: string, finishedAt: string) => ({
  id: 1,
  createdAt: '2026-01-01T00:00:00Z',
  startedAt,
  finishedAt,
  status: 'FINISHED' as const,
});

describe('RunTimeline', () => {
  it('counts the jobs of the run and names those not included', () => {
    render(
      <RunTimeline
        createdAt='2026-01-01T00:00:00Z'
        finishedAt='2026-01-01T00:10:00Z'
        status='FINISHED'
        jobs={{}}
        included={['analyzer', 'advisor', 'evaluator', 'reporter']}
      />
    );

    expect(screen.getByText(/Run timeline · 4 jobs/).textContent).toBe(
      'Run timeline · 4 jobs · Scanner not included'
    );
  });

  it('says when a run failed before any job started', () => {
    render(
      <RunTimeline
        createdAt='2026-01-01T00:00:00Z'
        finishedAt='2026-01-01T00:01:00Z'
        status='FAILED'
        jobs={{}}
      />
    );

    expect(
      screen.getByText('The run failed before any job started.')
    ).toBeInTheDocument();
  });

  it('lists the jobs with their durations', () => {
    render(
      <RunTimeline
        createdAt='2026-01-01T00:00:00Z'
        finishedAt='2026-01-01T00:10:00Z'
        status='FINISHED'
        jobs={{
          analyzer: finishedJob('2026-01-01T00:00:10Z', '2026-01-01T00:06:20Z'),
          advisor: finishedJob('2026-01-01T00:06:20Z', '2026-01-01T00:06:45Z'),
        }}
      />
    );

    const items = within(screen.getByRole('list', { name: 'Jobs' }))
      .getAllByRole('listitem')
      .map((item) => item.textContent);

    expect(items).toEqual(['Analyzer6m 10s', 'Advisor25s']);
  });
});
