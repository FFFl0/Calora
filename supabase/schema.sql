-- Calora cloud schema for Supabase (Postgres + PostgREST).
-- Run in the Supabase SQL editor. Every table is private to its owner via RLS.
-- Columns mirror the @SerialName fields of the Room entities in the app.

create table if not exists public.profiles (
  user_id uuid primary key references auth.users on delete cascade,
  sex text not null, age int not null, height_cm double precision not null,
  start_weight_kg double precision not null, target_weight_kg double precision not null,
  activity text not null, goal text not null,
  kcal_target int not null, protein_g int not null, fat_g int not null, carbs_g int not null,
  auto_targets boolean not null default true,
  updated_at bigint not null
);

create table if not exists public.foods (
  id text primary key,
  user_id uuid not null references auth.users on delete cascade,
  name text not null, name_en text default '', brand text default '', barcode text,
  kcal_100 double precision not null, protein_100 double precision not null,
  fat_100 double precision not null, carbs_100 double precision not null,
  serving_g double precision not null default 100, category text default '',
  source text not null, image_url text,
  updated_at bigint not null, deleted boolean not null default false
);

create table if not exists public.diary_entries (
  id uuid primary key,
  user_id uuid not null references auth.users on delete cascade,
  date bigint not null,            -- LocalDate.toEpochDay()
  meal text not null, food_id text, name text not null, brand text default '',
  grams double precision not null,
  kcal_100 double precision not null, protein_100 double precision not null,
  fat_100 double precision not null, carbs_100 double precision not null,
  estimated boolean not null default false,
  eaten_at bigint not null, updated_at bigint not null, deleted boolean not null default false
);
create index if not exists diary_user_date on public.diary_entries (user_id, date);

create table if not exists public.weights (
  id uuid primary key,
  user_id uuid not null references auth.users on delete cascade,
  date bigint not null, weight_kg double precision not null, note text default '',
  updated_at bigint not null, deleted boolean not null default false
);

create table if not exists public.day_logs (
  user_id uuid not null references auth.users on delete cascade,
  date bigint not null, activity_kcal int not null default 0, note text default '',
  updated_at bigint not null,
  primary key (user_id, date)
);

create table if not exists public.recipes (
  id uuid primary key,
  user_id uuid not null references auth.users on delete cascade,
  name text not null, yield_g double precision not null, servings int not null,
  instructions text default '', food_id text not null,
  ingredients jsonb not null default '[]',
  updated_at bigint not null, deleted boolean not null default false
);

-- Added in app 1.0.7; safe to re-run on an existing project.
alter table public.day_logs add column if not exists water_ml int not null default 0;
alter table public.day_logs add column if not exists steps int not null default 0;

-- Incremental pull uses updated_at > last_sync.
create index if not exists foods_user_upd on public.foods (user_id, updated_at);
create index if not exists diary_user_upd on public.diary_entries (user_id, updated_at);
create index if not exists weights_user_upd on public.weights (user_id, updated_at);
create index if not exists day_logs_user_upd on public.day_logs (user_id, updated_at);
create index if not exists recipes_user_upd on public.recipes (user_id, updated_at);

do $$
declare t text;
begin
  foreach t in array array['profiles','foods','diary_entries','weights','day_logs','recipes'] loop
    execute format('alter table public.%I enable row level security', t);
    execute format('drop policy if exists "own rows" on public.%I', t);
    execute format('create policy "own rows" on public.%I for all using (auth.uid() = user_id) with check (auth.uid() = user_id)', t);
  end loop;
end $$;

-- ─────────────────────────────────────────────────────────────────────────────
-- Community recipes with moderation.
-- A user submits one of their recipes (status 'pending'); a moderator approves or
-- rejects it; approved recipes are readable by everyone, including signed-out
-- clients (anon key), and appear in every user's recipe catalogue.
--
-- Make someone a moderator (SQL editor):
--   insert into public.moderators (user_id) select id from auth.users where email = 'you@example.com';
-- ─────────────────────────────────────────────────────────────────────────────

create table if not exists public.moderators (
  user_id uuid primary key references auth.users on delete cascade
);
alter table public.moderators enable row level security;
drop policy if exists "see own moderator row" on public.moderators;
create policy "see own moderator row" on public.moderators for select using (auth.uid() = user_id);

create or replace function public.is_moderator() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.moderators where user_id = auth.uid());
$$;

create table if not exists public.community_recipes (
  id uuid primary key,                       -- the author's local recipe id
  author_id uuid not null references auth.users on delete cascade default auth.uid(),
  author_name text not null default '',
  title text not null check (char_length(title) between 2 and 80),
  servings int not null check (servings between 1 and 50),
  yield_g double precision not null check (yield_g between 10 and 20000),
  -- [{name, grams, kcal_100, protein_100, fat_100, carbs_100}]
  ingredients jsonb not null check (jsonb_typeof(ingredients) = 'array' and jsonb_array_length(ingredients) between 1 and 60),
  steps jsonb not null default '[]' check (jsonb_typeof(steps) = 'array' and jsonb_array_length(steps) <= 40),
  photo_url text,
  status text not null default 'pending' check (status in ('pending', 'approved', 'rejected')),
  reject_reason text not null default '',
  reviewed_by uuid references auth.users on delete set null,
  reviewed_at bigint,
  created_at bigint not null,
  updated_at bigint not null
);
create index if not exists community_status on public.community_recipes (status, updated_at);
create index if not exists community_author on public.community_recipes (author_id);

alter table public.community_recipes enable row level security;
drop policy if exists "read approved, own or as moderator" on public.community_recipes;
drop policy if exists "submit own as pending" on public.community_recipes;
drop policy if exists "resubmit own as pending" on public.community_recipes;
drop policy if exists "moderators review" on public.community_recipes;
drop policy if exists "delete own or as moderator" on public.community_recipes;

create policy "read approved, own or as moderator" on public.community_recipes for select
  using (status = 'approved' or author_id = auth.uid() or public.is_moderator());
-- Authors can only ever write 'pending': every edit goes back to moderation.
create policy "submit own as pending" on public.community_recipes for insert
  with check (author_id = auth.uid() and status = 'pending' and reviewed_by is null);
create policy "resubmit own as pending" on public.community_recipes for update
  using (author_id = auth.uid())
  with check (author_id = auth.uid() and status = 'pending');

-- A row going back to 'pending' loses the previous review, whoever sent it.
create or replace function public.community_reset_review() returns trigger
language plpgsql as $$
begin
  if new.status = 'pending' then
    new.reviewed_by := null; new.reviewed_at := null; new.reject_reason := '';
  end if;
  return new;
end $$;
drop trigger if exists community_reset_review on public.community_recipes;
create trigger community_reset_review before insert or update on public.community_recipes
  for each row execute function public.community_reset_review();
create policy "moderators review" on public.community_recipes for update
  using (public.is_moderator()) with check (public.is_moderator());
create policy "delete own or as moderator" on public.community_recipes for delete
  using (author_id = auth.uid() or public.is_moderator());

grant select on public.community_recipes to anon;

-- Likes: one per user and recipe; a trigger keeps community_recipes.likes current.
alter table public.community_recipes add column if not exists likes int not null default 0;

create table if not exists public.community_likes (
  recipe_id uuid not null references public.community_recipes on delete cascade,
  user_id uuid not null references auth.users on delete cascade default auth.uid(),
  created_at bigint not null default (extract(epoch from now()) * 1000)::bigint,
  primary key (recipe_id, user_id)
);
alter table public.community_likes enable row level security;
drop policy if exists "own likes" on public.community_likes;
create policy "own likes" on public.community_likes for all
  using (user_id = auth.uid())
  with check (user_id = auth.uid() and exists (
    select 1 from public.community_recipes r where r.id = recipe_id and r.status = 'approved'));

create or replace function public.community_count_likes() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  perform set_config('calora.counting', 'on', true);
  update public.community_recipes
     set likes = (select count(*) from public.community_likes where recipe_id = coalesce(new.recipe_id, old.recipe_id))
   where id = coalesce(new.recipe_id, old.recipe_id);
  perform set_config('calora.counting', 'off', true);
  return null;
end $$;
drop trigger if exists community_count_likes on public.community_likes;
create trigger community_count_likes after insert or delete on public.community_likes
  for each row execute function public.community_count_likes();

-- Authors can't set the like counter themselves.
create or replace function public.community_keep_likes() returns trigger
language plpgsql as $$
begin
  if current_setting('calora.counting', true) is distinct from 'on' then
    if tg_op = 'INSERT' then new.likes := 0; else new.likes := old.likes; end if;
  end if;
  return new;
end $$;
drop trigger if exists community_keep_likes on public.community_recipes;
create trigger community_keep_likes before insert or update on public.community_recipes
  for each row execute function public.community_keep_likes();

-- Recipe photos: public read; each user writes only inside a folder named by their id.
insert into storage.buckets (id, name, public) values ('recipe-photos', 'recipe-photos', true)
  on conflict (id) do nothing;
drop policy if exists "recipe photos: upload own" on storage.objects;
drop policy if exists "recipe photos: replace own" on storage.objects;
create policy "recipe photos: upload own" on storage.objects for insert to authenticated
  with check (bucket_id = 'recipe-photos' and (storage.foldername(name))[1] = auth.uid()::text);
create policy "recipe photos: replace own" on storage.objects for update to authenticated
  using (bucket_id = 'recipe-photos' and (storage.foldername(name))[1] = auth.uid()::text);
-- Deleting through the API also needs read access to the rows (the bucket is public anyway).
drop policy if exists "recipe photos: read" on storage.objects;
create policy "recipe photos: read" on storage.objects for select
  using (bucket_id = 'recipe-photos');
-- Authors delete their own photos; moderators delete any when removing a recipe.
drop policy if exists "recipe photos: delete own or as moderator" on storage.objects;
create policy "recipe photos: delete own or as moderator" on storage.objects for delete to authenticated
  using (bucket_id = 'recipe-photos' and ((storage.foldername(name))[1] = auth.uid()::text or public.is_moderator()));

-- ─────────────────────────────────────────────────────────────────────────────
-- Table privileges. Newer Supabase projects don't grant the API roles access to
-- new tables automatically; RLS above still decides which rows each user sees.
-- ─────────────────────────────────────────────────────────────────────────────
grant usage on schema public to anon, authenticated;
grant select, insert, update, delete on
  public.profiles, public.foods, public.diary_entries, public.weights, public.day_logs, public.recipes,
  public.community_recipes, public.community_likes
  to authenticated;
grant select on public.moderators to authenticated;
grant select on public.community_recipes to anon;
grant execute on function public.is_moderator() to anon, authenticated;

-- Account deletion from the app (Профиль → Удалить аккаунт). Every table above
-- references auth.users with on delete cascade, so this removes all the user's rows.
create or replace function public.delete_my_account() returns void
language plpgsql security definer set search_path = public as $$
begin
  if auth.uid() is null then raise exception 'not signed in'; end if;
  delete from auth.users where id = auth.uid();
end $$;
revoke execute on function public.delete_my_account() from public, anon;
grant execute on function public.delete_my_account() to authenticated;
