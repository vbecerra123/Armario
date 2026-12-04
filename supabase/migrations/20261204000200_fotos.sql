-- =====================================================================
-- Armario IA · fotos de prendas en Supabase Storage
-- Bucket privado "prendas". Cada persona guarda sus fotos en una carpeta
-- con su id de usuario:  prendas/<usuario_id>/<prenda_id>.jpg
-- y solo puede ver, subir, cambiar o borrar las de su propia carpeta.
-- =====================================================================

-- 1. Bucket privado: máx. 5 MB por foto, solo imágenes
insert into storage.buckets (id, name, public, file_size_limit, allowed_mime_types)
values ('prendas', 'prendas', false, 5242880, array['image/jpeg', 'image/png', 'image/webp'])
on conflict (id) do nothing;

-- 2. Políticas: solo tu carpeta
create policy "fotos: ver las mías" on storage.objects for select to authenticated
  using (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "fotos: subir a mi carpeta" on storage.objects for insert to authenticated
  with check (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "fotos: reemplazar las mías" on storage.objects for update to authenticated
  using (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text)
  with check (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text);

create policy "fotos: borrar las mías" on storage.objects for delete to authenticated
  using (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text);

-- 3. La prenda guarda la ruta de su foto (reemplaza a foto_drive_id)
drop view public.v_prendas;

alter table public.prendas drop column foto_drive_id;
alter table public.prendas add column foto_path text
  check (foto_path is null or foto_path like (usuario_id::text || '/%'));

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
