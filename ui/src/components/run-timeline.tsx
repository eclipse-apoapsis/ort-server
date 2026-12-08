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

import { useEffect, useRef, useState } from 'react';

import type { JobSummaries, OrtRunStatus } from '@/api';
import { convertDurationToHms } from '@/helpers/calculate-duration';
import { formatElapsed } from '@/helpers/format-elapsed';
import {
  DEFAULT_LABEL_LAYOUT,
  placeJobs,
  RUN_JOBS,
  type LabelLayout,
  type RunJobKey,
} from '@/helpers/run-jobs';
import { cn } from '@/lib/utils';

type RunTimelineProps = {
  createdAt: string;
  finishedAt?: string | null;
  status: OrtRunStatus;
  jobs: JobSummaries;
  /** The jobs configured for the run; jobs missing from it are shown as not included. */
  included?: RunJobKey[];
  className?: string;
};

const STATUS_LABELS: Record<OrtRunStatus, string> = {
  CREATED: 'Created',
  ACTIVE: 'Running',
  FINISHED: 'Finished',
  FINISHED_WITH_ISSUES: 'Finished with issues',
  FAILED: 'Failed',
};

const STATUS_TEXT: Record<OrtRunStatus, string> = {
  CREATED: 'text-muted-foreground',
  ACTIVE: 'text-brand',
  FINISHED: 'text-ok',
  FINISHED_WITH_ISSUES: 'text-warn',
  FAILED: 'text-err',
};

/** The height of the tick of a label on each tier, 20px apart. */
const TICK_HEIGHTS = ['h-9', 'h-14', 'h-19', 'h-24', 'h-29'];

/** The height of the labels, by the highest tier in use. */
const LABELS_HEIGHTS = ['h-14', 'h-14', 'h-19', 'h-24', 'h-29'];

/** The steps between the ticks of the time axis, in seconds; the first that gives six ticks at most. */
const TICK_STEPS_SECONDS = [
  10, 30, 60, 120, 300, 600, 900, 1800, 3600, 7200, 14400, 21600, 43200, 86400,
];

/** The room a job label takes on the axis, in pixels, so that the next one clears it. */
const LABEL_WIDTH_PX = 130;

/** How close to the end of the axis, in pixels, a label starts ending at its segment instead. */
const LABEL_END_ANCHOR_PX = 160;

/** How close to the end of the axis, in pixels, ticks stop, clear of the elapsed time there. */
const TICK_END_CLEARANCE_PX = 70;

/** The width of an element in pixels, 0 until it is known. */
const useWidth = () => {
  const ref = useRef<HTMLDivElement>(null);
  const [width, setWidth] = useState(0);
  useEffect(() => {
    const element = ref.current;
    if (!element || typeof ResizeObserver === 'undefined') return;
    const observer = new ResizeObserver(([entry]) => {
      if (entry) setWidth(entry.contentRect.width);
    });
    observer.observe(element);
    return () => observer.disconnect();
  }, []);
  return [ref, width] as const;
};

/** The current time, updated every second while `ticking`. */
const useNow = (ticking: boolean) => {
  const [now, setNow] = useState(() => Date.now());
  useEffect(() => {
    if (!ticking) return;
    const id = setInterval(() => setNow(Date.now()), 1000);
    return () => clearInterval(id);
  }, [ticking]);
  return now;
};

/**
 * The run's timeline from creation to completion. Each job is a segment in its ORT color, placed
 * and sized by when it ran, and while the run is active a crimson marker shows the current
 * position. Narrow screens get a list of the jobs instead
 * of the positioned labels.
 */
export const RunTimeline = ({
  createdAt,
  finishedAt,
  status,
  jobs,
  included,
  className,
}: RunTimelineProps) => {
  const isActive = !finishedAt && status !== 'FAILED';
  const now = useNow(isActive);

  const [axisRef, axisWidth] = useWidth();
  const toPercent = (pixels: number) =>
    Math.min(100, (pixels / axisWidth) * 100);
  const layout: LabelLayout =
    axisWidth > 0
      ? {
          crowding: toPercent(LABEL_WIDTH_PX),
          endAnchor: 100 - toPercent(LABEL_END_ANCHOR_PX),
        }
      : DEFAULT_LABEL_LAYOUT;

  const start = Date.parse(createdAt);
  // While the run is active, the axis ends now, but never before the latest job time from the
  // server, in case the clock of the browser is behind.
  const latestJobTime = Math.max(
    start,
    ...Object.values(jobs).flatMap((job) =>
      [job?.startedAt, job?.finishedAt].flatMap((time) =>
        time ? [Date.parse(time)] : []
      )
    )
  );
  const end = finishedAt
    ? Date.parse(finishedAt)
    : Math.max(now, latestJobTime);
  const total = Math.max(end - start, 1000);

  const { jobs: segments, laneCount } = placeJobs(jobs, start, end, layout);
  // Lanes are 6px high and 8px apart.
  const segmentsHeight = laneCount * 8 - 2;

  const notIncluded = RUN_JOBS.filter(({ key }) =>
    included ? !included.includes(key) : !jobs[key]
  );
  const plannedCount = RUN_JOBS.length - notIncluded.length;

  const step = TICK_STEPS_SECONDS.find((s) => total / 1000 / s <= 6) ?? 86400;
  const ticks: number[] = [];
  const tickEnd = axisWidth > 0 ? 100 - toPercent(TICK_END_CLEARANCE_PX) : 94;
  for (let t = 0; t < (total * tickEnd) / 100; t += step * 1000) ticks.push(t);

  return (
    <section aria-label='Run timeline' className={className}>
      <div ref={axisRef} className='border-foreground border-t pt-2'>
        <div className='flex min-h-4 flex-wrap items-center justify-between gap-x-4 gap-y-1'>
          <span className='label-caps'>
            Run timeline · {plannedCount} {plannedCount === 1 ? 'job' : 'jobs'}
            {notIncluded.length > 0 && (
              <span className='tracking-normal normal-case'>
                {' '}
                · {notIncluded.map((j) => j.label).join(', ')} not included
              </span>
            )}
          </span>
          <span
            className={cn(
              'tracking-caps text-2xs flex items-center gap-2 font-semibold uppercase',
              STATUS_TEXT[status]
            )}
          >
            <span className='text-foreground'>
              {formatElapsed(end - start)}
            </span>
            {STATUS_LABELS[status]}
            {isActive && (
              <span aria-hidden className='bg-brand h-3 w-0.5 animate-pulse' />
            )}
          </span>
        </div>

        {segments.length === 0 && (
          <p className='text-muted-foreground mt-2 mb-1 text-sm'>
            {status === 'FAILED'
              ? 'The run failed before any job started.'
              : 'Waiting for the first job to start.'}
          </p>
        )}

        {/* Job labels; narrow screens list the jobs below instead */}
        <div
          className={cn(
            'relative mt-2 hidden',
            segments.length > 0 && 'md:block',
            LABELS_HEIGHTS[Math.max(0, ...segments.map(({ tier }) => tier))]
          )}
        >
          {segments.map((segment) => (
            <div
              key={segment.key}
              className={cn(
                'absolute bottom-0 flex flex-col justify-end text-xs leading-4 whitespace-nowrap',
                segment.anchorEnd
                  ? '-translate-x-full border-r pr-1.5 text-right'
                  : 'border-l pl-1.5',
                TICK_HEIGHTS[segment.tier]
              )}
              // The tick is in the color of the job. Where ticks of jobs that start together
              // overlap, the lower label's tick stays in front.
              style={{
                left: segment.anchorEnd
                  ? `${segment.left + segment.width}%`
                  : `${segment.left}%`,
                borderColor: segment.color,
                zIndex: RUN_JOBS.length - segment.tier,
              }}
            >
              {/* The tick reaches down to the lane of the job. */}
              {segment.lane > 0 && (
                <span
                  aria-hidden
                  className={cn(
                    'absolute top-full w-px',
                    segment.anchorEnd ? '-right-px' : '-left-px'
                  )}
                  style={{
                    height: `${segment.lane * 8}px`,
                    backgroundColor: segment.color,
                  }}
                />
              )}
              <span className={cn(segment.tier > 0 && 'mb-auto')}>
                <span className='font-semibold'>{segment.label}</span>
                <span
                  className={cn(
                    'ml-1.5',
                    segment.status === 'FAILED'
                      ? 'text-err font-medium'
                      : 'text-muted-foreground'
                  )}
                >
                  {segment.status === 'FAILED'
                    ? 'failed'
                    : segment.running
                      ? 'running'
                      : convertDurationToHms(segment.duration)}
                </span>
              </span>
            </div>
          ))}
        </div>

        {/* Job segments */}
        <div className='relative' style={{ height: `${segmentsHeight}px` }}>
          {Array.from({ length: laneCount }).map((_, lane) => (
            <div
              key={lane}
              aria-hidden
              className={cn(
                'absolute inset-x-0 h-1.5',
                lane === 0 ? 'bg-border' : 'bg-border/50'
              )}
              style={{ top: `${lane * 8}px` }}
            />
          ))}
          {segments.map((segment) => (
            <div
              key={segment.key}
              title={`${segment.label}: ${segment.status}`}
              className={cn(
                'animate-draw-x absolute h-1.5 origin-left',
                segment.status === 'FAILED' &&
                  'bg-[repeating-linear-gradient(135deg,var(--err)_0_3px,transparent_3px_6px)]',
                segment.running && 'animate-pulse'
              )}
              style={{
                left: `${segment.left}%`,
                width: `${segment.width}%`,
                top: `${segment.lane * 8}px`,
                backgroundColor:
                  segment.status === 'FAILED' ? undefined : segment.color,
                animationDelay: `${segment.left * 5}ms`,
              }}
            />
          ))}
          {isActive && (
            <div
              aria-hidden
              className='bg-brand absolute -top-3 -bottom-3 w-0.5 -translate-x-full'
              style={{ left: '100%' }}
            />
          )}
        </div>

        {/* Time axis */}
        <div className='text-muted-foreground text-2xs relative h-5 leading-4'>
          {ticks.map((t) => (
            <span
              key={t}
              className='before:bg-input absolute top-1.5 -translate-x-1/2 whitespace-nowrap before:absolute before:-top-1.5 before:left-1/2 before:h-1 before:w-px first:translate-x-0 first:pl-1.5 first:before:left-0 not-first:max-md:hidden'
              style={{ left: `${(t / total) * 100}%` }}
            >
              {formatElapsed(t)}
            </span>
          ))}
          <span className='text-foreground absolute top-1.5 right-0 font-medium'>
            {formatElapsed(end - start)}
          </span>
        </div>

        <ul aria-label='Jobs' className='mt-1 divide-y text-sm md:hidden'>
          {segments.map((segment) => (
            <li key={segment.key} className='flex items-center gap-2 py-1.5'>
              <span
                aria-hidden
                className='size-2 shrink-0'
                style={{ backgroundColor: segment.color }}
              />
              <span className='font-medium'>{segment.label}</span>
              <span
                className={
                  segment.status === 'FAILED'
                    ? 'text-err font-medium'
                    : 'text-muted-foreground'
                }
              >
                {segment.status === 'FAILED'
                  ? 'failed'
                  : segment.running
                    ? 'running'
                    : convertDurationToHms(segment.duration)}
              </span>
            </li>
          ))}
        </ul>
      </div>
    </section>
  );
};
