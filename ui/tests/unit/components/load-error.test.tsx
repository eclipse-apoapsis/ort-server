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

import {
  QueryClient,
  QueryClientProvider,
  useQuery,
} from '@tanstack/react-query';
import { render, screen } from '@testing-library/react';
import userEvent from '@testing-library/user-event';
import { AxiosError, type AxiosResponse } from 'axios';
import type { ReactNode } from 'react';
import { describe, expect, it, vi } from 'vitest';

import { LoadError } from '@/components/load-error';

const serverError = (
  data: unknown = {
    message: 'Database unavailable.',
    cause: 'Connection refused.',
  }
) =>
  new AxiosError(
    'Request failed with status code 500',
    '500',
    undefined,
    undefined,
    { status: 500, data } as AxiosResponse
  );

const renderWithClient = (ui: ReactNode, queryClient = new QueryClient()) =>
  render(<QueryClientProvider client={queryClient}>{ui}</QueryClientProvider>);

describe('LoadError', () => {
  it('names what failed and shows the message and cause of the server', () => {
    renderWithClient(<LoadError what='secrets' error={serverError()} />);

    const alert = screen.getByRole('alert');
    expect(alert).toHaveTextContent('Could not load secrets.');
    expect(alert).toHaveTextContent('Database unavailable.');
    expect(alert).toHaveTextContent('Connection refused.');
    expect(alert).not.toHaveTextContent('status code 500');
  });

  it('shows the message of the request when the server sent no text', async () => {
    const user = userEvent.setup();
    const writeText = vi
      .spyOn(navigator.clipboard, 'writeText')
      .mockResolvedValue(undefined);
    renderWithClient(
      <LoadError
        what='secrets'
        error={serverError({ message: ['Unavailable'], cause: { code: 1 } })}
      />
    );

    expect(screen.getByRole('alert')).toHaveTextContent(
      'Request failed with status code 500'
    );
    await user.click(screen.getByRole('button', { name: 'Copy the error' }));
    expect(writeText).toHaveBeenCalledExactlyOnceWith(
      'Title:\nCould not load secrets.\n\nMessage:\nRequest failed with status code 500'
    );
  });

  it('fetches the failed queries of the page again', async () => {
    const queryClient = new QueryClient({
      defaultOptions: { queries: { retry: false } },
    });
    const queryFn = vi
      .fn()
      .mockRejectedValueOnce(serverError())
      .mockResolvedValue('Loaded secrets');
    const Secrets = () => {
      const { data, error } = useQuery({ queryKey: ['secrets'], queryFn });
      return error ? <LoadError what='secrets' error={error} /> : data;
    };
    renderWithClient(<Secrets />, queryClient);

    await userEvent
      .setup()
      .click(await screen.findByRole('button', { name: 'Try again' }));

    expect(await screen.findByText('Loaded secrets')).toBeInTheDocument();
    expect(queryFn).toHaveBeenCalledTimes(2);
  });

  it('calls its own retry when given', async () => {
    const onRetry = vi.fn();
    renderWithClient(<LoadError error={serverError()} onRetry={onRetry} />);

    await userEvent
      .setup()
      .click(screen.getByRole('button', { name: 'Try again' }));

    expect(onRetry).toHaveBeenCalledOnce();
  });

  it('copies the title, message and cause of the error', async () => {
    const user = userEvent.setup();
    const writeText = vi
      .spyOn(navigator.clipboard, 'writeText')
      .mockResolvedValue(undefined);
    renderWithClient(<LoadError what='secrets' error={serverError()} />);

    await user.click(screen.getByRole('button', { name: 'Copy the error' }));

    expect(writeText).toHaveBeenCalledExactlyOnceWith(
      'Title:\nCould not load secrets.\n\nMessage:\nDatabase unavailable.\n\nCause:\nConnection refused.'
    );
  });

  it('copies the message of an error that is not a failed request', async () => {
    const user = userEvent.setup();
    const writeText = vi
      .spyOn(navigator.clipboard, 'writeText')
      .mockResolvedValue(undefined);
    renderWithClient(
      <LoadError what='secrets' error={new Error('Invalid configuration.')} />
    );

    await user.click(screen.getByRole('button', { name: 'Copy the error' }));

    expect(writeText).toHaveBeenCalledExactlyOnceWith(
      'Title:\nCould not load secrets.\n\nMessage:\nInvalid configuration.'
    );
  });
});
