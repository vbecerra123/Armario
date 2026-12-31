// Historial (PantallaHistorial en la app): lo que te pusiste, por fecha (usos con sus pintas).
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, hoyBogota, COLORES } from './app.js'
import { fechaLarga } from './lib/calendario.js'

montarNav('mas')

const ORDEN_CAPA = { base: 0, abrigo: 1, calzado: 2, accesorio: 3 }

if (await exigirSesion()) cargar()

async function cargar() {
  const { data, error } = await supabase.from('usos')
    .select('id, fecha, outfits(id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre, grupo))))')
    .order('fecha', { ascending: false }).limit(200)
  const caja = $('#lista')
  caja.replaceChildren()
  if (error) return mensaje($('#msg'), traducir(error.message))
  if (!data.length) {
    caja.append(Object.assign(document.createElement('p'), { className: 'sub', textContent: 'Aún no has registrado pintas. Cuando toques "Me lo pongo", aparecerán aquí.' }))
    return
  }
  const prendasDe = (o) => (o?.outfit_prendas ?? []).filter((x) => x.prendas)
    .sort((a, b) => (ORDEN_CAPA[a.capa] ?? 9) - (ORDEN_CAPA[b.capa] ?? 9)).map((x) => x.prendas)
  const urls = await firmar(data.flatMap((u) => prendasDe(u.outfits).map((p) => p.foto_path)))
  const hoy = hoyBogota()
  for (const u of data) {
    const t = document.createElement('article'); t.className = 'tarjeta pinta-historial'
    const titulo = fechaLarga(u.fecha) + (u.fecha === hoy ? ' · hoy' : '')
    t.append(Object.assign(document.createElement('h2'), { textContent: titulo.charAt(0).toUpperCase() + titulo.slice(1) }))
    if (u.outfits?.nombre) t.append(Object.assign(document.createElement('p'), { className: 'sub', textContent: u.outfits.nombre }))
    const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
    for (const p of prendasDe(u.outfits).slice(0, 6)) {
      const f = document.createElement('figure')
      if (p.foto_path && urls[p.foto_path]) f.append(Object.assign(document.createElement('img'), { src: urls[p.foto_path], alt: p.nombre, loading: 'lazy' }))
      else {
        const s = Object.assign(document.createElement('div'), { className: 'sin-imagen-mini', textContent: [p.categorias?.nombre, p.colores?.[0]].filter(Boolean).join(' · ') })
        s.style.background = COLORES[p.colores?.[0]] ?? ''
        f.append(s)
      }
      f.append(Object.assign(document.createElement('figcaption'), { textContent: p.nombre }))
      fotos.append(f)
    }
    t.append(fotos)
    caja.append(t)
  }
}
