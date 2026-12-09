-- Categorías propias por cuenta, además del catálogo global.
alter table public.categorias
  add column usuario_id uuid references auth.users(id) on delete cascade;

alter table public.categorias
  drop constraint if exists categorias_nombre_key;

create unique index categorias_globales_nombre_lower_key
  on public.categorias (lower(nombre))
  where usuario_id is null;

create unique index categorias_personales_nombre_lower_key
  on public.categorias (usuario_id, lower(nombre))
  where usuario_id is not null;

drop policy if exists "leer categorias" on public.categorias;
create policy "leer categorias propias y globales"
  on public.categorias for select to authenticated
  using (usuario_id is null or usuario_id = (select auth.uid()));

create policy "crear categorias propias"
  on public.categorias for insert to authenticated
  with check (usuario_id = (select auth.uid()));

create function public.validar_nombre_categoria_personal()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.usuario_id is not null and exists (
    select 1
      from public.categorias c
     where lower(c.nombre) = lower(new.nombre)
       and (c.usuario_id is null or c.usuario_id = new.usuario_id)
  ) then
    raise exception 'Ya existe una categoría con ese nombre.'
      using errcode = '23505';
  end if;
  return new;
end;
$$;

create trigger validar_nombre_categoria_personal
  before insert on public.categorias
  for each row execute function public.validar_nombre_categoria_personal();

grant select, insert on public.categorias to authenticated;
grant usage on sequence public.categorias_id_seq to authenticated;

create function public.validar_categoria_prenda()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if not exists (
    select 1
      from public.categorias c
     where c.id = new.categoria_id
       and (c.usuario_id is null or c.usuario_id = auth.uid())
  ) then
    raise exception 'La categoría no existe o no pertenece a esta cuenta.'
      using errcode = '23514';
  end if;
  return new;
end;
$$;

create trigger validar_categoria_prenda
  before insert or update of categoria_id on public.prendas
  for each row execute function public.validar_categoria_prenda();
