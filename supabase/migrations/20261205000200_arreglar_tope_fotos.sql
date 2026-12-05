-- =====================================================================
-- Armario IA · quita el tope de 600 fotos por persona
-- La política anterior contaba las fotos con una consulta a storage.objects dentro de una política
-- de storage.objects, y Postgres la rechaza ("infinite recursion detected in policy"): ninguna foto subía.
-- Se vuelve a la política original: cada persona sube solo a su carpeta, sin tope de cantidad.
-- (El tope de 500 prendas sigue, y el bucket sigue limitando cada foto a 5 MB.)
-- =====================================================================

drop policy "fotos: subir a mi carpeta" on storage.objects;
create policy "fotos: subir a mi carpeta" on storage.objects for insert to authenticated
  with check (bucket_id = 'prendas' and (storage.foldername(name))[1] = (select auth.uid())::text);
