-- =====================================================================
-- Armario IA · registro de fotos "planchadas" con IA
-- Cada vez que la función "planchar-prenda" devuelve una foto se guarda una fila,
-- para poner un tope diario por persona (el modelo de imágenes es de pago).
-- Solo se puede ver y agregar: sin update/delete, nadie se borra el contador.
-- =====================================================================

create table public.planchados_foto (
  id bigint generated always as identity primary key,
  usuario_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  modelo text,
  creado timestamptz not null default now()
);

create index planchados_foto_usuario_creado on public.planchados_foto (usuario_id, creado desc);

alter table public.planchados_foto enable row level security;

create policy "planchados: ver los míos" on public.planchados_foto for select to authenticated
  using (usuario_id = (select auth.uid()));

create policy "planchados: registrar los míos" on public.planchados_foto for insert to authenticated
  with check (usuario_id = (select auth.uid()));

grant select, insert on public.planchados_foto to authenticated;
grant all on public.planchados_foto to service_role;
