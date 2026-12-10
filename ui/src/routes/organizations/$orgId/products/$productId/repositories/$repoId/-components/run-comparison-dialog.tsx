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

import { useQuery } from '@tanstack/react-query';
import { ArrowLeftRight, GitCompare } from 'lucide-react';
import { useId, useState } from 'react';

import type { OrtRunSummary } from '@/api';
import {
  getRepositoryRunOptions,
  getRepositoryRunsOptions,
  getRunStatisticsOptions,
} from '@/api/@tanstack/react-query.gen';
import { Button } from '@/components/ui/button';
import {
  Dialog,
  DialogClose,
  DialogContent,
  DialogDescription,
  DialogFooter,
  DialogHeader,
  DialogTitle,
} from '@/components/ui/dialog';
import { Label } from '@/components/ui/label';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { config } from '@/config';
import {
  diffResolvedJobConfigs,
  type RunConfigurationDiff,
  type RunConfigurationDiffEntry,
  type RunConfigurationDiffStatus,
} from '@/helpers/config-diff';
import { useRefetchWhenFinished } from '@/hooks/use-refetch-when-finished';
import { cn, formatTimestamp } from '@/lib/utils';
import {
  compareRunStatistics,
  countChangeClassName,
  describeCountChange,
  type ComparedRun,
} from './run-comparison-utils';
import {
  formatRunConfigurationDiffSummary,
  formatRunConfigurationDiffValue,
} from './run-configuration-diff-dialog-utils';

/** How many of the newest runs the pickers offer. */
export const comparisonRunLimit = 100;

type RunComparisonDialogProps = {
  repositoryId: number;
  open: boolean;
  onOpenChange: (open: boolean) => void;
};

type RunConfigurationDiffViewProps = {
  diff?: RunConfigurationDiff;
  isLoading?: boolean;
  isError?: boolean;
  isConfigurationMissing?: boolean;
};

type RunConfigurationDiffSectionProps = {
  title: string;
  status: RunConfigurationDiffStatus;
  entries: RunConfigurationDiffEntry[];
};

const RunConfigurationDiffEntryRow = ({
  entry,
}: {
  entry: RunConfigurationDiffEntry;
}) => {
  if (entry.status === 'added') {
    return (
      <div className='leading-5 break-words whitespace-pre-wrap'>
        <span className='text-ok'>+ </span>
        <code className='font-semibold'>{entry.path}</code>
        <span className='text-muted-foreground'>: </span>
        <span className='text-muted-foreground'>
          {formatRunConfigurationDiffValue(entry.newValue)}
        </span>
      </div>
    );
  }

  if (entry.status === 'removed') {
    return (
      <div className='leading-5 break-words whitespace-pre-wrap'>
        <span className='text-err'>- </span>
        <code className='font-semibold'>{entry.path}</code>
        <span className='text-muted-foreground'>: </span>
        <span className='text-muted-foreground'>
          {formatRunConfigurationDiffValue(entry.oldValue)}
        </span>
      </div>
    );
  }

  return (
    <div className='space-y-0 leading-5 break-words whitespace-pre-wrap'>
      <div>
        <span className='text-warn'>~ </span>
        <code className='font-semibold'>{entry.path}</code>
      </div>
      <div className='pl-5'>
        <span className='text-err'>- </span>
        <span className='text-muted-foreground'>
          {formatRunConfigurationDiffValue(entry.oldValue)}
        </span>
      </div>
      <div className='pl-5'>
        <span className='text-ok'>+ </span>
        <span className='text-muted-foreground'>
          {formatRunConfigurationDiffValue(entry.newValue)}
        </span>
      </div>
    </div>
  );
};

const RunConfigurationDiffSection = ({
  title,
  status,
  entries,
}: RunConfigurationDiffSectionProps) => {
  if (entries.length === 0) {
    return null;
  }

  return (
    <section className='space-y-1'>
      <h3
        className={cn(
          'text-sm font-semibold',
          status === 'added' && 'text-ok',
          status === 'removed' && 'text-err',
          status === 'modified' && 'text-warn'
        )}
      >
        {title}
      </h3>
      <div
        className={cn(
          'space-y-2 rounded-md border p-3 font-mono text-xs',
          status === 'added' && 'border-ok/25 bg-ok-soft',
          status === 'removed' && 'border-err/25 bg-err-soft',
          status === 'modified' && 'border-warn/25 bg-warn-soft'
        )}
      >
        {entries.map((entry) => (
          <RunConfigurationDiffEntryRow
            key={`${entry.status}:${entry.path}`}
            entry={entry}
          />
        ))}
      </div>
    </section>
  );
};

const RunConfigurationDiffContent = ({
  diff,
  isLoading,
  isError,
  isConfigurationMissing,
}: RunConfigurationDiffViewProps) => {
  if (isLoading) {
    return (
      <p className='text-muted-foreground text-sm'>
        Loading run configurations...
      </p>
    );
  }

  if (isError) {
    return (
      <p className='text-err text-sm'>
        Unable to load one or both selected runs.
      </p>
    );
  }

  if (isConfigurationMissing) {
    return (
      <p className='text-muted-foreground text-sm'>
        Resolved job configuration is not available for one of the selected
        runs.
      </p>
    );
  }

  if (!diff) {
    return (
      <p className='text-muted-foreground text-sm'>
        Select two runs to compare.
      </p>
    );
  }

  if (diff.counts.total === 0) {
    return (
      <p className='text-muted-foreground text-sm'>
        The resolved job configurations are identical.
      </p>
    );
  }

  return (
    <div className='space-y-5'>
      <RunConfigurationDiffSection
        title={`Added (${diff.counts.added})`}
        status='added'
        entries={diff.added}
      />
      <RunConfigurationDiffSection
        title={`Removed (${diff.counts.removed})`}
        status='removed'
        entries={diff.removed}
      />
      <RunConfigurationDiffSection
        title={`Modified (${diff.counts.modified})`}
        status='modified'
        entries={diff.modified}
      />
    </div>
  );
};

const RunPicker = ({
  label,
  runs,
  value,
  onChange,
}: {
  label: string;
  runs: readonly OrtRunSummary[];
  value: number | undefined;
  onChange: (runIndex: number) => void;
}) => {
  const id = useId();
  const selected = runs.find((run) => run.index === value);

  return (
    <div className='flex min-w-0 flex-col gap-1.5'>
      <Label htmlFor={id} className='label-caps text-muted-foreground'>
        {label}
      </Label>
      <Select
        value={value?.toString() ?? ''}
        onValueChange={(next) => onChange(Number.parseInt(next))}
      >
        <SelectTrigger id={id} className='w-full min-w-0'>
          {/* The run and its revision; the list also gives the creation time. */}
          <SelectValue placeholder='Pick a run'>
            {selected && (
              <span className='flex min-w-0 items-baseline gap-2'>
                <span className='shrink-0'>Run {selected.index}</span>
                <span className='text-muted-foreground truncate font-mono text-xs'>
                  {selected.revision}
                </span>
              </span>
            )}
          </SelectValue>
        </SelectTrigger>
        <SelectContent className='max-w-[min(32rem,calc(100vw-2rem))]'>
          {runs.map((run) => (
            <SelectItem key={run.index} value={run.index.toString()}>
              <span className='flex min-w-0 items-baseline gap-2'>
                <span className='shrink-0'>Run {run.index}</span>
                <span className='text-muted-foreground shrink-0 text-xs'>
                  {formatTimestamp(run.createdAt)}
                </span>
                <span className='text-muted-foreground truncate font-mono text-xs'>
                  {run.revision}
                </span>
              </span>
            </SelectItem>
          ))}
        </SelectContent>
      </Select>
    </div>
  );
};

/** A muted dash for a count or change that is not known, such as of a job that did not finish. */
const NotAvailable = () => (
  <span className='text-muted-foreground' title='Not available'>
    <span aria-hidden>—</span>
    <span className='sr-only'>Not available</span>
  </span>
);

const Count = ({ count }: { count: number | undefined }) =>
  count === undefined ? <NotAvailable /> : count.toLocaleString();

/** The counts of both runs side by side with the change, one row per category. */
const StatisticsComparison = ({
  before,
  after,
}: {
  before: ComparedRun;
  after: ComparedRun;
}) => {
  const rows = compareRunStatistics(before, after);
  const beforeIndex = before.summary.index;

  return (
    // Narrower padding on phones, and run headings that may wrap there, so that the four columns
    // fit.
    <div className='@container'>
      <table className='w-full text-sm tabular-nums'>
        <thead>
          <tr className='label-caps text-muted-foreground h-8 border-b'>
            <th scope='col' className='pr-2 text-left font-medium @md:pr-3'>
              Category
            </th>
            <th
              scope='col'
              className='px-2 text-right font-medium @md:px-3 @md:whitespace-nowrap'
            >
              Run {beforeIndex}
            </th>
            <th
              scope='col'
              className='px-2 text-right font-medium @md:px-3 @md:whitespace-nowrap'
            >
              Run {after.summary.index}
            </th>
            <th scope='col' className='pl-2 text-right font-medium @md:pl-3'>
              Change
            </th>
          </tr>
        </thead>
        <tbody>
          {rows.map((row) => (
            <tr key={row.key} className='h-9 border-b last:border-b-0'>
              <th scope='row' className='pr-2 text-left font-normal @md:pr-3'>
                {row.label}
              </th>
              <td className='px-2 text-right @md:px-3'>
                <Count count={row.before} />
              </td>
              <td className='px-2 text-right @md:px-3'>
                <Count count={row.after} />
              </td>
              <td className='pl-2 text-right @md:pl-3'>
                {row.change ? (
                  <span title={describeCountChange(row.change, beforeIndex)}>
                    <span
                      aria-hidden
                      className={countChangeClassName(row.change)}
                    >
                      {row.change.text}
                    </span>
                    <span className='sr-only'>
                      {describeCountChange(row.change, beforeIndex)}
                    </span>
                  </span>
                ) : (
                  <NotAvailable />
                )}
              </td>
            </tr>
          ))}
        </tbody>
      </table>
    </div>
  );
};

const ComparisonSection = ({
  title,
  meta,
  children,
}: {
  title: string;
  meta?: React.ReactNode;
  children: React.ReactNode;
}) => (
  <section className='flex flex-col gap-2'>
    <h3 className='text-md flex flex-wrap items-baseline gap-x-2 font-semibold'>
      {title}
      {meta && (
        <span className='text-muted-foreground text-sm font-normal'>
          {meta}
        </span>
      )}
    </h3>
    {children}
  </section>
);

/** The findings and the configuration of two different runs. */
const RunComparison = ({
  repositoryId,
  before,
  after,
}: {
  repositoryId: number;
  before: OrtRunSummary;
  after: OrtRunSummary;
}) => {
  // A run that has not finished yet keeps changing while the dialog is open.
  const pollUntilFinished = (run: OrtRunSummary) =>
    run.finishedAt ? false : config.pollInterval;

  const beforeStatistics = useQuery({
    ...getRunStatisticsOptions({ path: { runId: before.id } }),
    refetchInterval: pollUntilFinished(before),
  });
  const afterStatistics = useQuery({
    ...getRunStatisticsOptions({ path: { runId: after.id } }),
    refetchInterval: pollUntilFinished(after),
  });
  const beforeRun = useQuery({
    ...getRepositoryRunOptions({
      path: { repositoryId, ortRunIndex: before.index },
    }),
    refetchInterval: pollUntilFinished(before),
  });
  const afterRun = useQuery({
    ...getRepositoryRunOptions({
      path: { repositoryId, ortRunIndex: after.index },
    }),
    refetchInterval: pollUntilFinished(after),
  });
  useRefetchWhenFinished(before, beforeStatistics);
  useRefetchWhenFinished(after, afterStatistics);
  useRefetchWhenFinished(before, beforeRun);
  useRefetchWhenFinished(after, afterRun);

  const beforeConfig = beforeRun.data?.resolvedJobConfigs;
  const afterConfig = afterRun.data?.resolvedJobConfigs;
  const diff =
    beforeConfig && afterConfig
      ? diffResolvedJobConfigs(beforeConfig, afterConfig)
      : undefined;
  const isConfigurationMissing = Boolean(
    beforeRun.data && afterRun.data && (!beforeConfig || !afterConfig)
  );

  return (
    <div className='flex flex-col gap-6'>
      <ComparisonSection title='Findings'>
        {beforeStatistics.isError || afterStatistics.isError ? (
          <p className='text-err text-sm'>
            Unable to load the findings of one or both selected runs.
          </p>
        ) : beforeStatistics.isPending || afterStatistics.isPending ? (
          <p className='text-muted-foreground text-sm'>Loading findings...</p>
        ) : (
          <StatisticsComparison
            before={{ summary: before, statistics: beforeStatistics.data }}
            after={{ summary: after, statistics: afterStatistics.data }}
          />
        )}
      </ComparisonSection>
      <ComparisonSection
        title='Configuration'
        meta={
          diff &&
          diff.counts.total > 0 &&
          formatRunConfigurationDiffSummary(diff)
        }
      >
        <RunConfigurationDiffContent
          diff={diff}
          isLoading={beforeRun.isPending || afterRun.isPending}
          isError={beforeRun.isError || afterRun.isError}
          isConfigurationMissing={isConfigurationMissing}
        />
      </ComparisonSection>
    </div>
  );
};

/**
 * The pickers and the comparison. Mounted on each opening, so that it starts again from the newest
 * two runs.
 */
const RunComparisonBody = ({ repositoryId }: { repositoryId: number }) => {
  // The picked runs; until a run is picked, the newest run is compared with the one before it.
  const [baseRunIndex, setBaseRunIndex] = useState<number>();
  const [comparedRunIndex, setComparedRunIndex] = useState<number>();

  const {
    data: newestRuns,
    isError,
    isFetchedAfterMount,
  } = useQuery({
    ...getRepositoryRunsOptions({
      path: { repositoryId },
      query: { limit: comparisonRunLimit, sort: '-index' },
    }),
    refetchInterval: config.pollInterval,
  });

  const runs = newestRuns?.data ?? [];

  // The newest two runs as they were when the dialog opened, so that a run started since then
  // does not change what is compared. Taken from a successful fetch of this opening rather than
  // from the runs kept since the dialog was last open, which may miss newer runs.
  const [initialRuns, setInitialRuns] = useState<{
    before?: number;
    after?: number;
  }>();
  if (newestRuns && isFetchedAfterMount && !isError && !initialRuns) {
    setInitialRuns({ before: runs[1]?.index, after: runs[0]?.index });
  }

  const before = baseRunIndex ?? initialRuns?.before;
  const after = comparedRunIndex ?? initialRuns?.after;

  const beforeRun = runs.find((run) => run.index === before);
  const afterRun = runs.find((run) => run.index === after);

  const swap = () => {
    setBaseRunIndex(after);
    setComparedRunIndex(before);
  };

  return (
    <>
      <div className='grid grid-cols-[minmax(0,1fr)_auto_minmax(0,1fr)] items-end gap-2'>
        <RunPicker
          label='Before'
          runs={runs}
          value={before}
          onChange={setBaseRunIndex}
        />
        <Tooltip>
          <TooltipTrigger asChild>
            <Button
              type='button'
              variant='outline'
              size='icon'
              aria-label='Swap the runs'
              onClick={swap}
            >
              <ArrowLeftRight />
            </Button>
          </TooltipTrigger>
          <TooltipContent>Swap the runs</TooltipContent>
        </Tooltip>
        <RunPicker
          label='After'
          runs={runs}
          value={after}
          onChange={setComparedRunIndex}
        />
      </div>

      <div className='-mr-2 min-h-0 overflow-y-auto overscroll-contain pr-2'>
        {!initialRuns ? (
          isError ? (
            <p className='text-err text-sm'>Unable to load the runs.</p>
          ) : (
            <p className='text-muted-foreground text-sm'>Loading runs...</p>
          )
        ) : beforeRun && afterRun ? (
          beforeRun.index === afterRun.index ? (
            <p className='text-muted-foreground text-sm'>
              Pick two different runs to compare.
            </p>
          ) : (
            <RunComparison
              repositoryId={repositoryId}
              before={beforeRun}
              after={afterRun}
            />
          )
        ) : (
          <p className='text-muted-foreground text-sm'>
            Pick the run before and the run after to compare their findings and
            configuration.
          </p>
        )}
      </div>
    </>
  );
};

/**
 * Compare two runs of a repository: their findings and packages side by side with the change,
 * and the changes in their resolved job configurations.
 */
export function RunComparisonDialog({
  repositoryId,
  open,
  onOpenChange,
}: RunComparisonDialogProps) {
  return (
    <Dialog open={open} onOpenChange={onOpenChange}>
      <DialogContent className='grid max-h-[min(calc(100dvh-2rem),48rem)] grid-rows-[auto_auto_minmax(0,1fr)_auto] overflow-hidden sm:max-w-3xl'>
        <DialogHeader>
          <DialogTitle>Compare runs</DialogTitle>
          <DialogDescription>
            How the findings and the resolved job configuration changed from one
            run to another.
          </DialogDescription>
        </DialogHeader>

        <RunComparisonBody repositoryId={repositoryId} />

        <DialogFooter>
          <DialogClose asChild>
            <Button type='button' variant='outline'>
              Close
            </Button>
          </DialogClose>
        </DialogFooter>
      </DialogContent>
    </Dialog>
  );
}

/**
 * Open a comparison of the newest two runs of a repository, in which any two runs can be picked.
 * Shown only when the repository has two runs or more.
 */
export const CompareRunsButton = ({
  repositoryId,
}: {
  repositoryId: number;
}) => {
  const [open, setOpen] = useState(false);

  // Only the number of runs is needed.
  const { data: runs } = useQuery({
    ...getRepositoryRunsOptions({
      path: { repositoryId },
      query: { limit: 1 },
    }),
    refetchInterval: config.pollInterval,
  });

  if (!runs || runs.pagination.totalCount < 2) return null;

  return (
    <>
      <Button type='button' variant='outline' onClick={() => setOpen(true)}>
        <GitCompare />
        Compare runs
      </Button>
      <RunComparisonDialog
        repositoryId={repositoryId}
        open={open}
        onOpenChange={setOpen}
      />
    </>
  );
};
