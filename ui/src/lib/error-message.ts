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

import { AxiosError } from 'axios';

/** What the server said about a failed request. */
export type RequestErrorDetails = {
  message: string;
  cause?: string;
};

/**
 * The message and cause the server sent for a failed request, or the message of the request
 * itself when the server sent none. Returns `undefined` for errors that do not come from a
 * request.
 */
export const getRequestErrorDetails = (
  error: unknown
): RequestErrorDetails | undefined => {
  if (!(error instanceof AxiosError)) return undefined;

  // The body is the server's, or a proxy's in front of it, so its fields are checked, not trusted.
  const data = error.response?.data as
    { message?: unknown; cause?: unknown } | undefined;
  const message = typeof data?.message === 'string' ? data.message : undefined;
  const cause = typeof data?.cause === 'string' ? data.cause : undefined;

  return {
    message: message || error.message,
    cause,
  };
};

/**
 * The message to show for an error: the server's message and cause of a failed request on
 * separate lines, or the message of any other error.
 */
export const getErrorMessage = (error: unknown): string => {
  const details = getRequestErrorDetails(error);
  if (details) {
    return [details.message, details.cause].filter(Boolean).join('\n');
  }
  if (error instanceof Error && error.message) return error.message;
  if (typeof error === 'string' && error) return error;
  return 'Unknown error.';
};

function wordWrap(text: string, width = 75): string {
  return text
    .split('\n')
    .map((line) => {
      if (line.length <= width) return line;
      const words = line.split(' ');
      const lines: string[] = [];
      let current = '';
      for (const word of words) {
        if (current.length + (current ? 1 : 0) + word.length > width) {
          if (current) lines.push(current);
          current = word;
        } else {
          current = current ? `${current} ${word}` : word;
        }
      }
      if (current) lines.push(current);
      return lines.join('\n');
    })
    .join('\n');
}

/**
 * The text to copy for an error, so that it can be passed on to someone else: the title, the
 * message and the cause, each wrapped at 75 characters. An error that is not a failed request
 * has only its own message.
 */
export function getErrorCopyText(title: string, error: unknown): string {
  const details = getRequestErrorDetails(error);
  if (details) {
    const { message, cause } = details;
    const parts = [
      `Title:\n${wordWrap(title)}`,
      `Message:\n${wordWrap(message)}`,
    ];
    if (cause) parts.push(`Cause:\n${wordWrap(cause)}`);
    return parts.join('\n\n');
  }
  if (
    (error instanceof Error && error.message) ||
    (typeof error === 'string' && error)
  ) {
    return `Title:\n${wordWrap(title)}\n\nMessage:\n${wordWrap(getErrorMessage(error))}`;
  }
  return `Title:\n${wordWrap(title)}\n\nMessage:\nAn unknown error occurred.\n\nCause:\nPlease try again.`;
}
