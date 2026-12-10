-- Límites para las categorías propias (20261209000000_categorias_personales.sql).
-- categorias.id es smallint y lo comparten todas las cuentas: sin un tope, una sola cuenta podría
-- agotar los ids y nadie más podría crear categorías. También se valida el nombre en la base,
-- no solo en la app (la app ya corta a 40 caracteres).

alter table public.categorias
  add constraint categorias_nombre_largo
  check (char_length(btrim(nombre)) between 1 and 40);

create or replace function public.validar_nombre_categoria_personal()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.usuario_id is not null then
    if (select count(*) from public.categorias c where c.usuario_id = new.usuario_id) >= 30 then
      raise exception 'Llegaste al máximo de 30 categorías propias.'
        using errcode = '23514';
    end if;

    if exists (
      select 1
        from public.categorias c
       where lower(c.nombre) = lower(new.nombre)
         and (c.usuario_id is null or c.usuario_id = new.usuario_id)
    ) then
      raise exception 'Ya existe una categoría con ese nombre.'
        using errcode = '23505';
    end if;
  end if;
  return new;
end;
$$;
