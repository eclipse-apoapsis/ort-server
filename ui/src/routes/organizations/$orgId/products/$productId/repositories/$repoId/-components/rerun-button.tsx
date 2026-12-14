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
import { Link } from '@tanstack/react-router';
import { Loader2, Repeat } from 'lucide-react';
import { useId, useState } from 'react';

import type { OrtRun } from '@/api';
import { getRepositoryRunOptions } from '@/api/@tanstack/react-query.gen';
import { ActionTooltipTrigger } from '@/components/action-tooltip-trigger';
import { Button } from '@/components/ui/button';
import { Label } from '@/components/ui/label';
import {
  Popover,
  PopoverContent,
  PopoverTrigger,
} from '@/components/ui/popover';
import { RadioGroup, RadioGroupItem } from '@/components/ui/radio-group';
import { Tooltip, TooltipContent } from '@/components/ui/tooltip';
import { useStartRun } from '@/hooks/use-start-run';
import { useUser } from '@/hooks/use-user';
import { toast, toastError } from '@/lib/toast';
import { rerunPayload } from './rerun-payload';

type RerunButtonProps = {
  orgId: string;
  productId: string;
  repoId: string;
  runIndex: number;
  canTriggerRun: boolean;
  /** Show only the icon, as in the actions of a list. */
  compact?: boolean;
};

type Revision = 'latest' | 'same';

/** The commit the rerun can run on, and the choice between the latest and the same commit. */
const RevisionChoice = ({
  run,
  value,
  onValueChange,
}: {
  run: OrtRun;
  value: Revision;
  onValueChange: (value: Revision) => void;
}) => {
  const id = useId();
  const { revision, resolvedRevision } = run;
  // A run started without a revision runs on the default branch of the repository.
  const branch = revision ? (
    <span className='font-mono'>{revision}</span>
  ) : (
    'the default branch'
  );

  if (!resolvedRevision || resolvedRevision === revision) {
    return (
      <p className='text-sm wrap-anywhere'>
        {resolvedRevision ? (
          <>
            Runs on commit{' '}
            <span className='font-mono'>{resolvedRevision.slice(0, 7)}</span>
          </>
        ) : (
          <>Runs on {branch}</>
        )}
      </p>
    );
  }

  return (
    <RadioGroup
      aria-label='Revision'
      value={value}
      onValueChange={(value) => onValueChange(value as Revision)}
      className='gap-2'
    >
      <div className='flex items-start gap-2'>
        <RadioGroupItem id={`${id}-latest`} value='latest' className='mt-0.5' />
        <Label
          htmlFor={`${id}-latest`}
          className='block leading-5 font-normal wrap-anywhere'
        >
          Latest commit of {branch}
        </Label>
      </div>
      <div className='flex items-start gap-2'>
        <RadioGroupItem id={`${id}-same`} value='same' className='mt-0.5' />
        <Label htmlFor={`${id}-same`} className='block leading-5 font-normal'>
          Same commit as run {run.index}{' '}
          <span className='text-muted-foreground font-mono'>
            {resolvedRevision.slice(0, 7)}
          </span>
        </Label>
      </div>
    </RadioGroup>
  );
};

/**
 * Start a run again with the configuration of an earlier run, after one confirmation, or open the
 * create run form with that configuration to change it first.
 */
export const RerunButton = ({
  orgId,
  productId,
  repoId,
  runIndex,
  canTriggerRun,
  compact = false,
}: RerunButtonProps) => {
  const [open, setOpen] = useState(false);
  const [revision, setRevision] = useState<Revision>('latest');
  const isSuperuser = useUser().isSuperuser || false;

  const run = useQuery({
    ...getRepositoryRunOptions({
      path: { repositoryId: Number.parseInt(repoId), ortRunIndex: runIndex },
    }),
    enabled: open,
  });

  const { startRun, isStarting, isLoading } = useStartRun({
    orgId,
    productId,
    repoId,
    enabled: open,
    onStarted(newRun) {
      setOpen(false);
      toast.info(`Run ${newRun.index} started`, {
        description: `With the configuration of run ${runIndex}.`,
      });
    },
    onError(error) {
      toastError('Could not start the run', error);
    },
  });

  const start = (run: OrtRun) => {
    startRun(rerunPayload(run, revision === 'same', isSuperuser)).catch(() => {
      // The error is shown by onError, and the popover stays open to try again or change the
      // configuration.
    });
  };

  return (
    <Popover
      open={open}
      onOpenChange={(open) => {
        // Each opening starts from the latest commit, also after another run was rerun on its
        // same commit.
        if (open) setRevision('latest');
        setOpen(open);
      }}
    >
      <Tooltip>
        <ActionTooltipTrigger disabled={!canTriggerRun}>
          <PopoverTrigger asChild>
            <Button
              variant='outline'
              size={compact ? 'icon' : 'default'}
              disabled={!canTriggerRun}
              aria-label={compact ? `Rerun run ${runIndex}` : undefined}
            >
              <Repeat />
              {!compact && 'Rerun'}
            </Button>
          </PopoverTrigger>
        </ActionTooltipTrigger>
        <TooltipContent>
          {canTriggerRun
            ? `Start a new run with the configuration of run ${runIndex}`
            : 'Insufficient permissions.'}
        </TooltipContent>
      </Tooltip>
      <PopoverContent
        align='end'
        collisionPadding={16}
        className='max-h-(--radix-popover-content-available-height) w-80 max-w-(--radix-popover-content-available-width) space-y-3 overflow-y-auto'
      >
        <div className='space-y-1'>
          <h2 className='text-md font-semibold'>Rerun run {runIndex}</h2>
          <p className='text-muted-foreground text-sm'>
            Starts a new run with the same configuration.
          </p>
        </div>
        {run.data ? (
          <RevisionChoice
            run={run.data}
            value={revision}
            onValueChange={setRevision}
          />
        ) : (
          <p className='text-muted-foreground text-sm'>
            {run.isError
              ? 'The configuration could not be loaded.'
              : 'Loading the configuration…'}
          </p>
        )}
        <div className='flex flex-wrap justify-end gap-2 pt-1'>
          <Button variant='outline' asChild>
            <Link
              to='/organizations/$orgId/products/$productId/repositories/$repoId/create-run'
              params={{ orgId, productId, repoId }}
              search={{ rerunIndex: runIndex }}
            >
              Change configuration…
            </Link>
          </Button>
          {/* The configuration of a run never changes, so a copy that failed to refresh still
              serves. While the popover closes after a start, a second click must not start
              another run. */}
          {(run.data || !run.isError) && (
            <Button
              disabled={!open || !run.data || isLoading || isStarting}
              onClick={() => run.data && start(run.data)}
            >
              {isStarting && <Loader2 className='animate-spin' />}
              Start run
            </Button>
          )}
        </div>
      </PopoverContent>
    </Popover>
  );
};
