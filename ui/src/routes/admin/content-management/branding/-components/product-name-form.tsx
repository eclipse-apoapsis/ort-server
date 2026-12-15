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

import { zodResolver } from '@hookform/resolvers/zod';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  getServerSettingByKeyOptions,
  setServerSettingByKeyMutation,
} from '@/api/@tanstack/react-query.gen';
import { LoadError } from '@/components/load-error';
import { LoadingIndicator } from '@/components/loading-indicator.tsx';
import { SheetSection } from '@/components/page-header';
import { Button } from '@/components/ui/button.tsx';
import { Card, CardContent, CardFooter } from '@/components/ui/card.tsx';
import {
  Form,
  FormControl,
  FormField,
  FormItem,
  FormLabel,
  FormMessage,
} from '@/components/ui/form';
import { Input } from '@/components/ui/input';
import { Switch } from '@/components/ui/switch';
import {
  Tooltip,
  TooltipContent,
  TooltipTrigger,
} from '@/components/ui/tooltip.tsx';
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { ApiError } from '@/lib/api-error';
import { toast, toastError } from '@/lib/toast';
import { showSavedSetting } from './show-saved-setting';

const formSchema = z.object({
  productName: z.string().min(1, 'Product name is required'),
  isEnabled: z.boolean(),
});

export function ProductNameForm() {
  const queryClient = useQueryClient();

  const {
    data: dbProductName,
    isPending: isSettingLoading,
    isLoadingError: isError,
    error,
  } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'MAIN_PRODUCT_NAME' } }),
  });

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    values: {
      productName: dbProductName?.value || '',
      isEnabled: dbProductName?.isEnabled || false,
    },
  });

  const { mutateAsync, isPending } = useMutation({
    ...setServerSettingByKeyMutation(),
    onSuccess() {
      toast.info('Product name saved', {
        description: `Product name saved successfully.`,
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  async function onSubmit(values: z.infer<typeof formSchema>) {
    await mutateAsync({
      body: {
        isEnabled: values.isEnabled,
        value: values.productName,
      },
      path: {
        key: 'MAIN_PRODUCT_NAME',
      },
    });
    showSavedSetting(queryClient, 'MAIN_PRODUCT_NAME', {
      isEnabled: values.isEnabled,
      value: values.productName,
    });
  }

  // The fields and Reset wait while saving, as the form starts over from the saved setting
  // afterwards.
  const isSaving = form.formState.isSubmitting;

  if (isSettingLoading) {
    return <LoadingIndicator />;
  }

  if (isError) {
    return <LoadError what='the product name setting' error={error} />;
  }

  return (
    <SheetSection title='Product Name'>
      <p className='text-muted-foreground max-w-[75ch] text-sm text-pretty'>
        Customize the product name. The toggle specifies whether the default
        product name "ORT Server" should be used or the specified product name.
      </p>
      <Card className='max-w-2xl'>
        <Form {...form}>
          <UnsavedChangesGuard control={form.control} />
          <form onSubmit={form.handleSubmit(onSubmit)} className='space-y-8'>
            <CardContent className='space-y-4'>
              <FormField
                control={form.control}
                name='productName'
                render={({ field }) => (
                  <FormItem>
                    <FormControl>
                      <Input {...field} disabled={isSaving} />
                    </FormControl>
                    <FormMessage />
                  </FormItem>
                )}
              />
              <FormField
                control={form.control}
                name='isEnabled'
                render={({ field }) => (
                  <FormItem className='flex items-center gap-2'>
                    <FormControl>
                      <Switch
                        checked={field.value}
                        onCheckedChange={field.onChange}
                        disabled={isSaving}
                      />
                    </FormControl>
                    <FormLabel>Enable customization</FormLabel>
                    <FormMessage />
                  </FormItem>
                )}
              />
            </CardContent>
            <CardFooter className='flex gap-2'>
              <Tooltip>
                <TooltipTrigger asChild>
                  <Button
                    type='button'
                    variant='outline'
                    onClick={() => form.reset()}
                    disabled={isSaving}
                  >
                    Reset
                  </Button>
                </TooltipTrigger>
                <TooltipContent>
                  Revert to the saved product name and clear unsaved edits.
                </TooltipContent>
              </Tooltip>
              <Button type='submit' disabled={isPending}>
                {isPending ? (
                  <>
                    <span className='sr-only'>Saving ...</span>
                    <Loader2 size={16} className='mx-3 animate-spin' />
                  </>
                ) : (
                  'Save'
                )}
              </Button>
            </CardFooter>
          </form>
        </Form>
      </Card>
    </SheetSection>
  );
}
