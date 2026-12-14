/*
 * Copyright (C) 2024 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { Link } from '@tanstack/react-router';

import { QueryBoundary } from '@/components/query-boundary';
import { Skeleton } from '@/components/ui/skeleton';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip';
import { useLatestRepositoryRun } from '@/hooks/use-latest-repository-run';
import { cn, formatTimestamp } from '@/lib/utils';

export const LastRunDate = ({ repoId }: { repoId: number }) => (
  <QueryBoundary
    fallback={
      <div className='flex min-h-10 flex-col gap-1'>
        <Skeleton className='h-4 w-32' />
        <Skeleton className='h-4 w-20' />
      </div>
    }
    resetKey={repoId}
  >
    <LastRunDateInner repoId={repoId} />
  </QueryBoundary>
);

const LastRunDateInner = ({ repoId }: { repoId: number }) => {
  const run = useLatestRepositoryRun(repoId);

  if (!run) return <div className='min-h-10' />;

  const timestamp = run.finishedAt ?? run.createdAt;

  return (
    <div className='flex min-h-10 flex-col items-start'>
      {/* The date opens the run, as the repository itself opens on its runs. */}
      <Tooltip>
        <TooltipTrigger asChild>
          <Link
            to='/organizations/$orgId/products/$productId/repositories/$repoId/runs/$runIndex'
            params={{
              orgId: run.organizationId.toString(),
              productId: run.productId.toString(),
              repoId: run.repositoryId.toString(),
              runIndex: run.index.toString(),
            }}
            className={cn('link', !run.finishedAt && 'italic')}
          >
            {formatTimestamp(timestamp)}
          </Link>
        </TooltipTrigger>
        <TooltipContent>{new Date(timestamp).toUTCString()}</TooltipContent>
      </Tooltip>
      {run.userDisplayName &&
        (run.userDisplayName.username ? (
          <Tooltip>
            <TooltipTrigger className='cursor-pointer'>
              {run.userDisplayName.fullName}
            </TooltipTrigger>
            <TooltipContent>{run.userDisplayName.username}</TooltipContent>
          </Tooltip>
        ) : (
          <span>{run.userDisplayName.fullName}</span>
        ))}
    </div>
  );
};
