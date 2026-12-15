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

import { Eye, Pen, Shield } from 'lucide-react';
import { useState } from 'react';

import { ConfirmDialog } from '@/components/confirm-dialog.tsx';
import { EllipsisIconButton } from '@/components/ellipsis-icon-button.tsx';
import {
  DropdownMenu,
  DropdownMenuContent,
  DropdownMenuItem,
  DropdownMenuTrigger,
} from '@/components/ui/dropdown-menu.tsx';
import type { UserWithRole } from '@/helpers/role-helpers.ts';
import type { AppRow } from '@/hooks/use-app-table';

type Role = UserWithRole['role'];

const roleLabels: Record<Role, string> = {
  ADMIN: 'Admin',
  WRITER: 'Writer',
  READER: 'Reader',
};

type UserRoleRowActionsProps = {
  row: AppRow<UserWithRole>;
  onAssignAdminRole: (user: UserWithRole) => Promise<void>;
  onAssignWriterRole: (user: UserWithRole) => Promise<void>;
  onAssignReaderRole: (user: UserWithRole) => Promise<void>;
  disabled: boolean;
};

/**
 * Render actions for assigning hierarchy roles to a user. A role is assigned only after the change
 * has been confirmed, because it takes effect at once.
 *
 * @param {UserRoleRowActionsProps} props - The props for the component.
 * @returns {JSX.Element} The rendered component.
 */
export function UserRoleRowActions({
  row,
  onAssignAdminRole,
  onAssignWriterRole,
  onAssignReaderRole,
  ...nativeButtonAttributes // From standard HTML button attributes
}: UserRoleRowActionsProps) {
  const userWithRole: UserWithRole = row.original;
  const { role } = row.original;
  const { username } = row.original.user;
  const [requestedRole, setRequestedRole] = useState<Role | null>(null);

  const assignRole = (newRole: Role) => {
    switch (newRole) {
      case 'ADMIN':
        return onAssignAdminRole(userWithRole);
      case 'WRITER':
        return onAssignWriterRole(userWithRole);
      case 'READER':
        return onAssignReaderRole(userWithRole);
    }
  };

  return (
    <>
      {/* Not modal, so that the menu has let go of the page before the confirmation opens. */}
      <DropdownMenu modal={false}>
        <DropdownMenuTrigger asChild>
          <EllipsisIconButton {...nativeButtonAttributes} />
        </DropdownMenuTrigger>

        <DropdownMenuContent side='bottom' align='end'>
          {role !== 'ADMIN' && (
            <DropdownMenuItem onSelect={() => setRequestedRole('ADMIN')}>
              <div className='flex items-center gap-x-2'>
                <span>Assign ADMIN role</span>
                <Shield size={16} />
              </div>
            </DropdownMenuItem>
          )}

          {role !== 'WRITER' && (
            <DropdownMenuItem onSelect={() => setRequestedRole('WRITER')}>
              <div className='flex items-center gap-x-2'>
                <span>Assign WRITER role</span>
                <Pen size={16} />
              </div>
            </DropdownMenuItem>
          )}

          {role !== 'READER' && (
            <DropdownMenuItem onSelect={() => setRequestedRole('READER')}>
              <div className='flex items-center gap-x-2'>
                <span>Assign READER role</span>
                <Eye size={16} />
              </div>
            </DropdownMenuItem>
          )}
        </DropdownMenuContent>
      </DropdownMenu>

      <ConfirmDialog
        open={requestedRole !== null}
        onOpenChange={(open) => {
          if (!open) setRequestedRole(null);
        }}
        title={
          requestedRole &&
          `Change ${username}'s role from ${roleLabels[role]} to ${roleLabels[requestedRole]}?`
        }
        description='The new role takes effect immediately.'
        confirmLabel='Change role'
        onConfirm={() =>
          requestedRole ? assignRole(requestedRole) : undefined
        }
      />
    </>
  );
}
