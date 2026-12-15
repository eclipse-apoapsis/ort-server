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

import { useQueryClient } from '@tanstack/react-query';
import { RotateCw, TriangleAlert } from 'lucide-react';

import { CopyToClipboard } from '@/components/copy-to-clipboard';
import { Button } from '@/components/ui/button';
import { getErrorCopyText, getErrorMessage } from '@/lib/error-message';
import { cn } from '@/lib/utils';

type LoadErrorProps = {
  error: unknown;
  /** What could not be loaded, such as "secrets". */
  what?: string;
  /** Called by "Try again". By default, every query of the page that failed is fetched again. */
  onRetry?: () => void;
  className?: string;
};

/**
 * A load failure shown where the data would be: what could not be loaded, the server's message
 * in a mono block, "Try again" and a button that copies the error to pass it on.
 */
export const LoadError = ({
  error,
  what = 'data',
  onRetry,
  className,
}: LoadErrorProps) => {
  const queryClient = useQueryClient();
  const title = `Could not load ${what}.`;

  const retry =
    onRetry ??
    (() =>
      queryClient.refetchQueries({
        type: 'active',
        predicate: (query) => query.state.status === 'error',
      }));

  return (
    <div
      role='alert'
      className={cn('flex flex-col items-start gap-2 py-2', className)}
    >
      <p className='flex items-center gap-2 text-sm font-medium'>
        <TriangleAlert className='text-err size-4 shrink-0' />
        {title}
      </p>
      <pre className='bg-muted text-muted-foreground max-w-full overflow-auto rounded-xs px-3 py-2 font-mono text-xs break-words whitespace-pre-wrap'>
        {getErrorMessage(error)}
      </pre>
      <div className='flex flex-wrap items-center gap-2'>
        <Button type='button' variant='outline' size='sm' onClick={retry}>
          <RotateCw />
          Try again
        </Button>
        <CopyToClipboard
          copyText={getErrorCopyText(title, error)}
          tooltipText='Copy the error'
        />
      </div>
    </div>
  );
};
