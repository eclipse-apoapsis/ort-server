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

import type { ControllerRenderProps, RefCallBack } from 'react-hook-form';

import type { PreconfiguredPluginOption } from '@/api';

export type ScannerScope = 'both' | 'packages' | 'projects';

/** The props shared by the inputs that edit the value of one plugin option. */
export type OptionInputProps = {
  field: ControllerRenderProps;
  option: PreconfiguredPluginOption;
};

/**
 * The props of an option input that is focused through its own element, so that a picked
 * error of the option can focus it. The field's ref is passed on its own, as the React lint
 * rules forbid reading a ref from an object during render.
 */
export type FocusableOptionInputProps = OptionInputProps & {
  focusRef: RefCallBack;
};
