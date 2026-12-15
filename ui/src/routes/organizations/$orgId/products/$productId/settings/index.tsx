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

import { zodResolver } from '@hookform/resolvers/zod';
import {
  useMutation,
  useQueryClient,
  useSuspenseQuery,
} from '@tanstack/react-query';
import {
  createFileRoute,
  useNavigate,
  useRouter,
} from '@tanstack/react-router';
import { Loader2 } from 'lucide-react';
import { useForm } from 'react-hook-form';
import { z } from 'zod';

import {
  deleteProductMutation,
  getProductOptions,
  patchProductMutation,
} from '@/api/@tanstack/react-query.gen';
import { withProductPermission } from '@/components/authorization';
import { DeleteDialog } from '@/components/delete-dialog';
import { PageHeader, SheetSection } from '@/components/page-header';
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
import { UnsavedChangesGuard } from '@/components/unsaved-changes-guard';
import { useProductPermission } from '@/hooks/use-authorization';
import { ApiError } from '@/lib/api-error';
import { productDeleted, productUpdated } from '@/lib/entity-cache';
import { toast, toastError } from '@/lib/toast';

const formSchema = z.object({
  name: z.string().trim().min(1),
  description: z.string().optional(),
});

const ProductSettingsPage = () => {
  const params = Route.useParams();
  const { isAllowed: canDelete } = useProductPermission(
    Number.parseInt(params.productId),
    'DELETE'
  );
  const navigate = useNavigate();
  const router = useRouter();
  const queryClient = useQueryClient();

  const productId = Number.parseInt(params.productId);

  const { data: product } = useSuspenseQuery({
    ...getProductOptions({
      path: {
        productId,
      },
    }),
  });

  const { mutateAsync, isPending } = useMutation({
    ...patchProductMutation(),
    async onSuccess(data) {
      toast.info('Edit Product', {
        description: `Product "${data.name}" updated successfully.`,
      });
      productUpdated(queryClient, data);
      // The breadcrumb, and through it the document title, is written by the loader of the parent
      // route, which saving on this page does not re-run.
      await router.invalidate();
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  const form = useForm<z.infer<typeof formSchema>>({
    resolver: zodResolver(formSchema),
    defaultValues: {
      name: product.name,
      description: product.description || '',
    },
  });

  async function onSubmit(values: z.infer<typeof formSchema>) {
    const saved = await mutateAsync({
      path: {
        productId: product.id,
      },
      body: {
        name: values.name,
        description: values.description,
      },
    }).catch(() => undefined);
    // The mutation has reported the error. The changes stay in the form to be saved again.
    if (!saved) return;
    // Stay on the page with the saved values as the new starting point of the form.
    form.reset({ name: saved.name, description: saved.description || '' });
  }

  const { mutateAsync: deleteProduct } = useMutation({
    ...deleteProductMutation(),
    onSuccess() {
      toast.info('Delete Product', {
        description: `Product "${product.name}" deleted successfully.`,
      });
      productDeleted(queryClient, product);
      navigate({
        // The deletion has been confirmed, so unsaved changes in the form do not hold it up.
        ignoreBlocker: true,
        to: '/organizations/$orgId',
        params: { orgId: params.orgId },
      });
    },
    onError(error: ApiError) {
      toastError(error.message, error);
    },
  });

  async function handleDelete() {
    await deleteProduct({
      path: {
        productId: productId,
      },
    });
  }

  return (
    <div className='flex flex-col gap-8'>
      <PageHeader
        title='Settings'
        description={`Edit the details of ${product.name} or delete it.`}
      />
      <SheetSection title='Edit product'>
        <Card className='max-w-2xl'>
          <Form {...form}>
            <UnsavedChangesGuard control={form.control} />
            <form
              onSubmit={form.handleSubmit(onSubmit)}
              className='flex flex-col gap-6'
            >
              <CardContent className='flex flex-col gap-5'>
                <FormField
                  control={form.control}
                  name='name'
                  render={({ field }) => (
                    <FormItem>
                      <FormLabel>Name</FormLabel>
                      <FormControl autoFocus>
                        <Input {...field} disabled={isPending} />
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
                        <Input {...field} disabled={isPending} />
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
                  <Button type='submit' disabled={isPending}>
                    {isPending ? (
                      <>
                        <span className='sr-only'>Editing product...</span>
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
      </SheetSection>
      <SheetSection title='Delete product'>
        <Card className='max-w-2xl'>
          <CardContent>
            <div className='flex justify-between'>
              <div>Delete this product</div>
              <DeleteDialog
                thingName={'product'}
                thingId={product.name}
                uiComponent={
                  <Button variant='destructive'>Delete product</Button>
                }
                onDelete={handleDelete}
                disabled={canDelete !== true}
              />
            </div>
          </CardContent>
        </Card>
      </SheetSection>
    </div>
  );
};

export const Route = createFileRoute(
  '/organizations/$orgId/products/$productId/settings/'
)({
  component: withProductPermission('WRITE', ProductSettingsPage),
});
