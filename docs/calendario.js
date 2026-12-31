// Calendario: un mes con tus eventos de Google Calendar (si lo conectas), las pintas planeadas
// y las que ya te pusiste. Al tocar un día se ve el detalle y se puede armar o elegir la pinta para ese día.
import { supabase, $, mensaje, traducir, montarNav, COLORES, registrarPuestaHoy, alVolverAVer } from './app.js'
import {
  hoyISO, fechaLarga, esFecha, sumarDias, planDeEvento, etiquetaEvento,
  usarCuentaGoogleDe, googleConfigurado, googleConectado, tieneTokenGoogle, precargarGoogle, conectarGoogle, desconectarGoogle, eventosGoogle,
} from './lib/calendario.js'
import { montarVista } from './lib/vista.js'

montarNav('calendario')

const BUCKET = 'prendas'
const hoy = hoyISO()
const DIAS_SEMANA = ['L', 'M', 'M', 'J', 'V', 'S', 'D']
const ORDEN_CAPA = { base: 0, abrigo: 1, calzado: 2, accesorio: 3 }
// categoria y grupo no son columnas de prendas: vienen de la tabla categorias
const OUTFIT = 'id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre, grupo)))'

const pedido = new URLSearchParams(location.search).get('dia')
let elegido = esFecha(pedido) ? pedido : hoy
let anio = Number(elegido.slice(0, 4)), mes = Number(elegido.slice(5, 7)) - 1
let usuario
let planeadas = [], usadas = [], eventos = [], urls = {}
let errorGoogle = ''
let pronosticos = [] // próximos 7 días (sugerir con solo_clima_semana)
let turno = 0 // descarta respuestas de un mes anterior si se cambia rápido

const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else {
  usuario = session.user
  usarCuentaGoogleDe(usuario)
  $('#mes-antes').addEventListener('click', () => moverMes(-1))
  $('#mes-despues').addEventListener('click', () => moverMes(1))
  $('#semana-actualizar').addEventListener('click', cargarSemana)
  precargarGoogle().catch(() => {})
  // Abierto para un día concreto (desde Hoy, Armar o Viajes): se baja hasta su detalle, como en la app.
  cargar().then(() => { if (pedido && matchMedia('(max-width: 760px)').matches) $('#dia').scrollIntoView({ behavior: 'smooth', block: 'start' }) })
  cargarSemana()
  // Al volver a la pestaña: lo de hoy pudo cambiar en otra pantalla (Mis pintas, Viajes, la app…).
  alVolverAVer(() => cargar())
}

// ------------------------------------------------------------------ próximos 7 días
async function cargarSemana() {
  const caja = $('#semana-contenido'), boton = $('#semana-actualizar')
  boton.disabled = true; boton.textContent = 'Actualizando…'
  if (!pronosticos.length) caja.innerHTML = '<p class="cargando">Consultando el pronóstico…</p>'
  try {
    const { data, error } = await supabase.functions.invoke('sugerir', { body: { solo_clima_semana: true } })
    if (error) {
      let detalle = null
      try { detalle = (await error.context?.json?.())?.error } catch { /* sin cuerpo */ }
      throw new Error(detalle || 'No pude consultar el pronóstico de la semana.')
    }
    if (!Array.isArray(data?.pronosticos)) throw new Error('No recibí el pronóstico de los próximos días.')
    pronosticos = data.pronosticos
    pintarSemana()
  } catch (e) {
    pronosticos = []
    caja.innerHTML = '<p class="msg error"></p>'
    mensaje($('.msg', caja), e.message)
  } finally {
    boton.disabled = false; boton.textContent = 'Actualizar'
    pintarDia()
  }
}

function etiquetaDia(f) {
  if (f === hoy) return 'Hoy'
  const t = new Date(`${f}T12:00:00Z`).toLocaleDateString('es-CO', { weekday: 'short', day: 'numeric', timeZone: 'UTC' }).replace('.', '')
  return t.charAt(0).toUpperCase() + t.slice(1)
}

function pintarSemana() {
  const caja = $('#semana-contenido')
  caja.replaceChildren()
  if (!pronosticos.length) { caja.innerHTML = '<p class="sub">No hay pronóstico disponible.</p>'; return }
  caja.append(
    Object.assign(document.createElement('p'), { className: 'ayuda-suave', textContent: pronosticos[0].ciudad }),
    Object.assign(document.createElement('p'), { className: 'ayuda-suave', textContent: 'Desliza para ver más días →' }),
  )
  const fila = document.createElement('div'); fila.className = 'semana'
  for (const c of pronosticos) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'dia-pronostico'; b.dataset.fecha = c.fecha
    b.setAttribute('aria-pressed', String(c.fecha === elegido))
    b.setAttribute('aria-label', `${etiquetaDia(c.fecha)}, ${Math.round(c.temp_min)} a ${Math.round(c.temp_max)} grados, ${Math.round(c.lluvia_prob)} por ciento de lluvia`)
    b.innerHTML = '<strong></strong><span class="rango"></span><span class="lluvia"></span>'
    b.querySelector('strong').textContent = etiquetaDia(c.fecha)
    b.querySelector('.rango').textContent = `${Math.round(c.temp_min)}°–${Math.round(c.temp_max)}°`
    b.querySelector('.lluvia').textContent = `${Math.round(c.lluvia_prob)}% lluvia`
    b.addEventListener('click', () => elegir(c.fecha))
    fila.append(b)
  }
  caja.append(fila, Object.assign(document.createElement('p'), {
    className: 'ayuda-suave', textContent: 'Pronóstico aproximado; la lluvia indica la probabilidad máxima del día.',
  }))
}

/** Elige un día (desde el mes o desde los próximos 7 días). */
function elegir(f) {
  elegido = f
  history.replaceState(null, '', `?dia=${f}`)
  document.querySelectorAll('.dia-pronostico').forEach((x) => x.setAttribute('aria-pressed', String(x.dataset.fecha === f)))
  const a = Number(f.slice(0, 4)), m = Number(f.slice(5, 7)) - 1
  if (a !== anio || m !== mes) { anio = a; mes = m; cargar(); return }
  $('#mes').querySelectorAll('.dia-mes').forEach((x) => x.setAttribute('aria-pressed', String(x.dataset.fecha === f)))
  pintarDia()
}

function moverMes(n) {
  mes += n
  if (mes < 0) { mes = 11; anio-- } else if (mes > 11) { mes = 0; anio++ }
  cargar()
}

/** Primer lunes visible y último domingo visible del mes. */
function rango() {
  const primero = `${anio}-${String(mes + 1).padStart(2, '0')}-01`
  const dSemana = (new Date(`${primero}T12:00:00Z`).getUTCDay() + 6) % 7 // lunes = 0
  const desde = sumarDias(primero, -dSemana)
  const ultimo = sumarDias(`${mes === 11 ? anio + 1 : anio}-${String(mes === 11 ? 1 : mes + 2).padStart(2, '0')}-01`, -1)
  const hasta = sumarDias(ultimo, 6 - (new Date(`${ultimo}T12:00:00Z`).getUTCDay() + 6) % 7)
  return { desde, hasta }
}

async function cargar() {
  const yo = ++turno
  const { desde, hasta } = rango()
  pintarMes(desde, hasta) // primero vacío, para que se vea rápido
  const [p, u] = await Promise.all([
    supabase.from('pintas_planeadas').select(`id, fecha, momento, evento_id, outfits(${OUTFIT})`).gte('fecha', desde).lte('fecha', hasta).order('creado'),
    supabase.from('usos').select(`id, fecha, outfits(${OUTFIT})`).gte('fecha', desde).lte('fecha', hasta).order('creado'),
  ])
  if (yo !== turno) return
  if (p.error || u.error) {
    const m = (p.error ?? u.error).message
    mensaje($('#msg'), /pintas_planeadas/.test(m) ? 'Falta actualizar la base de datos (migración del calendario).' : traducir(m))
  } else mensaje($('#msg'), '')
  planeadas = p.data ?? []; usadas = u.data ?? []

  eventos = []; errorGoogle = ''
  if (googleConectado() && tieneTokenGoogle()) {
    try { eventos = await eventosGoogle(desde, hasta) } catch (e) { errorGoogle = e.message }
  }
  if (yo !== turno) return

  const rutas = [...new Set([...planeadas, ...usadas].flatMap((x) => [x.outfits?.vista_path, ...prendasDe(x.outfits).map((q) => q.foto_path)]).filter(Boolean))]
    .filter((r) => !urls[r])
  if (rutas.length) {
    const { data } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const f of data ?? []) if (f.signedUrl) urls[f.path] = f.signedUrl
  }
  if (yo !== turno) return
  pintarGoogle()
  pintarMes(desde, hasta)
  pintarDia()
}

const prendasDe = (o) => (o?.outfit_prendas ?? []).filter((op) => op.prendas)
  .sort((a, b) => (ORDEN_CAPA[a.capa] ?? 9) - (ORDEN_CAPA[b.capa] ?? 9))
  .map(({ prendas: p }) => ({ ...p, categoria: p.categorias?.nombre ?? '', grupo: p.categorias?.grupo ?? '' }))

// ------------------------------------------------------------------ Google
function pintarGoogle() {
  const caja = $('#google')
  caja.hidden = !googleConfigurado()
  if (caja.hidden) return
  caja.replaceChildren()
  const p = document.createElement('p')
  const fila = document.createElement('div'); fila.className = 'fila-botones'
  if (!googleConectado()) {
    p.innerHTML = '<strong>Conecta tu Google Calendar</strong><br>Verás tus reuniones, clases y salidas aquí y podrás armar la pinta para cada una. ' +
      'Es solo lectura: la app no cambia tu calendario ni guarda tus eventos.'
    fila.append(boton('Conectar Google Calendar', 'primario', conectar))
  } else if (!tieneTokenGoogle() || errorGoogle) {
    p.textContent = errorGoogle || 'Google Calendar está conectado. Toca para traer tus eventos (Google pide confirmarlo cada cierto tiempo).'
    fila.append(boton('Ver mis eventos', 'primario', conectar), boton('Desconectar', 'enlace', desconectar))
  } else {
    p.textContent = `✓ Mostrando ${eventos.length} ${eventos.length === 1 ? 'evento' : 'eventos'} de tu Google Calendar en estas semanas.`
    fila.append(boton('Desconectar', 'enlace', desconectar))
  }
  caja.append(p, fila)
}

async function conectar(ev) {
  const b = ev.currentTarget; b.disabled = true
  try { await conectarGoogle(); await cargar() } catch (e) { errorGoogle = e.message; pintarGoogle() } finally { b.disabled = false }
}

async function desconectar() {
  if (!confirm('¿Desconectar Google Calendar? Las pintas que ya planeaste se quedan.')) return
  await desconectarGoogle()
  eventos = []; errorGoogle = ''
  pintarGoogle(); cargar()
}

// ------------------------------------------------------------------ mes
function pintarMes(desde, hasta) {
  $('#mes-titulo').textContent = new Date(Date.UTC(anio, mes, 15)).toLocaleDateString('es-CO', { month: 'long', year: 'numeric', timeZone: 'UTC' })
  const grilla = $('#mes')
  grilla.replaceChildren(...DIAS_SEMANA.map((d) => Object.assign(document.createElement('span'), { className: 'dia-semana', textContent: d })))
  for (let f = desde; f <= hasta; f = sumarDias(f, 1)) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'dia-mes'; b.dataset.fecha = f
    if (Number(f.slice(5, 7)) - 1 !== mes) b.classList.add('fuera')
    if (f === hoy) b.classList.add('hoy')
    if (f < hoy) b.classList.add('pasado')
    b.setAttribute('aria-pressed', String(f === elegido))
    const ev = eventos.filter((e) => e.fecha === f).length
    const pl = planeadas.filter((x) => x.fecha === f).length
    const us = usadas.filter((x) => x.fecha === f).length
    b.setAttribute('aria-label', [fechaLarga(f), ev && `${ev} eventos`, pl && `${pl} pintas planeadas`, us && 'pinta usada'].filter(Boolean).join(', '))
    const n = document.createElement('span'); n.className = 'num'; n.textContent = Number(f.slice(8))
    const puntos = document.createElement('span'); puntos.className = 'puntos'
    for (const [cuantos, clase] of [[Math.min(ev, 3), 'evento'], [Math.min(pl, 2), 'pinta'], [Math.min(us, 1), 'usada']]) {
      for (let i = 0; i < cuantos; i++) puntos.append(Object.assign(document.createElement('span'), { className: `punto ${clase}` }))
    }
    b.append(n)
    // la miniatura: la primera pinta planeada; si no había nada planeado, la última que te pusiste ese día
    const plan = planeadas.find((x) => x.fecha === f && x.outfits) ?? usadas.filter((x) => x.fecha === f && x.outfits).at(-1)
    const foto = plan && (urls[plan.outfits?.vista_path] ?? urls[prendasDe(plan.outfits).find((q) => urls[q.foto_path])?.foto_path])
    if (foto) { const im = document.createElement('img'); im.className = 'mini-pinta'; im.src = foto; im.alt = ''; b.append(im) }
    b.append(puntos)
    b.addEventListener('click', () => {
      elegir(f)
      if (matchMedia('(max-width: 760px)').matches) $('#dia').scrollIntoView({ behavior: 'smooth', block: 'start' })
    })
    grilla.append(b)
  }
}

// ------------------------------------------------------------------ día elegido
function enlaceArmar(extra = {}) {
  const q = new URLSearchParams({ fecha: elegido, ...extra })
  return `./armar.html?${q}`
}

function pintarDia() {
  const caja = $('#dia')
  caja.replaceChildren()
  const h = document.createElement('h2')
  h.textContent = fechaLarga(elegido) + (elegido === hoy ? ' · hoy' : '')
  h.className = 'titulo-dia'
  caja.append(h)
  const futuro = elegido >= hoy

  // pronóstico de este día (si está entre los próximos 7)
  const climaDia = pronosticos.find((c) => c.fecha === elegido)
  if (climaDia) {
    const bloque = document.createElement('div'); bloque.className = 'pronostico-dia'
    bloque.innerHTML = '<strong>Pronóstico de este día</strong><p class="rango"></p><p class="ayuda-suave"></p>'
    bloque.querySelector('.rango').textContent =
      `${Math.round(climaDia.temp_min)}°–${Math.round(climaDia.temp_max)}° · ${Math.round(climaDia.lluvia_prob)}% de probabilidad de lluvia`
    bloque.querySelector('.ayuda-suave').textContent = climaDia.franjas
      .map((f) => `${f.franja}: ${Math.round(f.temp_min)}°–${Math.round(f.temp_max)}°, lluvia ${Math.round(f.lluvia_prob)}%`).join(' · ')
    caja.append(bloque)
  }

  // eventos del día
  const delDia = eventos.filter((e) => e.fecha === elegido)
  const planDia = planeadas.filter((x) => x.fecha === elegido)
  if (delDia.length) {
    caja.append(subtitulo('Tu día'))
    const ul = document.createElement('ul'); ul.className = 'eventos-dia'
    for (const e of delDia) {
      const li = document.createElement('li')
      li.style.setProperty('--color-cal', e.color || 'var(--a1)')
      const hora = document.createElement('span'); hora.className = 'hora'; hora.textContent = e.todoElDia ? 'Todo el día' : e.hora
      const t = document.createElement('span'); t.className = 'titulo'; t.textContent = e.titulo
      const plan = planDeEvento(e.titulo)
      if (plan) { const c = document.createElement('span'); c.className = 'chip-mini'; c.textContent = plan; t.append(' ', c) }
      li.append(hora, t)
      const lista = planDia.find((x) => x.evento_id === e.id)
      if (lista) {
        const ok = document.createElement('span'); ok.className = 'lista'; ok.textContent = '✓ Pinta lista'; li.append(ok)
      } else if (futuro) {
        const a = document.createElement('a'); a.className = 'secundario boton-enlace mini'
        a.href = enlaceArmar({ momento: etiquetaEvento(e), evento: e.id, ...(plan ? { plan } : {}) })
        a.textContent = 'Armar para esto'
        li.append(a)
      }
      ul.append(li)
    }
    caja.append(ul)
  }

  // pintas planeadas
  if (planDia.length) {
    caja.append(subtitulo(planDia.length === 1 ? 'Tu pinta para este día' : 'Tus pintas para este día'))
    const grilla = document.createElement('div'); grilla.className = 'outfits'
    for (const x of planDia) grilla.append(tarjetaPinta(x, true))
    caja.append(grilla)
  }

  // lo que se puso
  const usadasDia = usadas.filter((x) => x.fecha === elegido)
  if (usadasDia.length) {
    caja.append(subtitulo(elegido === hoy ? 'Lo que te pusiste hoy' : 'Lo que te pusiste'))
    const grilla = document.createElement('div'); grilla.className = 'outfits'
    for (const x of usadasDia) grilla.append(tarjetaPinta(x, false))
    caja.append(grilla)
  }

  if (!delDia.length && !planDia.length && !usadasDia.length) {
    const p = document.createElement('p'); p.className = 'ayuda'
    p.textContent = futuro ? 'Nada planeado todavía para este día.' : 'No registraste ninguna pinta este día.'
    caja.append(p)
  }

  if (futuro) {
    const fila = document.createElement('div'); fila.className = 'fila acciones-dia'
    const a1 = document.createElement('a'); a1.className = 'primario boton-enlace'; a1.href = enlaceArmar(); a1.textContent = 'Armar una pinta para este día'
    const a2 = document.createElement('a'); a2.className = 'secundario boton-enlace'; a2.href = `./pintas.html?${new URLSearchParams({ fecha: elegido })}`; a2.textContent = 'Elegir de Mis pintas'
    fila.append(a1, a2)
    caja.append(fila)
  }
}

const subtitulo = (t) => Object.assign(document.createElement('h3'), { className: 'sub-dia', textContent: t })

function tarjetaPinta(x, planeada) {
  const o = x.outfits
  const art = document.createElement('article'); art.className = 'pinta-dia'
  const h = document.createElement('h4'); h.textContent = x.momento || o?.nombre || 'Pinta'
  const prendas = prendasDe(o)
  const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
  fotos.append(...prendas.map(figura))
  art.append(h)
  if (planeada && o) {
    // la pinta en grande: la imagen hecha con IA (si ya existe) y el botón para generarla
    const vista = document.createElement('div')
    montarVista(vista, {
      prendas, urls, usuarioId: usuario.id, vistaUrl: urls[o.vista_path],
      asegurarOutfit: async () => o.id,
      alGenerar: (ruta, url) => { o.vista_path = ruta; urls[ruta] = url; pintarMes(...Object.values(rango())) },
    })
    art.append(vista)
  } else if (o?.vista_path && urls[o.vista_path]) {
    const im = document.createElement('img'); im.className = 'vista-ia-sola'; im.src = urls[o.vista_path]; im.alt = 'Cómo se veía la pinta'
    art.append(im)
  }
  art.append(fotos)
  if (planeada) {
    const fila = document.createElement('div'); fila.className = 'fila-botones'
    if (elegido === hoy) {
      const yaPuesta = usadas.some((u) => u.fecha === hoy && u.outfits?.id === o?.id)
      const b = boton(yaPuesta ? '✓ Puesta hoy' : 'Me la pongo hoy', 'primario', () => ponerHoy(o.id, b))
      b.disabled = yaPuesta
      fila.append(b)
    }
    fila.append(boton('Quitar del día', 'enlace peligro-texto', () => quitar(x)))
    art.append(fila)
  }
  return art
}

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

async function ponerHoy(outfitId, b) {
  b.disabled = true
  // si ya estaba registrada hoy no se repite; al recargar sale "✓ Puesta hoy"
  try { await registrarPuestaHoy(outfitId) } catch (e) { b.disabled = false; return mensaje($('#msg'), traducir(e.message)) }
  cargar()
}

async function quitar(x) {
  if (!confirm('¿Quitar esta pinta de este día? La pinta sigue en Mis pintas.')) return
  const { error } = await supabase.from('pintas_planeadas').delete().eq('id', x.id)
  if (error) return mensaje($('#msg'), traducir(error.message))
  cargar()
}
