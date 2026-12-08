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

import { useQuery } from '@tanstack/react-query';
import { Link, useRouterState } from '@tanstack/react-router';
import {
  Building2,
  House,
  Info,
  Shield,
  SlidersHorizontal,
  User,
  X,
} from 'lucide-react';
import { useEffect, useRef, useSyncExternalStore } from 'react';

import { getServerSettingByKeyOptions } from '@/api/@tanstack/react-query.gen';
import homeIcon from '@/assets/home-icon.svg';
import { OrgSwitcher } from '@/components/org-switcher';
import { useRail } from '@/components/rail-context';
import { useUser } from '@/hooks/use-user';
import { cn } from '@/lib/utils';

export const PRODUCT_NAME = 'ORT Server';

export const railItemClass =
  'relative flex h-8 w-full items-center gap-2 px-5 text-sm text-rail-foreground transition-colors duration-100 hover:bg-rail-active hover:text-rail-highlight focus-visible:outline-offset-[-2px]';

export const railActiveClass =
  'bg-rail-active font-medium text-rail-highlight before:absolute before:inset-y-0 before:left-0 before:w-0.5 before:bg-brand';

const Brand = () => {
  const { data: name } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'MAIN_PRODUCT_NAME' } }),
  });
  const { data: icon } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'HOME_ICON_URL' } }),
  });
  const { data: iconDark } = useQuery({
    ...getServerSettingByKeyOptions({ path: { key: 'HOME_ICON_URL_DARK' } }),
  });

  const productName = name?.isEnabled && name.value ? name.value : PRODUCT_NAME;

  // The rail is dark in both modes, so the icon for dark mode comes first. Custom icons fall
  // back to each other and finally to the default icon.
  let src = homeIcon;
  if (icon?.isEnabled) {
    src = iconDark?.value || icon.value || homeIcon;
  }

  return (
    <Link
      to='/'
      // The whole name is part of the branding, so a name that does not fit beside the icon
      // moves to a row of its own below it instead of being cut off.
      className='text-rail-highlight text-md tracking-heading flex min-h-14 min-w-0 flex-wrap items-center gap-x-2.5 gap-y-1.5 px-5 py-3 font-semibold'
    >
      <img
        src={src}
        alt=''
        className='h-6 w-auto max-w-24 shrink-0 object-contain'
      />
      <span className='leading-tight break-words'>{productName}</span>
    </Link>
  );
};

/**
 * The navigation of the pages outside an organization and the administration,
 * which have no sections of their own.
 */
const GlobalNav = () => {
  const { isSuperuser } = useUser();
  const items = [
    { to: '/', label: 'Home', icon: House, exact: true },
    {
      to: '/organizations',
      label: 'Organizations',
      icon: Building2,
      exact: true,
    },
    ...(isSuperuser
      ? [{ to: '/admin', label: 'Administration', icon: Shield, exact: false }]
      : []),
    { to: '/profile', label: 'Profile', icon: User, exact: false },
    {
      to: '/settings',
      label: 'Preferences',
      icon: SlidersHorizontal,
      exact: true,
    },
    { to: '/about', label: 'About', icon: Info, exact: true },
  ] as const;

  return (
    <nav aria-label='General' className='mt-3 flex flex-col'>
      {items.map((item) => (
        <Link
          key={item.to}
          to={item.to}
          className={railItemClass}
          activeProps={{ className: railActiveClass, 'aria-current': 'page' }}
          activeOptions={{ exact: item.exact }}
        >
          <item.icon className='size-4 shrink-0' />
          {item.label}
        </Link>
      ))}
    </nav>
  );
};

const DESKTOP = '(min-width: 48rem)';

/** Whether the screen is wide enough for the rail to stand beside the page. */
const useIsDesktop = () =>
  useSyncExternalStore(
    (onChange) => {
      const query = window.matchMedia(DESKTOP);
      query.addEventListener('change', onChange);
      return () => query.removeEventListener('change', onChange);
    },
    () => window.matchMedia(DESKTOP).matches
  );

export const AppRail = ({
  slotRef,
}: {
  slotRef: (element: HTMLDivElement | null) => void;
}) => {
  const { open, setOpen } = useRail();
  const isDesktop = useIsDesktop();
  const railRef = useRef<HTMLElement>(null);
  const href = useRouterState({
    select: (state) => state.location.href,
  });
  // Organizations and the administration put their own sections in the rail.
  const hasSections = useRouterState({
    select: (state) =>
      state.matches.some(
        (match) =>
          match.routeId.startsWith('/organizations/$orgId') ||
          match.routeId.startsWith('/admin')
      ),
  });

  // Close the drawer on every navigation, also one that only changes the search.
  useEffect(() => {
    setOpen(false);
  }, [href, setOpen]);

  // The drawer exists only on narrow screens.
  useEffect(() => {
    if (isDesktop) setOpen(false);
  }, [isDesktop, setOpen]);

  // An open drawer takes the focus, closes with Escape and gives the focus back when it closes.
  useEffect(() => {
    if (!open) return;
    const previous = document.activeElement as HTMLElement | null;
    railRef.current?.querySelector<HTMLElement>('a, button')?.focus();
    const onKeyDown = (event: KeyboardEvent) => {
      if (event.key === 'Escape') setOpen(false);
    };
    document.addEventListener('keydown', onKeyDown);
    return () => {
      document.removeEventListener('keydown', onKeyDown);
      previous?.focus();
    };
  }, [open, setOpen]);

  return (
    <>
      <div
        aria-hidden
        onClick={() => setOpen(false)}
        className={cn(
          'fixed inset-0 z-40 bg-black/40 transition-opacity duration-200 md:hidden',
          open ? 'opacity-100' : 'pointer-events-none opacity-0'
        )}
      />
      <aside
        ref={railRef}
        // A closed drawer is off the screen, so its links must not take the focus either.
        inert={!isDesktop && !open}
        className={cn(
          'bg-rail text-rail-foreground fixed inset-y-0 left-0 z-50 flex w-[232px] shrink-0 flex-col overflow-y-auto transition-transform duration-300 ease-(--ease-out-expo) md:sticky md:top-0 md:z-auto md:h-screen md:translate-x-0',
          open ? 'translate-x-0' : '-translate-x-full'
        )}
        aria-label='Main navigation'
      >
        <div className='flex items-center justify-between'>
          <Brand />
          <button
            type='button'
            onClick={() => setOpen(false)}
            className='hover:bg-rail-active mr-3 grid size-8 shrink-0 place-items-center rounded-sm md:hidden'
          >
            <X className='size-4' />
            <span className='sr-only'>Close navigation</span>
          </button>
        </div>
        <OrgSwitcher />
        {!hasSections && <GlobalNav />}
        <div ref={slotRef} className='flex flex-col pb-6' />
      </aside>
    </>
  );
};
