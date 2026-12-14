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

import { describe, expect, it } from 'vitest';

import { rerunPayload } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/-components/rerun-payload';
import { createOrtRun } from '../fixtures/create-run';

const run = createOrtRun({
  revision: 'develop',
  resolvedRevision: '0a945b8c3d',
  scopes: { includes: [{ pattern: 'compile' }] },
  jobConfigs: {
    analyzer: {
      allowDynamicVersions: true,
      keepAliveWorker: true,
      keepAlivePhases: ['ANALYSIS'],
    },
    advisor: { advisors: ['OSV'], keepAliveWorker: true },
    scanner: null,
    reporter: { formats: ['WebApp'], keepAliveWorker: true },
  },
});

describe('rerunPayload', () => {
  it('runs on the latest commit of the revision or on the commit the run resolved', () => {
    expect(rerunPayload(run, false, true).revision).toBe('develop');
    expect(rerunPayload(run, true, true).revision).toBe('0a945b8c3d');
  });

  it('keeps the rest of the request of the run', () => {
    expect(rerunPayload(run, false, true)).toEqual({
      revision: 'develop',
      scopes: { includes: [{ pattern: 'compile' }] },
      labels: {},
      jobConfigs: run.jobConfigs,
    });
  });

  it('leaves out the options to keep workers alive for users who are not superusers', () => {
    expect(rerunPayload(run, false, false).jobConfigs).toEqual({
      analyzer: { allowDynamicVersions: true },
      advisor: { advisors: ['OSV'] },
      scanner: null,
      reporter: { formats: ['WebApp'] },
    });
  });

  it('does not change the run', () => {
    rerunPayload(run, true, false);

    expect(run.jobConfigs.analyzer?.keepAliveWorker).toBe(true);
    expect(run.jobConfigs.reporter?.keepAliveWorker).toBe(true);
  });
});
