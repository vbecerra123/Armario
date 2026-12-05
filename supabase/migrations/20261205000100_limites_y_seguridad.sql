-- =====================================================================
-- Armario IA · límites por persona y ajustes de seguridad
-- 1. Tope diario de uso de IA por persona (asistente, llenar datos, planchar), contado de forma
--    atómica para que varias peticiones al mismo tiempo no se salten el tope.
-- 2. Máximo de prendas y de fotos por persona (el plan gratis tiene 1 GB de Storage para todos).
-- 3. La función del trigger de registro no se puede llamar por la API.
-- =====================================================================

-- 1. ------------------------------------------------------------------ uso de IA
create table public.usos_ia (
  id          bigint generated always as identity primary key,
  usuario_id  uuid not null default auth.uid() references auth.users (id) on delete cascade,
  tipo        text not null check (tipo in ('asistente', 'analizar', 'planchar')),
  creado      timestamptz not null default now()
);
create index usos_ia_usuario_tipo_creado on public.usos_ia (usuario_id, tipo, creado desc);

alter table public.usos_ia enable row level security;
-- Cada quien puede ver lo que ha usado; nadie lo escribe ni lo borra directo (solo reservar_uso_ia).
create policy "uso de ia: ver el mío" on public.usos_ia for select to authenticated
  using (usuario_id = (select auth.uid()));
revoke all on public.usos_ia from anon, authenticated;
grant select on public.usos_ia to authenticated;
grant all on public.usos_ia to service_role;

-- Reserva un uso si la persona no ha llegado al tope de las últimas 24 h. Devuelve cuántos le quedan
-- después de este (>= 0) o -1 si ya llegó al tope. El candado por persona y tipo evita que dos
-- peticiones simultáneas cuenten el mismo cupo. Las funciones la llaman con el token de la persona.
create function public.reservar_uso_ia(p_tipo text, p_limite integer)
returns integer
language plpgsql
security definer
set search_path = ''
as $$
declare
  yo uuid := auth.uid();
  usados integer;
begin
  if yo is null then raise exception 'Inicia sesión' using errcode = '28000'; end if;
  if p_tipo not in ('asistente', 'analizar', 'planchar') then raise exception 'Tipo de uso no válido'; end if;
  perform pg_advisory_xact_lock(hashtextextended(yo::text || ':' || p_tipo, 0));
  select count(*) into usados from public.usos_ia
   where usuario_id = yo and tipo = p_tipo and creado > now() - interval '24 hours';
  if usados >= p_limite then return -1; end if;
  insert into public.usos_ia (usuario_id, tipo) values (yo, p_tipo);
  return p_limite - usados - 1;
end;
$$;
revoke all on function public.reservar_uso_ia(text, integer) from public, anon;
grant execute on function public.reservar_uso_ia(text, integer) to authenticated;

-- "planchar" ahora se cuenta en usos_ia (las filas viejas se pasan para no reiniciar el tope de hoy)
insert into public.usos_ia (usuario_id, tipo, creado)
select usuario_id, 'planchar', creado from public.planchados_foto;
drop table public.planchados_foto;

-- 2. ------------------------------------------------------------------ máximos por persona
create function public.limitar_prendas()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  -- con RLS, el conteo solo ve las prendas de quien inserta
  if (select count(*) from public.prendas where usuario_id = new.usuario_id) >= 500 then
    raise exception 'Llegaste al máximo de 500 prendas. Archiva o borra alguna para agregar más.';
  end if;
  return new;
end;
$$;
create trigger limitar_prendas before insert on public.prendas
  for each row execute function public.limitar_prendas();

-- Fotos: máximo 600 archivos por persona (cada prenda tiene 1; deja margen para reemplazos)
drop policy "fotos: subir a mi carpeta" on storage.objects;
create policy "fotos: subir a mi carpeta" on storage.objects for insert to authenticated
  with check (
    bucket_id = 'prendas'
    and (storage.foldername(name))[1] = (select auth.uid())::text
    and (select count(*) from storage.objects o
          where o.bucket_id = 'prendas' and (storage.foldername(o.name))[1] = (select auth.uid())::text) < 600
  );

-- 3. ------------------------------------------------------------------ funciones que no deben llamarse por la API
revoke execute on function public.crear_perfil_nuevo_usuario() from public, anon, authenticated;
revoke execute on function public.limitar_prendas() from public, anon, authenticated;
