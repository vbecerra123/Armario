-- =====================================================================
-- Armario IA · esquema inicial
-- Tablas, catálogos predefinidos, seguridad por fila (RLS) y triggers.
-- Cada persona solo puede ver y modificar sus propios datos.
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. PERFILES (1 a 1 con auth.users; las contraseñas las guarda Supabase Auth)
-- ---------------------------------------------------------------------
create table public.perfiles (
  id                 uuid primary key references auth.users (id) on delete cascade,
  apodo              text not null default '',
  ciudad             text not null default 'Bogotá',
  lat                double precision not null default 4.7110,
  lon                double precision not null default -74.0721,
  estilo             text not null default '',          -- descripción libre de su estilo
  colores_favoritos  text[] not null default '{}',
  colores_evitar     text[] not null default '{}',
  drive_carpeta_id   text,                               -- carpeta de fotos en su Google Drive
  onboarding_listo   boolean not null default false,
  creado             timestamptz not null default now(),
  actualizado        timestamptz not null default now()
);

-- Crea el perfil automáticamente al registrarse (correo o Google)
create function public.crear_perfil_nuevo_usuario()
returns trigger
language plpgsql
security definer
set search_path = ''
as $$
begin
  insert into public.perfiles (id, apodo)
  values (
    new.id,
    coalesce(
      new.raw_user_meta_data ->> 'apodo',
      new.raw_user_meta_data ->> 'full_name',
      split_part(new.email, '@', 1),
      ''
    )
  );
  return new;
end;
$$;

create trigger al_crear_usuario
  after insert on auth.users
  for each row execute function public.crear_perfil_nuevo_usuario();

-- ---------------------------------------------------------------------
-- 2. CATÁLOGOS PREDEFINIDOS (solo lectura para los usuarios)
-- ---------------------------------------------------------------------
create table public.categorias (
  id      smallint generated always as identity primary key,
  nombre  text not null unique,
  grupo   text not null check (grupo in
            ('superior', 'inferior', 'completo', 'abrigo', 'calzado', 'accesorio', 'pijama', 'deporte')),
  orden   smallint not null default 0
);

create table public.ocasiones (
  id      smallint generated always as identity primary key,
  nombre  text not null unique,
  orden   smallint not null default 0
);

insert into public.categorias (nombre, grupo, orden) values
  -- superior
  ('camiseta', 'superior', 10), ('camisa', 'superior', 11), ('blusa', 'superior', 12),
  ('top', 'superior', 13), ('polo', 'superior', 14), ('buzo', 'superior', 15),
  ('suéter', 'superior', 16), ('chaleco', 'superior', 17),
  -- inferior
  ('jean', 'inferior', 20), ('pantalón', 'inferior', 21), ('falda', 'inferior', 22),
  ('short', 'inferior', 23), ('sudadera (pantalón)', 'inferior', 24), ('leggings', 'inferior', 25),
  -- pieza completa
  ('vestido', 'completo', 30), ('enterizo', 'completo', 31), ('overol', 'completo', 32),
  -- abrigo
  ('chaqueta', 'abrigo', 40), ('abrigo', 'abrigo', 41), ('blazer', 'abrigo', 42),
  ('chompa', 'abrigo', 43), ('impermeable', 'abrigo', 44), ('cárdigan', 'abrigo', 45),
  -- calzado
  ('tenis', 'calzado', 50), ('zapatos', 'calzado', 51), ('botas', 'calzado', 52),
  ('botines', 'calzado', 53), ('sandalias', 'calzado', 54), ('tacones', 'calzado', 55),
  ('mocasines', 'calzado', 56), ('pantuflas', 'calzado', 57),
  -- accesorios
  ('bolso', 'accesorio', 60), ('cinturón', 'accesorio', 61), ('gorra', 'accesorio', 62),
  ('bufanda', 'accesorio', 63), ('gafas', 'accesorio', 64), ('joyería', 'accesorio', 65),
  ('reloj', 'accesorio', 66), ('paraguas', 'accesorio', 67),
  -- casa / deporte
  ('pijama', 'pijama', 70), ('ropa deportiva', 'deporte', 80);

insert into public.ocasiones (nombre, orden) values
  ('diario', 1), ('universidad', 2), ('oficina', 3), ('reunión formal', 4), ('cita', 5),
  ('fiesta', 6), ('salida de noche', 7), ('casa', 8), ('dormir', 9), ('deporte', 10),
  ('viaje', 11), ('evento especial', 12);

-- ---------------------------------------------------------------------
-- 3. PRENDAS
-- ---------------------------------------------------------------------
create table public.prendas (
  id             uuid primary key default gen_random_uuid(),
  usuario_id     uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  categoria_id   smallint not null references public.categorias (id),
  nombre         text not null check (char_length(nombre) between 1 and 120),
  colores        text[] not null default '{}',          -- el dominante primero, en minúsculas
  estampado      text not null default 'liso',           -- liso, rayas, cuadros, flores, gráfico...
  material       text,
  formalidad     smallint not null default 2 check (formalidad between 1 and 5), -- 1 pijama … 5 gala
  calidez        smallint not null default 3 check (calidez between 1 and 5),    -- 1 muy fresca … 5 muy abrigada
  apta_lluvia    boolean not null default false,
  foto_drive_id  text,                                   -- id del archivo en Google Drive
  estado         text not null default 'disponible'
                 check (estado in ('disponible', 'lavanderia', 'prestada', 'archivada')),
  favorita       boolean not null default false,
  veces_usada    integer not null default 0,
  ultimo_uso     date,
  notas          text,
  creado         timestamptz not null default now(),
  actualizado    timestamptz not null default now()
);
create index prendas_usuario_idx on public.prendas (usuario_id);
create index prendas_categoria_idx on public.prendas (categoria_id);

create table public.prenda_ocasiones (
  prenda_id   uuid not null references public.prendas (id) on delete cascade,
  ocasion_id  smallint not null references public.ocasiones (id),
  primary key (prenda_id, ocasion_id)
);
create index prenda_ocasiones_ocasion_idx on public.prenda_ocasiones (ocasion_id);

-- ---------------------------------------------------------------------
-- 4. OUTFITS
-- ---------------------------------------------------------------------
create table public.outfits (
  id          uuid primary key default gen_random_uuid(),
  usuario_id  uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  nombre      text not null default '',
  origen      text not null default 'manual' check (origen in ('manual', 'ia')),
  favorito    boolean not null default false,
  creado      timestamptz not null default now()
);
create index outfits_usuario_idx on public.outfits (usuario_id);

create table public.outfit_prendas (
  outfit_id  uuid not null references public.outfits (id) on delete cascade,
  prenda_id  uuid not null references public.prendas (id) on delete cascade,
  capa       text not null default 'base' check (capa in ('base', 'abrigo', 'calzado', 'accesorio')),
  primary key (outfit_id, prenda_id)
);
create index outfit_prendas_prenda_idx on public.outfit_prendas (prenda_id);

-- ---------------------------------------------------------------------
-- 5. CONTEXTO DEL DÍA, SUGERENCIAS Y USOS (de aquí aprende la IA)
-- ---------------------------------------------------------------------
create table public.dias (
  id              uuid primary key default gen_random_uuid(),
  usuario_id      uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  fecha           date not null default (now() at time zone 'America/Bogota')::date,
  animo           text,                 -- "cansado", "con energía", "quiero verme elegante"...
  planes          text,                 -- "universidad y luego cine"
  sale_de_noche   boolean not null default false,
  ciudad_destino  text,                 -- si viaja; null = su ciudad
  clima           jsonb,                -- foto del pronóstico: {temp_min, temp_max, lluvia_prob, franjas:[...]}
  creado          timestamptz not null default now(),
  unique (usuario_id, fecha)
);

create table public.sugerencias (
  id              uuid primary key default gen_random_uuid(),
  usuario_id      uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  dia_id          uuid references public.dias (id) on delete cascade,
  outfit_id       uuid not null references public.outfits (id) on delete cascade,
  explicacion     text,
  puntaje         real,
  estado          text not null default 'propuesta' check (estado in ('propuesta', 'aceptada', 'rechazada')),
  motivo_rechazo  text,                 -- "muy formal", "me da calor", "no me gusta el color"
  creado          timestamptz not null default now()
);
create index sugerencias_usuario_idx on public.sugerencias (usuario_id, creado desc);

create table public.usos (
  id          uuid primary key default gen_random_uuid(),
  usuario_id  uuid not null default auth.uid() references public.perfiles (id) on delete cascade,
  outfit_id   uuid not null references public.outfits (id) on delete cascade,
  dia_id      uuid references public.dias (id) on delete set null,
  fecha       date not null default (now() at time zone 'America/Bogota')::date,
  valoracion  smallint check (valoracion between 1 and 5),
  comentario  text,
  creado      timestamptz not null default now()
);
create index usos_usuario_idx on public.usos (usuario_id, fecha desc);

-- Al registrar un uso, suma 1 a cada prenda del outfit y actualiza su último uso
create function public.contar_uso_prendas()
returns trigger
language plpgsql
security invoker
set search_path = ''
as $$
begin
  update public.prendas p
     set veces_usada = p.veces_usada + 1,
         ultimo_uso  = greatest(coalesce(p.ultimo_uso, new.fecha), new.fecha)
    from public.outfit_prendas op
   where op.outfit_id = new.outfit_id
     and op.prenda_id = p.id;
  return new;
end;
$$;

create trigger al_registrar_uso
  after insert on public.usos
  for each row execute function public.contar_uso_prendas();

-- Mantiene la columna "actualizado"
create function public.tocar_actualizado()
returns trigger language plpgsql set search_path = '' as $$
begin
  new.actualizado := now();
  return new;
end;
$$;
create trigger perfiles_actualizado before update on public.perfiles
  for each row execute function public.tocar_actualizado();
create trigger prendas_actualizado before update on public.prendas
  for each row execute function public.tocar_actualizado();

-- ---------------------------------------------------------------------
-- 6. VISTA CÓMODA PARA LA APP Y EL MCP (respeta RLS: security_invoker)
-- ---------------------------------------------------------------------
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

-- ---------------------------------------------------------------------
-- 7. SEGURIDAD POR FILA (RLS)
-- ---------------------------------------------------------------------
alter table public.perfiles         enable row level security;
alter table public.categorias       enable row level security;
alter table public.ocasiones        enable row level security;
alter table public.prendas          enable row level security;
alter table public.prenda_ocasiones enable row level security;
alter table public.outfits          enable row level security;
alter table public.outfit_prendas   enable row level security;
alter table public.dias             enable row level security;
alter table public.sugerencias      enable row level security;
alter table public.usos             enable row level security;

-- Catálogos: cualquiera con sesión puede leerlos, nadie los modifica desde la app
create policy "leer categorias" on public.categorias for select to authenticated using (true);
create policy "leer ocasiones"  on public.ocasiones  for select to authenticated using (true);

-- Perfil: solo el propio (se crea con el trigger; se borra al borrar la cuenta)
create policy "ver mi perfil" on public.perfiles for select to authenticated
  using (id = (select auth.uid()));
create policy "editar mi perfil" on public.perfiles for update to authenticated
  using (id = (select auth.uid())) with check (id = (select auth.uid()));

-- Tablas con dueño directo
create policy "mis prendas" on public.prendas for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));
create policy "mis outfits" on public.outfits for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));
create policy "mis dias" on public.dias for all to authenticated
  using (usuario_id = (select auth.uid())) with check (usuario_id = (select auth.uid()));

-- Sugerencias y usos: además, el outfit (y el día) referenciado debe ser mío
create policy "mis sugerencias" on public.sugerencias for all to authenticated
  using (usuario_id = (select auth.uid()))
  with check (
    usuario_id = (select auth.uid())
    and exists (select 1 from public.outfits o where o.id = outfit_id and o.usuario_id = (select auth.uid()))
    and (dia_id is null or exists (select 1 from public.dias d where d.id = dia_id and d.usuario_id = (select auth.uid())))
  );
create policy "mis usos" on public.usos for all to authenticated
  using (usuario_id = (select auth.uid()))
  with check (
    usuario_id = (select auth.uid())
    and exists (select 1 from public.outfits o where o.id = outfit_id and o.usuario_id = (select auth.uid()))
    and (dia_id is null or exists (select 1 from public.dias d where d.id = dia_id and d.usuario_id = (select auth.uid())))
  );

-- Tablas puente: dueño a través de la prenda / el outfit (y no se puede meter ropa ajena en un outfit)
create policy "ocasiones de mis prendas" on public.prenda_ocasiones for all to authenticated
  using (exists (select 1 from public.prendas p where p.id = prenda_id and p.usuario_id = (select auth.uid())))
  with check (exists (select 1 from public.prendas p where p.id = prenda_id and p.usuario_id = (select auth.uid())));
create policy "prendas de mis outfits" on public.outfit_prendas for all to authenticated
  using (exists (select 1 from public.outfits o where o.id = outfit_id and o.usuario_id = (select auth.uid())))
  with check (
    exists (select 1 from public.outfits o where o.id = outfit_id and o.usuario_id = (select auth.uid()))
    and exists (select 1 from public.prendas p where p.id = prenda_id and p.usuario_id = (select auth.uid()))
  );

-- Nadie anónimo toca nada
revoke all on all tables in schema public from anon;
