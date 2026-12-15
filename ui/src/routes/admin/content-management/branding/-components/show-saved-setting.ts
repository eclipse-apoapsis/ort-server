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

import type { QueryClient } from '@tanstack/react-query';

import type { ServerSetting, ServerSettingKey } from '@/api';
import { getServerSettingByKeyQueryKey } from '@/api/@tanstack/react-query.gen';

/**
 * Show a saved server setting everywhere it is used, including the form it was saved from, which
 * starts over from it. It is loaded again in the background, in case the server changed it, but
 * neither waiting for that nor its failure holds up the form.
 */
export const showSavedSetting = (
  queryClient: QueryClient,
  key: ServerSettingKey,
  setting: ServerSetting
) => {
  const queryKey = getServerSettingByKeyQueryKey({ path: { key } });

  queryClient.setQueryData(queryKey, setting);
  void queryClient.invalidateQueries({ queryKey });
};
