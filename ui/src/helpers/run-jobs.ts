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

import type { JobStatus, JobSummaries, OrtRunSummary } from '@/api';

/** The jobs of an ORT run in pipeline order, with the ORT brand colour of each worker. */
export const RUN_JOBS = [
  { key: 'analyzer', label: 'Analyzer', color: 'var(--analyzer)' },
  { key: 'advisor', label: 'Advisor', color: 'var(--advisor)' },
  { key: 'scanner', label: 'Scanner', color: 'var(--scanner)' },
  { key: 'evaluator', label: 'Evaluator', color: 'var(--evaluator)' },
  { key: 'reporter', label: 'Reporter', color: 'var(--reporter)' },
] as const satisfies readonly {
  key: keyof JobSummaries;
  label: string;
  color: string;
}[];

export type RunJobKey = (typeof RUN_JOBS)[number]['key'];

const ACTIVE_JOB_STATUSES: JobStatus[] = ['CREATED', 'SCHEDULED', 'RUNNING'];

/**
 * How labels are spread over the time axis, in percent of it, so that they neither overlap nor
 * run past its end. The timeline derives them from the width of the axis.
 */
export type LabelLayout = {
  /** A label closer than this to the previous one on its tier moves to another tier. */
  crowding: number;
  /** A label starting past this point ends at its segment instead. */
  endAnchor: number;
};

/** The layout when the width of the axis is not known. */
export const DEFAULT_LABEL_LAYOUT: LabelLayout = {
  crowding: 11,
  endAnchor: 84,
};

/** The narrowest segment, in percent of the time axis, so that a very short job stays visible. */
const MIN_SEGMENT_WIDTH = 0.4;

/** A job of a run as it is drawn on the run timeline. */
export type PlacedJob = {
  key: RunJobKey;
  label: string;
  color: string;
  status: JobStatus;
  /** Where the job starts, in percent of the time axis. */
  left: number;
  /** How long the job ran, in percent of the time axis. */
  width: number;
  /** When the job started, in milliseconds since the epoch. */
  startedAt: number;
  /** How long the job ran, in milliseconds. */
  duration: number;
  running: boolean;
  /** The line the job is drawn on: jobs that run at the same time take different lines. */
  lane: number;
  /**
   * The height of the label of the job: 0 next to the time axis, higher when other labels are
   * so close that they would overlap. There are as many tiers as jobs, so that no label ever
   * has to overlap another.
   */
  tier: 0 | 1 | 2 | 3 | 4;
  /** Whether the label ends at the end of the segment, so that it stays on the time axis. */
  anchorEnd: boolean;
};

/**
 * When a run ends on a time axis, in milliseconds since the epoch: when it finished, or `now`
 * while it runs, but never before the latest job time from the server, in case the clock of the
 * browser is behind.
 */
export const runEnd = (
  run: {
    createdAt: string;
    finishedAt?: string | null;
    jobs: JobSummaries;
  },
  now: number
): number => {
  if (run.finishedAt) return Date.parse(run.finishedAt);

  const latestJobTime = Math.max(
    Date.parse(run.createdAt),
    ...Object.values(run.jobs).flatMap((job) =>
      [job?.startedAt, job?.finishedAt].flatMap((time) =>
        time ? [Date.parse(time)] : []
      )
    )
  );
  return Math.max(now, latestJobTime);
};

/**
 * Place the jobs of a run that have started on a time axis from `start` to `end`, both in
 * milliseconds since the epoch. Jobs that are still active end at `end`. A job that failed
 * before it started, for example because its worker could not be started, is placed where it
 * failed.
 */
export const placeJobs = (
  jobs: JobSummaries,
  start: number,
  end: number,
  layout: LabelLayout = DEFAULT_LABEL_LAYOUT
): { jobs: PlacedJob[]; laneCount: number } => {
  const total = Math.max(end - start, 1000);
  const percent = (time: number) =>
    Math.min(100, Math.max(0, ((time - start) / total) * 100));

  const placed: PlacedJob[] = [];
  // When each job really started and ended, as the drawn segments can be wider than that.
  const times: { from: number; to: number }[] = [];
  for (const { key, label, color } of RUN_JOBS) {
    const job = jobs[key];
    const startedAt =
      job?.startedAt ?? (job?.status === 'FAILED' ? job.finishedAt : undefined);
    if (!job || !startedAt) continue;

    const from = Date.parse(startedAt);
    const to = job.finishedAt
      ? Date.parse(job.finishedAt)
      : ACTIVE_JOB_STATUSES.includes(job.status)
        ? end
        : from;
    const width = Math.max(percent(to) - percent(from), MIN_SEGMENT_WIDTH);
    // A very short job at the very end keeps its minimum width inside the axis.
    const left = Math.min(percent(from), 100 - width);

    times.push({ from, to });
    placed.push({
      key,
      label,
      color,
      status: job.status,
      left,
      width,
      startedAt: from,
      duration: to - from,
      running: !job.finishedAt && job.status === 'RUNNING',
      lane: 0,
      tier: 0,
      anchorEnd: left > layout.endAnchor,
    });
  }

  // A job takes the first lane that is free when it starts. As a lane remembers only when its
  // last job ends, a job that started before that one takes another lane rather than overlap.
  // Lanes follow the times the jobs ran rather than their segments: a very short job is drawn
  // wider than it ran, and must not look as if it ran at the same time as the job before it.
  const laneEnds: number[] = [];
  // Where the last segment on each lane is drawn to. A segment starts no earlier than that, so
  // that a very short job does not cover the job before it; at the end of the axis, it can
  // then shrink to nothing.
  const drawnEnds: number[] = [];
  placed.forEach((job, index) => {
    const { from, to } = times[index]!;
    const freeLane = laneEnds.findIndex((laneEnd) => laneEnd <= from);
    job.lane = freeLane === -1 ? laneEnds.length : freeLane;
    laneEnds[job.lane] = to;

    const drawnEnd = drawnEnds[job.lane] ?? 0;
    if (job.left < drawnEnd) {
      job.width = Math.max(0, Math.min(job.width, 100 - drawnEnd));
      job.left = drawnEnd;
      job.anchorEnd = job.left > layout.endAnchor;
    }
    drawnEnds[job.lane] = job.left + job.width;
  });

  // Labels are crowded by where they are drawn: from the start of their segment, or up to its end
  // when they end there.
  const tiers = stackLabels(
    placed.map((job) => ({
      position: job.anchorEnd ? job.left + job.width : job.left,
      anchorEnd: job.anchorEnd,
    })),
    RUN_JOBS.length,
    layout.crowding
  );
  placed.forEach((job, index) => {
    job.tier = tiers[index] as PlacedJob['tier'];
  });

  return { jobs: placed, laneCount: Math.max(laneEnds.length, 1) };
};

/** A label at a position on the time axis, in percent, that runs to the right or ends there. */
export type AxisLabel = { position: number; anchorEnd?: boolean };

/**
 * Give each label, in the order they are placed, the lowest of `tierCount` tiers on which it does
 * not overlap any other label, whatever the order. A label takes `crowding` percent of the axis,
 * to the right of its position or, when it ends there, to the left. When every tier is crowded,
 * the label takes the tier whose nearest label is furthest away.
 */
export const stackLabels = (
  labels: AxisLabel[],
  tierCount: number,
  crowding = DEFAULT_LABEL_LAYOUT.crowding
) => {
  const extentOf = ({ position, anchorEnd }: AxisLabel) =>
    anchorEnd
      ? { from: position - crowding, to: position }
      : { from: position, to: position + crowding };
  // The room between two labels; below zero when they overlap.
  const gap = (a: AxisLabel, b: AxisLabel) => {
    const x = extentOf(a);
    const y = extentOf(b);
    return Math.max(y.from - x.to, x.from - y.to);
  };

  const tierLabels: AxisLabel[][] = Array.from({ length: tierCount }, () => []);
  return labels.map((label) => {
    const gaps = tierLabels.map((placed) =>
      Math.min(Infinity, ...placed.map((other) => gap(label, other)))
    );
    const free = gaps.findIndex((g) => g >= 0);
    const tier = free === -1 ? gaps.indexOf(Math.max(...gaps)) : free;
    tierLabels[tier]!.push(label);
    return tier;
  });
};

/** A job of a run as it is drawn among the durations of all runs. */
export type RunDurationSegment = Pick<
  PlacedJob,
  'key' | 'label' | 'color' | 'status' | 'running' | 'duration' | 'lane'
> & {
  /** When the job starts on the row of its run, in milliseconds from the start of the row. */
  start: number;
};

/**
 * Lay out the jobs of a run for the durations of all runs, in milliseconds, so that all runs
 * can share one time scale. With infrastructure, the row runs from the creation of the run to
 * its end, or `now` while it runs, and the jobs sit where they ran, so the gaps between them
 * are the time spent on infrastructure. Without, the time in which no job ran is left out.
 * Either way, jobs that ran at the same time take the lanes they take on the run timeline.
 */
export const layoutRunDurations = (
  run: Pick<OrtRunSummary, 'createdAt' | 'finishedAt' | 'jobs'>,
  withInfrastructure: boolean,
  now: number = Date.now()
): { segments: RunDurationSegment[]; total: number; laneCount: number } => {
  const start = Date.parse(run.createdAt);
  const end = Math.max(runEnd(run, now), start);
  const { jobs, laneCount } = placeJobs(run.jobs, start, end);

  // The time from the start of the row to `time`: all of it with infrastructure, otherwise only
  // the time in which at least one job ran.
  let offset = (time: number) => time - start;
  let total = end - start;
  if (!withInfrastructure) {
    const busy: { from: number; to: number }[] = [];
    [...jobs]
      .sort((a, b) => a.startedAt - b.startedAt)
      .forEach(({ startedAt, duration }) => {
        const last = busy.at(-1);
        const to = startedAt + duration;
        if (last && startedAt <= last.to) last.to = Math.max(last.to, to);
        else busy.push({ from: startedAt, to });
      });
    offset = (time) =>
      busy.reduce(
        (sum, { from, to }) => sum + Math.max(0, Math.min(time, to) - from),
        0
      );
    total = offset(Infinity);
  }

  return {
    segments: jobs.map(
      ({ key, label, color, status, running, duration, lane, startedAt }) => ({
        key,
        label,
        color,
        status,
        running,
        duration,
        lane,
        start: offset(startedAt),
      })
    ),
    total,
    laneCount,
  };
};
