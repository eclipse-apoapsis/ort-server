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

import { render, screen } from '@testing-library/react';
import { expect, it } from 'vitest';

import { PayloadView } from '@/components/payload-view';

it('shows the payload as highlighted JSON', async () => {
  const payload = { revision: 'main', attempts: 2, dryRun: false };
  render(
    <PayloadView
      id='payload'
      title='Request'
      description='The request of the run.'
      payload={payload}
    />
  );

  const key = await screen.findByText('"revision"');
  expect(key.getAttribute('style')).toMatch(/--shiki-light:.*--shiki-dark:/);
  const block = screen.getByRole('group', { name: 'The request of the run.' });
  expect(JSON.parse(block.textContent)).toEqual(payload);
});
