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
