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

import { zodResolver } from '@hookform/resolvers/zod';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';

import { zRepositoryType } from '@/api/zod.gen';
import { OptionalInput } from '@/components/form/optional-input.tsx';
import { HelpButton } from '@/components/help/help-button';
import { Button } from '@/components/ui/button';
import { Card, CardContent, CardFooter } from '@/components/ui/card';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import {
  Select,
  SelectContent,
  SelectItem,
  SelectTrigger,
  SelectValue,
} from '@/components/ui/select';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { getRepositoryTypeLabel } from '@/lib/types';
import { repositoryFormSchema, type RepositoryFormValues } from '@/schemas';

interface EditRepositoryFormProps {
  defaultValues: RepositoryFormValues;
  isPending: boolean;
  /**
   * Save the values. The form stays on the page and starts over from the returned saved values,
   * or from the submitted values if nothing is returned. When the returned promise rejects, the
   * changes stay in the form.
   */
  onSubmit: (
    values: RepositoryFormValues
  ) => Promise<RepositoryFormValues | void> | RepositoryFormValues | void;
}

export const EditRepositoryForm = ({
  defaultValues,
  isPending,
  onSubmit,
}: EditRepositoryFormProps) => {
  const form = useForm<RepositoryFormValues>({
    resolver: zodResolver(repositoryFormSchema),
    defaultValues,
    mode: 'onChange',
  });

  const submit = async (values: RepositoryFormValues) => {
    let saved: RepositoryFormValues | void;
    try {
      saved = await onSubmit(values);
    } catch {
      // The caller reports the error. The changes stay in the form to be saved again.
      return;
    }
    form.reset(saved ?? values);
  };

  return (
    <Card className='max-w-2xl'>
      <Form {...form}>
        <UnsavedChangesGuard control={form.control} />
        <form
          onSubmit={form.handleSubmit(submit)}
          className='flex flex-col gap-6'
        >
          <CardContent className='flex flex-col gap-5'>
            <div className='grid gap-4 md:grid-cols-[minmax(0,1fr)_auto]'>
              <FormField
                control={form.control}
                name='url'
                render={({ field }) => (
                  <FormItem>
                    <div className='flex items-center gap-1'>
                      <FormLabel>URL</FormLabel>
                      <HelpButton topic='repositories#url' />
                    </div>
                    <FormControl autoFocus>
                      <Input {...field} disabled={isPending} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name='type'
                render={({ field }) => (
                  <FormItem>
                    <div className='flex items-center gap-1'>
                      <FormLabel>Type</FormLabel>
                      <HelpButton topic='repositories#type' />
                    </div>
                    <Select
                      onValueChange={field.onChange}
                      value={field.value}
                      disabled={isPending}
                    >
                      <FormControl>
                        <SelectTrigger>
                          <SelectValue placeholder='Select a type' />
                        </SelectTrigger>
                      </FormControl>
                      <SelectContent>
                        {Object.values(zRepositoryType.enum).map((type) => (
                          <SelectItem key={type} value={type}>
                            {getRepositoryTypeLabel(type)}
                          </SelectItem>
                        ))}
                      </SelectContent>
                    </Select>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </div>
            <FormField
              control={form.control}
              name='name'
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Name</FormLabel>
                  <FormControl>
                    <OptionalInput {...field} disabled={isPending} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
            <FormField
              control={form.control}
              name='description'
              render={({ field }) => (
                <FormItem>
                  <FormLabel>Description</FormLabel>
                  <FormControl>
                    <OptionalInput {...field} disabled={isPending} />
                  </FormControl>
                  <FormMessage />
                </FormItem>
              )}
            />
          </CardContent>
          <CardFooter>
            <div className='flex w-full items-center justify-between'>
              <Button
                type='button'
                variant='outline'
                onClick={() => form.reset()}
                disabled={isPending || !form.formState.isDirty}
              >
                Reset
              </Button>
              <Button
                type='submit'
                disabled={isPending || !form.formState.isValid}
              >
                {isPending ? (
                  <>
                    <span className='sr-only'>Editing repository...</span>
                    <Loader2 size={16} className='mx-3 animate-spin' />
                  </>
                ) : (
                  'Save'
                )}
              </Button>
            </div>
          </CardFooter>
        </form>
      </Form>
    </Card>
  );
};
