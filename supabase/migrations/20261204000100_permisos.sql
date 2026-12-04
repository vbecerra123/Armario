-- Armario IA · permisos de tabla (GRANT)
-- RLS decide QUÉ FILAS ve cada persona; estos GRANT permiten usar las tablas.

grant usage on schema public to authenticated, service_role;

grant select on public.categorias, public.ocasiones to authenticated;
grant select, update on public.perfiles to authenticated;

grant select, insert, update, delete on
  public.prendas, public.prenda_ocasiones, public.outfits,
  public.outfit_prendas, public.dias, public.sugerencias, public.usos
to authenticated;

grant select on public.v_prendas to authenticated;

grant all on all tables in schema public to service_role;
grant all on all sequences in schema public to service_role;
