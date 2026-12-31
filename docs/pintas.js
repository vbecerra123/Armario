// "Mis pintas": las pintas que armaste, marcaste como favoritas o ya te pusiste.
// Desde aquí se marcan/desmarcan favoritas, se renombran, se registran como "me la pongo hoy" o se eliminan.
// Arriba muestra en palabras lo que la app aprendió de ellas (lib/estilo.js).
import { supabase, $, mensaje, traducir, montarNav, COLORES, registrarPuestaHoy } from './app.js'
import { aprenderEstilo } from './lib/motor.js'
import { pesoPinta, describirEstilo } from './lib/estilo.js'
import { esFecha, fechaLarga, planearPinta } from './lib/calendario.js'
import { montarVista } from './lib/vista.js'

montarNav('armar')

const BUCKET = 'prendas'
const hoy = new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })
const ORDEN_CAPA = { base: 0, abrigo: 1, calzado: 2, accesorio: 3 }

let pintas = [] // { id, nombre, origen, favorito, creado, usos: [{fecha}], prendas: [...], peso }
let urls = {}
let filtro = 'todas'
let usuarioId

// ?fecha=YYYY-MM-DD: viene del calendario a elegir una pinta para ese día
const fechaPedida = new URLSearchParams(location.search).get('fecha')
const paraFecha = esFecha(fechaPedida) && fechaPedida >= hoy ? fechaPedida : null
const nombreFecha = paraFecha && (paraFecha === hoy ? 'hoy' : `el ${fechaLarga(paraFecha, { weekday: 'long', day: 'numeric', month: 'short' })}`)

const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else {
  usuarioId = session.user.id
  if (paraFecha) { $('#para-dia').hidden = false; $('#para-dia').textContent = `Elige la pinta para ${nombreFecha}` }
  cargar()
}

for (const b of document.querySelectorAll('#filtros .chip')) {
  b.addEventListener('click', () => {
    filtro = b.dataset.filtro
    for (const o of document.querySelectorAll('#filtros .chip')) o.setAttribute('aria-pressed', String(o === b))
    pintar()
  })
}

async function cargar() {
  const { data, error } = await supabase.from('outfits')
    .select('id, nombre, origen, favorito, creado, vista_path, usos(fecha), sugerencias(estado), ' +
      'outfit_prendas(capa, prendas(id, nombre, colores, formalidad, foto_path, estado, categorias(nombre, grupo)))')
    .order('creado', { ascending: false }).limit(300)
  if (error) { $('#lista').replaceChildren(); $('#sub').textContent = ''; return mensaje($('#msg'), traducir(error.message)) }

  const todas = data.map((o) => ({
    ...o,
    peso: pesoPinta(o),
    prendas: (o.outfit_prendas ?? [])
      .filter((op) => op.prendas)
      .sort((a, b) => (ORDEN_CAPA[a.capa] ?? 9) - (ORDEN_CAPA[b.capa] ?? 9))
      .map(({ prendas: p }) => ({ ...p, categoria: p.categorias?.nombre ?? '', grupo: p.categorias?.grupo ?? '' })),
  }))

  // estilo: se aprende de todas (también de las rechazadas, que restan)
  const estilo = aprenderEstilo(todas.map((o) => ({ prendas: o.prendas, peso: o.peso })))
  const texto = describirEstilo(estilo)
  $('#tu-estilo').hidden = !texto
  $('#estilo-texto').textContent = texto
    ? `${texto} Lo tengo en cuenta al sugerirte pintas en Hoy y al ordenar las prendas en Armar.`
    : ''

  // se listan las que son "tuyas": armadas por ti, favoritas o usadas (no las sugerencias que rechazaste)
  pintas = todas.filter((o) => o.prendas.length && (o.origen === 'manual' || o.favorito || o.usos.length))

  const rutas = [...new Set(pintas.flatMap((o) => [o.vista_path, ...o.prendas.map((p) => p.foto_path)]).filter(Boolean))]
  if (rutas.length) {
    const { data: f } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const x of f ?? []) if (x.signedUrl) urls[x.path] = x.signedUrl
  }
  pintar()
}

function visibles() {
  if (filtro === 'favoritas') return pintas.filter((o) => o.favorito)
  if (filtro === 'manual') return pintas.filter((o) => o.origen === 'manual')
  if (filtro === 'usadas') return pintas.filter((o) => o.usos.length)
  return pintas
}

function pintar() {
  const n = pintas.length
  $('#sub').textContent = n ? `${n} ${n === 1 ? 'pinta guardada' : 'pintas guardadas'}` : 'Aún no tienes pintas guardadas'
  const lista = $('#lista')
  const items = visibles()
  if (!items.length) {
    const p = document.createElement('p'); p.className = 'vacio'
    if (!n) {
      p.append('Cuando armes una pinta y la guardes (o te pongas una sugerida en Hoy), aparecerá aquí. ')
      const a = document.createElement('a'); a.href = './armar.html'; a.textContent = 'Armar mi primera pinta'
      p.append(a)
    } else p.textContent = 'No hay pintas con este filtro.'
    return lista.replaceChildren(p)
  }
  lista.replaceChildren(...items.map(tarjeta))
}

function tarjeta(o) {
  const art = document.createElement('article'); art.className = 'tarjeta pinta-guardada'

  const cab = document.createElement('div'); cab.className = 'cab-pinta'
  const h = document.createElement('h3'); h.textContent = o.nombre || 'Pinta sin nombre'
  const fav = document.createElement('button')
  fav.type = 'button'; fav.className = 'estrella'
  fav.textContent = o.favorito ? '★' : '☆'
  fav.setAttribute('aria-pressed', String(o.favorito))
  fav.setAttribute('aria-label', o.favorito ? 'Quitar de favoritas' : 'Marcar como favorita')
  fav.addEventListener('click', () => cambiarFavorita(o, fav))
  cab.append(h, fav)

  const meta = document.createElement('p'); meta.className = 'ayuda meta-pinta'
  const creada = new Date(o.creado).toLocaleDateString('es-CO', { day: 'numeric', month: 'short', year: 'numeric', timeZone: 'America/Bogota' })
  const usos = o.usos.length
  const ultima = usos ? o.usos.map((u) => u.fecha).sort().at(-1) : null
  meta.textContent = [
    o.origen === 'manual' ? `Armada por ti · ${creada}` : `Sugerida por la IA · ${creada}`,
    usos ? `Usada ${usos} ${usos === 1 ? 'vez' : 'veces'} (última: ${fechaCorta(ultima)})` : 'Aún no la has usado',
  ].join(' · ')

  const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
  fotos.append(...o.prendas.map(figura))

  const fuera = o.prendas.filter((p) => p.estado && p.estado !== 'disponible')
  const aviso = document.createElement('p'); aviso.className = 'ayuda'
  if (fuera.length) aviso.textContent = `⚠️ No disponible ahora: ${fuera.map((p) => `${p.nombre} (${p.estado})`).join(', ')}.`

  const fila = document.createElement('div'); fila.className = 'fila-botones'
  const yaHoy = o.usos.some((u) => u.fecha === hoy)
  const poner = boton(yaHoy ? '✓ Puesta hoy' : 'Me la pongo hoy', 'primario', () => ponerHoy(o, poner))
  poner.disabled = yaHoy
  if (paraFecha) {
    const usar = boton(`Usar para ${nombreFecha}`, 'primario', () => usarPara(o, usar))
    fila.append(usar)
    poner.className = 'secundario'
  }
  fila.append(
    poner,
    boton('Renombrar', 'secundario', () => renombrar(o, h)),
    boton('Eliminar', 'enlace peligro-texto', () => eliminar(o, art)),
  )

  const vista = document.createElement('div')
  montarVista(vista, {
    prendas: o.prendas, urls, usuarioId, vistaUrl: urls[o.vista_path],
    asegurarOutfit: async () => o.id,
    alGenerar: (ruta, url) => { o.vista_path = ruta; urls[ruta] = url },
  })
  art.append(cab, meta, vista, fotos)
  if (fuera.length) art.append(aviso)
  art.append(fila)
  return art
}

const fechaCorta = (f) => new Date(`${f}T12:00:00`).toLocaleDateString('es-CO', { day: 'numeric', month: 'short' })

function figura(p) {
  const f = document.createElement('figure')
  if (p.foto_path && urls[p.foto_path]) {
    const img = document.createElement('img'); img.src = urls[p.foto_path]; img.alt = p.nombre; img.loading = 'lazy'; f.append(img)
  } else {
    const s = document.createElement('div'); s.className = 'sin-imagen-mini'; s.textContent = p.categoria
    s.style.background = COLORES[p.colores?.[0]] ?? ''
    f.append(s)
  }
  const cap = document.createElement('figcaption'); cap.textContent = p.nombre; f.append(cap)
  return f
}

function boton(texto, clase, fn) {
  const b = document.createElement('button'); b.type = 'button'; b.className = clase; b.textContent = texto
  b.addEventListener('click', fn); return b
}

// ------------------------------------------------------------------ acciones
async function cambiarFavorita(o, b) {
  b.disabled = true
  const nuevo = !o.favorito
  const { error } = await supabase.from('outfits').update({ favorito: nuevo }).eq('id', o.id)
  b.disabled = false
  if (error) return mensaje($('#msg'), traducir(error.message))
  o.favorito = nuevo
  pintar()
}

async function ponerHoy(o, b) {
  b.disabled = true
  // Si ya la habías registrado hoy (en Hoy o en el calendario), no se cuenta dos veces.
  let nueva
  try { nueva = await registrarPuestaHoy(o.id) } catch (e) { b.disabled = false; return mensaje($('#msg'), traducir(e.message)) }
  if (!o.usos.some((u) => u.fecha === hoy)) o.usos.push({ fecha: hoy })
  mensaje($('#msg'), nueva ? '¡Listo! Quedó en tu historial. Que te vaya bien hoy.' : 'Ya la tenías registrada hoy.', 'ok')
  pintar()
}

async function renombrar(o, h) {
  const nombre = prompt('Nombre de la pinta', o.nombre || '')?.trim().slice(0, 60)
  if (!nombre || nombre === o.nombre) return
  const { error } = await supabase.from('outfits').update({ nombre }).eq('id', o.id)
  if (error) return mensaje($('#msg'), traducir(error.message))
  o.nombre = nombre
  h.textContent = nombre
}

async function eliminar(o, art) {
  if (!confirm(`¿Eliminar "${o.nombre || 'esta pinta'}"? Se borra también su historial de uso. Las prendas no se tocan.`)) return
  const { error } = await supabase.from('outfits').delete().eq('id', o.id)
  if (error) return mensaje($('#msg'), traducir(error.message))
  if (o.vista_path) supabase.storage.from(BUCKET).remove([o.vista_path]).catch(() => {}) // su imagen de IA
  pintas = pintas.filter((x) => x !== o)
  art.remove()
  pintar()
}

async function usarPara(o, b) {
  b.disabled = true
  try {
    await planearPinta(supabase, usuarioId, { fecha: paraFecha, outfitId: o.id })
    location.href = `./calendario.html?dia=${paraFecha}`
  } catch (e) {
    b.disabled = false
    mensaje($('#msg'), traducir(e.message))
  }
}
