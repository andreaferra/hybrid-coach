-- Registro delle chiamate al coach, usato per limitare l'uso giornaliero per utente.
create table if not exists public.coach_calls (
    id bigint generated always as identity primary key,
    user_id uuid not null references auth.users(id) on delete cascade,
    created_at timestamptz not null default now(),
    input_tokens int,
    output_tokens int
);

create index if not exists coach_calls_user_day on public.coach_calls (user_id, created_at);

-- Solo la Edge Function (service role) legge e scrive: nessuna policy per gli utenti.
alter table public.coach_calls enable row level security;
