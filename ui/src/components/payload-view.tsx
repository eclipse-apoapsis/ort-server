/*
 * Copyright (C) 2025 The ORT Server Authors (See <https://github.com/eclipse-apoapsis/ort-server/blob/main/NOTICE>)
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

import { ReactNode } from 'react';

import { CopyToClipboard } from '@/components/copy-to-clipboard';
import { useHighlighter } from '@/hooks/use-highlighter';

type PayloadViewProps = {
  id: string;
  title: string;
  description: ReactNode;
  payload: unknown;
};

/**
 * A payload shown as read-only and syntax-highlighted JSON, with a button to copy it.
 */
export const PayloadView = ({
  id,
  title,
  description,
  payload,
}: PayloadViewProps) => {
  const json = JSON.stringify(payload, null, 2);
  const descriptionId = `${id}-description`;
  const highlight = useHighlighter();

  return (
    <>
      <h3 className='mt-4'>{title}</h3>
      <p id={descriptionId} className='text-muted-foreground text-sm'>
        {description}
      </p>
      <div className='relative mt-2 w-full'>
        {/* The block can be focused, so that it can be scrolled with the keyboard. */}
        <div
          id={id}
          role='group'
          aria-labelledby={descriptionId}
          tabIndex={0}
          className='bg-muted focus-visible:border-ring focus-visible:ring-ring/15 h-96 overflow-y-auto rounded-md border p-3 pr-12 text-xs outline-none focus-visible:ring-[3px] [&_pre]:wrap-anywhere [&_pre]:whitespace-pre-wrap'
        >
          {highlight?.(json, 'json') ?? <pre>{json}</pre>}
        </div>
        <div className='absolute top-2 right-2 z-10'>
          <CopyToClipboard copyText={json} />
        </div>
      </div>
    </>
  );
};
