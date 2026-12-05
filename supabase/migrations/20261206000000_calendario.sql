-- =====================================================================
-- Armario IA · calendario: pintas planeadas para un día
-- La persona arma (o elige) una pinta para una fecha y, si quiere, para un evento de su día
-- ("Reunión 9:00", "Clase de cálculo"). Los eventos de Google Calendar NO se guardan aquí:
-- se leen en el navegador cada vez; solo queda el título del evento al que se asoció la pinta.
-- =====================================================================

create table public.pintas_planeadas (
  id          uuid primary key default gen_random_uuid(),
  usuario_id  uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  fecha       date not null,
  outfit_id   uuid not null references public.outfits (id) on delete cascade,
  momento     text check (char_length(momento) <= 140),   -- "Reunión con cliente · 9:00"
  evento_id   text check (char_length(evento_id) <= 300), -- id del evento de Google, si vino de uno
  creado      timestamptz not null default now(),
  unique (usuario_id, fecha, outfit_id)
);
create index pintas_planeadas_usuario_fecha on public.pintas_planeadas (usuario_id, fecha);

alter table public.pintas_planeadas enable row level security;

-- Solo las mías, y solo con outfits míos
create policy "mis pintas planeadas" on public.pintas_planeadas for all to authenticated
  using (usuario_id = (select auth.uid()))
  with check (
    usuario_id = (select auth.uid())
    and exists (select 1 from public.outfits o where o.id = outfit_id and o.usuario_id = (select auth.uid()))
  );

grant select, insert, update, delete on public.pintas_planeadas to authenticated;
grant all on public.pintas_planeadas to service_role;

-- Tope para que nadie llene la base: 1000 pintas planeadas por persona
create function public.limitar_pintas_planeadas()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  -- con RLS, el conteo solo ve las de quien inserta
  if (select count(*) from public.pintas_planeadas where usuario_id = new.usuario_id) >= 1000 then
    raise exception 'Llegaste al máximo de 1000 pintas planeadas. Borra algunas antiguas.';
  end if;
  return new;
end;
$$;
revoke execute on function public.limitar_pintas_planeadas() from public, anon, authenticated;

create trigger limitar_pintas_planeadas before insert on public.pintas_planeadas
  for each row execute function public.limitar_pintas_planeadas();
