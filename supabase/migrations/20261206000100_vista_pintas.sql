-- =====================================================================
-- Armario IA · "Ver cómo se ve": imagen de la pinta completa hecha con IA
-- - outfits.vista_path: ruta en Storage (bucket prendas, carpeta de la persona) de la imagen generada.
-- - usos_ia acepta el tipo 'vestir' para el tope diario por persona.
-- =====================================================================

alter table public.outfits add column vista_path text
  check (vista_path is null or (char_length(vista_path) <= 300 and vista_path like '%/pintas/%'));

alter table public.usos_ia drop constraint usos_ia_tipo_check;
alter table public.usos_ia add constraint usos_ia_tipo_check
  check (tipo in ('asistente', 'analizar', 'planchar', 'vestir'));

create or replace function public.reservar_uso_ia(p_tipo text, p_limite integer)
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
  if p_tipo not in ('asistente', 'analizar', 'planchar', 'vestir') then raise exception 'Tipo de uso no válido'; end if;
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
