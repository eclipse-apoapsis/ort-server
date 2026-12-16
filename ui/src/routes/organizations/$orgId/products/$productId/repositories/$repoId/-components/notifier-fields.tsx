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

import { PlusIcon, TrashIcon } from 'lucide-react';
import { useFieldArray, UseFormReturn, useWatch } from 'react-hook-form';

import { Button } from '@/components/ui/button';
import {
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import { Label } from '@/components/ui/label';
import { jobConfigFields } from '@/lib/job-config-fields';
import { cn } from '@/lib/utils';
import { CreateRunFormValues } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components';
import {
  JobSection,
  SwitchField,
} from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/form-section';
import { summarizeNotifier } from '@/routes/organizations/$orgId/products/$productId/repositories/$repoId/_repo-layout/create-run/-components/section-summaries';

type NotifierFieldsProps = {
  form: UseFormReturn<CreateRunFormValues>;
  isSuperuser: boolean;
};

export const NotifierFields = ({ form, isSuperuser }: NotifierFieldsProps) => {
  const { fields, append, remove } = useFieldArray({
    name: 'jobConfigs.notifier.recipientAddresses',
    control: form.control,
  });
  const recipientAddresses = useWatch({
    control: form.control,
    name: 'jobConfigs.notifier.recipientAddresses',
  });

  return (
    <JobSection
      control={form.control}
      job='notifier'
      summary={summarizeNotifier(recipientAddresses)}
    >
      <div>
        <div>
          <Label className='font-semibold'>
            {jobConfigFields['notifier.recipientAddresses'].label}
          </Label>
        </div>
        {fields.map((field, index) => (
          <div
            key={field.id}
            className='my-2 flex flex-row items-end space-x-2'
          >
            <div className='flex-auto'>
              <FormField
                control={form.control}
                name={`jobConfigs.notifier.recipientAddresses.${index}.email`}
                render={({ field }) => (
                  <FormItem>
                    <FormLabel className={cn(index > 0 && 'sr-only')}>
                      {index === 0
                        ? 'E-mail address'
                        : `E-mail address ${index + 1}`}
                    </FormLabel>
                    <FormControl>
                      <Input {...field} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>
            <Button
              type='button'
              variant='outline'
              size='icon'
              aria-label={`Remove recipient ${index + 1}`}
              onClick={() => {
                remove(index);
              }}
            >
              <TrashIcon className='text-err h-4 w-4' />
            </Button>
          </div>
        ))}
        <Button
          size='sm'
          className='mt-2'
          variant='outline'
          type='button'
          onClick={() => {
            append({ email: '' });
          }}
        >
          Add recipient address
          <PlusIcon className='ml-1 h-4 w-4' />
        </Button>
      </div>
      {isSuperuser && (
        <SwitchField
          control={form.control}
          name='jobConfigs.notifier.keepAliveWorker'
          label={jobConfigFields['notifier.keepAliveWorker'].label}
          description={jobConfigFields['notifier.keepAliveWorker'].description}
        />
      )}
    </JobSection>
  );
};
