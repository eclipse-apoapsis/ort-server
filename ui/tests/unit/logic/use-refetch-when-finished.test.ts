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

import { renderHook } from '@testing-library/react';
import { describe, expect, it, vi } from 'vitest';

import { useRefetchWhenFinished } from '@/hooks/use-refetch-when-finished';

const running = { id: 1, finishedAt: undefined };
const finished = { id: 1, finishedAt: '2026-01-01T00:10:00Z' };
const otherFinished = { id: 2, finishedAt: '2026-01-01T00:10:00Z' };

type Run = { id: number; finishedAt?: string } | undefined;

const renderWatching = (run: Run, isFetching = false) => {
  const refetch = vi.fn();
  const rendered = renderHook(
    ({ run, isFetching }) =>
      useRefetchWhenFinished(run, { refetch, isFetching }),
    { initialProps: { run, isFetching } }
  );

  return { refetch, rerender: rendered.rerender };
};

describe('useRefetchWhenFinished', () => {
  it('fetches once more when a running run finishes', () => {
    const { refetch, rerender } = renderWatching(running);

    expect(refetch).not.toHaveBeenCalled();

    rerender({ run: finished, isFetching: false });
    rerender({ run: finished, isFetching: false });

    expect(refetch).toHaveBeenCalledTimes(1);
  });

  it('does not fetch again for a run that had finished already', () => {
    const { refetch, rerender } = renderWatching(finished);
    rerender({ run: finished, isFetching: false });

    expect(refetch).not.toHaveBeenCalled();
  });

  it('waits for a request that started before the run finished', () => {
    const { refetch, rerender } = renderWatching(running, true);

    rerender({ run: finished, isFetching: true });

    expect(refetch).not.toHaveBeenCalled();

    rerender({ run: finished, isFetching: false });

    expect(refetch).toHaveBeenCalledTimes(1);
  });

  it('does not fetch when a running run is replaced by a finished one or goes away', () => {
    const replaced = renderWatching(running);
    replaced.rerender({ run: otherFinished, isFetching: false });

    const removed = renderWatching(running);
    removed.rerender({ run: undefined, isFetching: false });

    expect(replaced.refetch).not.toHaveBeenCalled();
    expect(removed.refetch).not.toHaveBeenCalled();
  });
});
