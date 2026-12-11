-- =====================================================================
-- Fases 12 a 18 (android/PLAN_FUNCIONES.md):
--   12 · precio y fecha de compra, estadísticas y prendas olvidadas
--   13 · lista de deseos
--   14 · desde cuándo está cada prenda en su estado (lavandería)
--   16 · viajes y su maleta
--   17 · retos
--   18 · motivo y fecha al soltar una prenda, y "me la quedo" por 90 días
-- Todo con RLS (cada quien ve lo suyo) y topes por persona.
-- =====================================================================

-- ---------------------------------------------------------------- prendas
alter table public.prendas
  add column precio          numeric(12, 0) check (precio is null or (precio >= 0 and precio <= 100000000)),
  add column fecha_compra    date check (fecha_compra is null or fecha_compra >= date '1950-01-01'),
  add column estado_desde    timestamptz not null default now(),
  add column motivo_archivo  text check (motivo_archivo in ('donada', 'vendida', 'regalada', 'otro')),
  add column archivada_en    date,
  add column revisar_despues date;

-- Al cambiar el estado se guarda desde cuándo; al salir de "archivada" se borra el motivo.
create function public.marcar_cambio_estado()
returns trigger
language plpgsql
set search_path = ''
as $$
begin
  if new.estado is distinct from old.estado then
    new.estado_desde := now();
    if new.estado = 'archivada' then
      new.archivada_en := coalesce(new.archivada_en, (now() at time zone 'America/Bogota')::date);
    else
      new.archivada_en := null;
      new.motivo_archivo := null;
    end if;
  end if;
  return new;
end;
$$;

create trigger marcar_cambio_estado
  before update of estado on public.prendas
  for each row execute function public.marcar_cambio_estado();

-- La vista se crea con p.*: hay que volver a crearla para que traiga las columnas nuevas.
drop view public.v_prendas;
create view public.v_prendas
with (security_invoker = true) as
select
  p.*,
  c.nombre as categoria,
  c.grupo,
  coalesce(
    (select array_agg(o.nombre order by o.orden)
       from public.prenda_ocasiones po
       join public.ocasiones o on o.id = po.ocasion_id
      where po.prenda_id = p.id),
    '{}'
  ) as ocasiones
from public.prendas p
join public.categorias c on c.id = p.categoria_id;

grant select on public.v_prendas to authenticated;

-- ---------------------------------------------------------------- estadísticas (Fase 12)
-- Las mismas cuentas para la app, la web y el conector de Claude. security invoker: respeta RLS.
create function public.estadisticas_armario()
returns jsonb
language sql
stable
security invoker
set search_path = ''
as $$
  with p as (
    select * from public.v_prendas where estado <> 'archivada'
  ),
  usadas30 as (
    select distinct op.prenda_id
      from public.usos u
      join public.outfit_prendas op on op.outfit_id = u.outfit_id
     where u.fecha >= (now() at time zone 'America/Bogota')::date - 30
  )
  select jsonb_build_object(
    'total', (select count(*) from p),
    'usadas_30', (select count(*) from p where p.id in (select prenda_id from usadas30)),
    'por_grupo', (select coalesce(jsonb_object_agg(g.grupo, g.n), '{}'::jsonb)
                    from (select grupo, count(*) as n from p group by grupo) g),
    'colores', (select coalesce(jsonb_agg(jsonb_build_object('color', c.color, 'n', c.n) order by c.n desc), '[]'::jsonb)
                  from (select colores[1] as color, count(*) as n from p
                         where cardinality(colores) > 0 group by colores[1] order by count(*) desc limit 8) c),
    'mas_usadas', (select coalesce(jsonb_agg(t.x order by t.v desc), '[]'::jsonb)
                     from (select jsonb_build_object('id', id, 'nombre', nombre, 'foto_path', foto_path, 'veces_usada', veces_usada) as x,
                                  veces_usada as v
                             from p where veces_usada > 0 order by veces_usada desc, nombre limit 5) t),
    'menos_usadas', (select coalesce(jsonb_agg(t.x order by t.v, t.c), '[]'::jsonb)
                       from (select jsonb_build_object('id', id, 'nombre', nombre, 'foto_path', foto_path, 'veces_usada', veces_usada) as x,
                                    veces_usada as v, creado as c
                               from p where estado = 'disponible' order by veces_usada, creado limit 5) t),
    'costo_por_uso', (select coalesce(jsonb_agg(t.x order by t.costo desc), '[]'::jsonb)
                        from (select jsonb_build_object('id', id, 'nombre', nombre, 'foto_path', foto_path, 'precio', precio,
                                                        'veces_usada', veces_usada,
                                                        'costo', round(precio / greatest(veces_usada, 1))) as x,
                                     precio / greatest(veces_usada, 1) as costo
                                from p where precio is not null) t),
    'valor_total', (select coalesce(sum(precio), 0) from p),
    'con_precio', (select count(*) from p where precio is not null),
    'soltadas_anio', (select count(*) from public.prendas
                       where estado = 'archivada' and motivo_archivo is not null
                         and archivada_en >= date_trunc('year', now() at time zone 'America/Bogota')::date)
  );
$$;

-- Prendas olvidadas: disponibles (no pijama), sin uso en N días o nunca usadas y agregadas hace más de 30.
create function public.prendas_olvidadas(dias integer default 60, limite integer default 10)
returns setof public.v_prendas
language sql
stable
security invoker
set search_path = ''
as $$
  select *
    from public.v_prendas
   where estado = 'disponible'
     and grupo <> 'pijama'
     and (
       (ultimo_uso is not null and ultimo_uso < (now() at time zone 'America/Bogota')::date - greatest(dias, 1))
       or (ultimo_uso is null and creado < now() - interval '30 days')
     )
   order by coalesce(ultimo_uso, creado::date), nombre
   limit least(greatest(limite, 1), 50);
$$;

-- "¿Las sueltas?" (Fase 18): sin uso en 6 meses, no favoritas, no pijama, y sin "me la quedo" vigente.
create function public.prendas_para_soltar(limite integer default 20)
returns setof public.v_prendas
language sql
stable
security invoker
set search_path = ''
as $$
  select *
    from public.v_prendas
   where estado in ('disponible', 'lavanderia', 'prestada')
     and not favorita
     and grupo <> 'pijama'
     and (revisar_despues is null or revisar_despues <= (now() at time zone 'America/Bogota')::date)
     and (
       (ultimo_uso is not null and ultimo_uso < (now() at time zone 'America/Bogota')::date - 180)
       or (ultimo_uso is null and creado < now() - interval '180 days')
     )
   order by coalesce(ultimo_uso, creado::date), nombre
   limit least(greatest(limite, 1), 50);
$$;

grant execute on function public.estadisticas_armario() to authenticated;
grant execute on function public.prendas_olvidadas(integer, integer) to authenticated;
grant execute on function public.prendas_para_soltar(integer) to authenticated;

-- ---------------------------------------------------------------- tope genérico por persona
create function public.tope_por_persona()
returns trigger
language plpgsql
set search_path = ''
as $$
declare
  tope integer := tg_argv[0]::integer;
  cuantos integer;
begin
  execute format('select count(*) from %I.%I where usuario_id = $1', tg_table_schema, tg_table_name)
    into cuantos using new.usuario_id;
  if cuantos >= tope then
    raise exception 'Llegaste al máximo de % registros aquí.', tope using errcode = '23514';
  end if;
  return new;
end;
$$;

-- ---------------------------------------------------------------- lista de deseos (Fase 13)
create table public.deseos (
  id               uuid primary key default gen_random_uuid(),
  usuario_id       uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  nombre           text not null check (char_length(nombre) between 1 and 120),
  categoria_id     smallint references public.categorias (id) on delete set null,
  colores          text[] not null default '{}' check (cardinality(colores) <= 10),
  estampado        text check (char_length(estampado) <= 40),
  formalidad       smallint check (formalidad between 1 and 5),
  calidez          smallint check (calidez between 1 and 5),
  precio_esperado  numeric(12, 0) check (precio_esperado is null or (precio_esperado >= 0 and precio_esperado <= 100000000)),
  nota             text check (char_length(nota) <= 300),
  foto_path        text check (foto_path is null or foto_path like (usuario_id::text || '/deseos/%')),
  origen           text not null default 'manual' check (origen in ('compra', 'hueco', 'manual')),
  creado           timestamptz not null default now()
);
create index deseos_usuario on public.deseos (usuario_id, creado desc);
alter table public.deseos enable row level security;
create policy "deseos: los míos" on public.deseos for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));
grant select, insert, update, delete on public.deseos to authenticated;
create trigger tope_deseos before insert on public.deseos
  for each row execute function public.tope_por_persona('200');

-- ---------------------------------------------------------------- viajes y maleta (Fase 16)
create table public.viajes (
  id          uuid primary key default gen_random_uuid(),
  usuario_id  uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  ciudad      text not null check (char_length(ciudad) between 1 and 120),
  lat         double precision not null check (lat between -90 and 90),
  lon         double precision not null check (lon between -180 and 180),
  desde       date not null,
  hasta       date not null,
  opciones    jsonb not null default '{}' check (pg_column_size(opciones) < 20000),
  plan        jsonb not null default '[]' check (pg_column_size(plan) < 60000),
  avisos      text[] not null default '{}' check (cardinality(avisos) <= 30),
  creado      timestamptz not null default now(),
  check (hasta >= desde and hasta - desde <= 13)
);
create index viajes_usuario on public.viajes (usuario_id, desde desc);
alter table public.viajes enable row level security;
create policy "viajes: los míos" on public.viajes for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));
grant select, insert, update, delete on public.viajes to authenticated;
create trigger tope_viajes before insert on public.viajes
  for each row execute function public.tope_por_persona('50');

create table public.viaje_prendas (
  viaje_id         uuid not null references public.viajes (id) on delete cascade,
  prenda_id        uuid not null references public.prendas (id) on delete cascade,
  empacada         boolean not null default false,
  agregada_a_mano  boolean not null default false,
  primary key (viaje_id, prenda_id)
);
alter table public.viaje_prendas enable row level security;
create policy "viaje_prendas: de mis viajes y mis prendas" on public.viaje_prendas for all to authenticated
  using (exists (select 1 from public.viajes v where v.id = viaje_id and v.usuario_id = (select auth.uid())))
  with check (
    exists (select 1 from public.viajes v where v.id = viaje_id and v.usuario_id = (select auth.uid()))
    and exists (select 1 from public.prendas p where p.id = prenda_id and p.usuario_id = (select auth.uid()))
  );
grant select, insert, update, delete on public.viaje_prendas to authenticated;

-- ---------------------------------------------------------------- retos (Fase 17)
create table public.retos (
  id          uuid primary key default gen_random_uuid(),
  usuario_id  uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  tipo        text not null check (tipo in ('sin_repetir_30', 'rescatar_10', 'color_semana', 'capsula_15')),
  inicio      date not null default (now() at time zone 'America/Bogota')::date,
  fin         date not null,
  estado      text not null default 'activo' check (estado in ('activo', 'cumplido', 'abandonado')),
  datos       jsonb not null default '{}' check (pg_column_size(datos) < 20000),
  creado      timestamptz not null default now(),
  check (fin >= inicio and fin - inicio <= 60)
);
create unique index retos_un_activo on public.retos (usuario_id) where estado = 'activo';
alter table public.retos enable row level security;
create policy "retos: los míos" on public.retos for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));
grant select, insert, update, delete on public.retos to authenticated;
create trigger tope_retos before insert on public.retos
  for each row execute function public.tope_por_persona('200');