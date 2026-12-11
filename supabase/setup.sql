-- Habits: one private row per account, holding that account's data as JSON.
-- Run once in Supabase: SQL Editor > New query > paste > Run.

create table if not exists public.habit_data (
  user_id    uuid primary key default auth.uid() references auth.users (id) on delete cascade,
  data       jsonb not null,
  rev        bigint not null default 1,
  updated_at timestamptz not null default now()
);

-- Row-level security: a signed-in account can only see and change its own row.
alter table public.habit_data enable row level security;

drop policy if exists "read own row" on public.habit_data;
drop policy if exists "add own row" on public.habit_data;
drop policy if exists "change own row" on public.habit_data;

create policy "read own row" on public.habit_data
  for select to authenticated using ((select auth.uid()) = user_id);
create policy "add own row" on public.habit_data
  for insert to authenticated with check ((select auth.uid()) = user_id);
create policy "change own row" on public.habit_data
  for update to authenticated using ((select auth.uid()) = user_id) with check ((select auth.uid()) = user_id);

-- Signed-out visitors get nothing; signed-in accounts get only what the policies allow.
revoke all on public.habit_data from anon;
grant select, insert, update on public.habit_data to authenticated;
