-- =====================================================================
-- Armario IA · registro de fotos mejoradas con IA
-- Cada vez que la función "mejorar-foto" mejora una foto se guarda una fila,
-- para poner un tope diario por persona (el modelo de imágenes es de pago).
-- Solo se puede ver y agregar: sin update/delete, nadie se borra el contador.
-- =====================================================================

create table public.mejoras_foto (
  id bigint generated always as identity primary key,
  usuario_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  creado timestamptz not null default now()
);

create index mejoras_foto_usuario_creado on public.mejoras_foto (usuario_id, creado desc);

alter table public.mejoras_foto enable row level security;

create policy "mejoras: ver las mías" on public.mejoras_foto for select to authenticated
  using (usuario_id = (select auth.uid()));

create policy "mejoras: registrar las mías" on public.mejoras_foto for insert to authenticated
  with check (usuario_id = (select auth.uid()));

grant select, insert on public.mejoras_foto to authenticated;
grant all on public.mejoras_foto to service_role;
