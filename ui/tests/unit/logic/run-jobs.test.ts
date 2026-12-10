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

import { describe, expect, it } from 'vitest';

import type { JobSummaries } from '@/api';
import { formatElapsed } from '@/helpers/format-elapsed';
import { layoutRunDurations, placeJobs, stackLabels } from '@/helpers/run-jobs';

const START = Date.parse('2026-01-01T00:00:00Z');
const at = (seconds: number) => new Date(START + seconds * 1000).toISOString();

const job = (
  startedAt: number,
  finishedAt: number | undefined,
  status: 'FINISHED' | 'RUNNING' | 'FAILED' = 'FINISHED'
) => ({
  id: 1,
  createdAt: at(0),
  startedAt: at(startedAt),
  finishedAt: finishedAt === undefined ? undefined : at(finishedAt),
  status,
});

describe('placeJobs', () => {
  it('puts jobs that run at the same time on separate lanes', () => {
    const jobs: JobSummaries = {
      analyzer: job(0, 100),
      advisor: job(100, 110),
      scanner: job(100, 500),
      evaluator: job(500, 600),
    };

    const { jobs: placed, laneCount } = placeJobs(jobs, START, START + 600_000);

    expect(placed.map(({ key, lane }) => [key, lane])).toEqual([
      ['analyzer', 0],
      ['advisor', 0],
      ['scanner', 1],
      ['evaluator', 0],
    ]);
    expect(laneCount).toBe(2);
  });

  it('lets a running job reach the end of the time axis', () => {
    const { jobs: placed } = placeJobs(
      { analyzer: job(0, 100), advisor: job(100, undefined, 'RUNNING') },
      START,
      START + 200_000
    );

    expect(placed[1]).toMatchObject({
      left: 50,
      width: 50,
      duration: 100_000,
      running: true,
    });
  });

  it('leaves out jobs that have not started', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 100),
        advisor: { id: 2, createdAt: at(0), status: 'CREATED' },
      },
      START,
      START + 100_000
    );

    expect(placed.map(({ key }) => key)).toEqual(['analyzer']);
  });

  it('raises the labels of jobs that start close to the ones before', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 50),
        advisor: job(50, 60),
        scanner: job(50, 900),
        evaluator: job(900, 1000),
      },
      START,
      START + 1_000_000
    );

    expect(placed.map(({ key, tier }) => [key, tier])).toEqual([
      ['analyzer', 0],
      ['advisor', 1],
      ['scanner', 2],
      ['evaluator', 0],
    ]);
  });

  it('keeps a label clear of every label on its tier when jobs start out of order', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 1),
        advisor: job(15, 20),
        scanner: job(1, 100),
      },
      START,
      START + 100_000
    );

    expect(placed.map(({ key, tier }) => [key, tier])).toEqual([
      ['analyzer', 0],
      ['advisor', 0],
      ['scanner', 1],
    ]);
  });

  it('crowds labels that end at their segment by where they end', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 860),
        advisor: job(860, 990),
        evaluator: job(990, 995),
        reporter: job(995, 1000),
      },
      START,
      START + 1_000_000
    );

    expect(
      placed.map(({ key, anchorEnd, tier }) => [key, anchorEnd, tier])
    ).toEqual([
      ['analyzer', false, 0],
      ['advisor', true, 0],
      ['evaluator', true, 1],
      ['reporter', true, 2],
    ]);
  });

  it('keeps a very short job at the end inside the time axis', () => {
    const { jobs: placed } = placeJobs(
      { analyzer: job(0, 999), reporter: job(999, 1000) },
      START,
      START + 1_000_000
    );

    expect(placed[1]!.left + placed[1]!.width).toBeLessThanOrEqual(100);
  });

  it('keeps short jobs at the end on the lane of the job before them', () => {
    const { jobs: placed, laneCount } = placeJobs(
      {
        analyzer: job(0, 70),
        scanner: job(70, 13490),
        evaluator: job(13490, 13550),
        reporter: job(13550, 13553),
      },
      START,
      START + 13_553_000
    );

    expect(placed.map(({ key, lane }) => [key, lane])).toEqual([
      ['analyzer', 0],
      ['scanner', 0],
      ['evaluator', 0],
      ['reporter', 0],
    ]);
    expect(laneCount).toBe(1);

    // The reporter is drawn after the evaluator rather than over it.
    const [, , evaluator, reporter] = placed;
    expect(reporter!.left).toBeCloseTo(evaluator!.left + evaluator!.width);
    expect(reporter!.left + reporter!.width).toBeLessThanOrEqual(100);
  });

  it('gives every label its own tier when all jobs but the first crowd the end', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 950),
        advisor: job(950, 960),
        scanner: job(950, 975),
        evaluator: job(975, 990),
        reporter: job(990, 1000),
      },
      START,
      START + 1_000_000
    );

    expect(placed.map(({ key, tier }) => [key, tier])).toEqual([
      ['analyzer', 0],
      ['advisor', 0],
      ['scanner', 1],
      ['evaluator', 2],
      ['reporter', 3],
    ]);
  });

  it('places a job that failed before it started where it failed', () => {
    const { jobs: placed } = placeJobs(
      {
        analyzer: job(0, 50),
        advisor: {
          id: 2,
          createdAt: at(0),
          finishedAt: at(60),
          status: 'FAILED',
        },
      },
      START,
      START + 100_000
    );

    expect(placed[1]).toMatchObject({
      key: 'advisor',
      status: 'FAILED',
      left: 60,
      duration: 0,
    });
  });
});

describe('layoutRunDurations', () => {
  // The run is created at 0 s; the advisor and the scanner run at the same time.
  const run = {
    createdAt: at(0),
    finishedAt: at(400),
    jobs: {
      analyzer: job(10, 100),
      advisor: job(120, 150),
      scanner: job(120, 300),
      evaluator: job(320, 380),
    },
  };
  const layout = (withInfrastructure: boolean) => {
    const { segments, total, laneCount } = layoutRunDurations(
      run,
      withInfrastructure
    );
    return {
      segments: segments.map(({ key, start, duration, lane }) => [
        key,
        start / 1000,
        duration / 1000,
        lane,
      ]),
      total: total / 1000,
      laneCount,
    };
  };

  it('leaves out the time in which no job ran', () => {
    expect(layout(false)).toEqual({
      segments: [
        ['analyzer', 0, 90, 0],
        ['advisor', 90, 30, 0],
        ['scanner', 90, 180, 1],
        ['evaluator', 270, 60, 0],
      ],
      total: 330,
      laneCount: 2,
    });
  });

  it('places the jobs where they ran when infrastructure is included', () => {
    expect(layout(true)).toEqual({
      segments: [
        ['analyzer', 10, 90, 0],
        ['advisor', 120, 30, 0],
        ['scanner', 120, 180, 1],
        ['evaluator', 320, 60, 0],
      ],
      total: 400,
      laneCount: 2,
    });
  });

  it('lets a running job and a running run end now', () => {
    const { segments, total } = layoutRunDurations(
      {
        createdAt: at(0),
        jobs: { analyzer: job(10, undefined, 'RUNNING') },
      },
      true,
      START + 50_000
    );

    expect(segments[0]).toMatchObject({ start: 10_000, duration: 40_000 });
    expect(total).toBe(50_000);
  });

  it('never ends a running run before its latest job time when the browser clock is behind', () => {
    const { segments, total } = layoutRunDurations(
      {
        createdAt: at(0),
        jobs: { analyzer: job(20, undefined, 'RUNNING') },
      },
      true,
      START + 10_000
    );

    expect(segments[0]).toMatchObject({ start: 20_000, duration: 0 });
    expect(total).toBe(20_000);
  });
});

describe('stackLabels', () => {
  it('moves a label that crowds the one before it to the next tier', () => {
    expect(
      stackLabels([{ position: 0 }, { position: 97 }, { position: 1 }], 2)
    ).toEqual([0, 0, 1]);
  });

  it('moves labels that run towards each other apart', () => {
    // 20% apart is enough for labels running the same way, but not for these two.
    expect(
      stackLabels([{ position: 70 }, { position: 90, anchorEnd: true }], 2, 13)
    ).toEqual([0, 1]);
    expect(stackLabels([{ position: 70 }, { position: 90 }], 2, 13)).toEqual([
      0, 0,
    ]);
  });

  it('puts a label on the tier whose nearest label is furthest away when every tier is crowded', () => {
    expect(
      stackLabels([{ position: 0 }, { position: 2 }, { position: 4 }], 2)
    ).toEqual([0, 1, 0]);
  });
});

describe('formatElapsed', () => {
  it('formats elapsed time as a clock', () => {
    expect(formatElapsed(41_000)).toBe('0:41');
    expect(formatElapsed(695_000)).toBe('11:35');
    expect(formatElapsed(3_729_000)).toBe('1:02:09');
  });
});
