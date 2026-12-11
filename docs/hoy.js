import { supabase, $, mensaje, traducir, montarNav } from './app.js'

montarNav('hoy')
import { generarCombinaciones } from './lib/motor.js'
import { cargarEstilo } from './lib/estilo.js'
import { pronostico, geocodificar } from './lib/clima.js'
import { PLANES, usarCuentaGoogleDe, googleConectado, tieneTokenGoogle, eventosGoogle, planDelDia, etiquetaEvento } from './lib/calendario.js'

const BUCKET = 'prendas'
const ANIMOS = ['Con energía', 'Tranqui', 'Cansado/a', 'Quiero verme elegante', 'Quiero ir cómodo/a', 'Con frío']
const MOTIVOS = ['Muy formal', 'Muy casual', 'Me daría calor', 'Me daría frío', 'No me gustan los colores', 'No combina', 'Ya lo usé hace poco']

let usuario, perfil, armario = [], urls = {}, clima = null, dia = null
let animo = null, plan = null
let candidatos = [], mostrados = new Set(), rechazando = null
let ubicacionActual, intentoUbicacion

const hoy = new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })

// ------------------------------------------------------------------ inicio
const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session.user)

async function iniciar(u) {
  usuario = u
  usarCuentaGoogleDe(u)
  $('#fecha').textContent = new Date().toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long', timeZone: 'America/Bogota' })
  const [p, d] = await Promise.all([
    supabase.from('perfiles').select('apodo, ciudad, lat, lon, colores_evitar, estilo').eq('id', u.id).single(),
    supabase.from('dias').select('*').eq('fecha', hoy).maybeSingle(),
  ])
  if (p.error) return mensaje($('#msg-dia'), traducir(p.error.message))
  perfil = p.data
  $('#saludo').textContent = `Hola, ${perfil.apodo || 'tú'}`
  pintarChips('#chips-animo', ANIMOS, (v) => (animo = v))
  pintarChips('#chips-plan', Object.keys(PLANES), (v) => (plan = v))
  pintarChips('#chips-motivo', MOTIVOS, null, true)

  // si ya registró el día, lo precarga
  if (d.data) {
    dia = d.data; animo = dia.animo; plan = dia.planes
    marcar('#chips-animo', animo); marcar('#chips-plan', plan)
    $('#noche').checked = dia.sale_de_noche
    if (dia.ciudad_destino) { $('#viajo').checked = true; $('#campo-ciudad').hidden = false; $('#ciudad').value = dia.ciudad_destino }
  }

  mostrarPlaneada()
  mostrarEventos()

  $('#viajo').addEventListener('change', () => { $('#campo-ciudad').hidden = !$('#viajo').checked })
  $('#ciudad').addEventListener('change', () => cargarClima())
  $('#btn-sugerir').addEventListener('click', sugerir)
  $('#btn-copiar').addEventListener('click', copiarMensaje)
  $('#motivo-cancelar').addEventListener('click', () => $('#dlg-motivo').close())
  $('#motivo-ok').addEventListener('click', guardarRechazo)
  await cargarClima()
}

function pintarChips(sel, valores, alElegir, multiple = false) {
  const caja = $(sel)
  for (const v of valores) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'chip'; b.textContent = v; b.setAttribute('aria-pressed', 'false')
    b.addEventListener('click', () => {
      const activo = b.getAttribute('aria-pressed') === 'true'
      if (!multiple) caja.querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', 'false'))
      b.setAttribute('aria-pressed', String(!activo))
      if (alElegir) alElegir(activo ? null : v)
      mensaje($('#msg-dia'), '')
    })
    caja.append(b)
  }
}
const marcar = (sel, v) => $(sel).querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(c.textContent === v)))

// ------------------------------------------------------------------ clima
async function cargarClima() {
  const caja = $('#clima')
  caja.innerHTML = '<p class="cargando">Consultando el clima…</p>'
  try {
    const otra = $('#viajo').checked && $('#ciudad').value.trim()
    if (otra) {
      const g = await geocodificar(otra)
      if (!g) throw new Error(`No encontré la ciudad "${otra}"`)
      clima = await pronostico(g.lat, g.lon, g.nombre, hoy)
    } else {
      const actual = await (intentoUbicacion ??= obtenerUbicacionActual())
      if (actual) clima = await pronostico(actual.lat, actual.lon, 'Tu ubicación actual', hoy)
      else if (perfil.lat != null && perfil.lon != null) clima = await pronostico(perfil.lat, perfil.lon, perfil.ciudad, hoy)
      else throw new Error('Aún no tienes ciudad en tu perfil. Ponla en Ajustes para ver el clima.')
    }
  } catch (e) {
    clima = null
    caja.innerHTML = '<h2>Pronóstico de hoy</h2><p class="msg error"></p><button type="button" class="enlace">Intentar de nuevo</button>'
    mensaje($('.msg', caja), `No pude consultar el clima (${e.message}). Igual puedo sugerirte outfits.`)
    $('.enlace', caja).addEventListener('click', () => cargarClima())
    return
  }
  const icono = (p) => (p >= 60 ? '🌧️' : p >= 30 ? '🌦️' : '⛅')
  caja.innerHTML = `
    <div class="clima-cab">
      <div><span class="clima-etiqueta">Pronóstico de hoy</span><h2></h2><span class="clima-fecha"></span></div>
      <span class="clima-rango"></span>
    </div>
    <p class="sub ubicacion-privacidad" hidden>Ubicación usada solo para el clima; no se guarda.</p>
    <div class="franjas"></div>
    <p class="consejo"></p>
    <div class="clima-pie"><span>Pronóstico de Open-Meteo</span><button type="button" class="enlace">Actualizar</button></div>`
  $('h2', caja).textContent = `Clima en ${clima.ciudad.split(',')[0]}`
  $('.clima-fecha', caja).textContent = $('#fecha').textContent
  $('.clima-pie .enlace', caja).addEventListener('click', () => cargarClima())
  $('.ubicacion-privacidad', caja).hidden = clima.ciudad !== 'Tu ubicación actual'
  $('.clima-rango', caja).textContent = `${clima.temp_min}°–${clima.temp_max}°`
  for (const f of clima.franjas) {
    const d = document.createElement('div'); d.className = 'franja'
    d.innerHTML = '<span class="f-nombre"></span><span class="f-icono" aria-hidden="true"></span><strong></strong><span class="f-lluvia"></span>'
    d.querySelector('.f-nombre').textContent = f.franja
    d.querySelector('.f-icono').textContent = icono(f.lluvia_prob)
    d.querySelector('strong').textContent = `${f.temp_min}°–${f.temp_max}°`
    d.querySelector('.f-lluvia').textContent = `lluvia ${f.lluvia_prob}%`
    $('.franjas', caja).append(d)
  }
  $('.consejo', caja).textContent = consejoClima(clima)
}

/** Consejo bajo el clima, con los datos por franja (el mismo texto que ReglasHoy.consejo en la app). */
export function consejoClima(c) {
  const franja = c.franjas.reduce((a, f) => (!a || f.lluvia_prob > a.lluvia_prob ? f : a), null)
  const lluvia = Math.round(franja?.lluvia_prob ?? c.lluvia_prob ?? 0)
  const cuando = franja ? ` en la ${franja.franja}` : ''
  const g = (t) => `${Math.round(t)}°`
  if (lluvia >= 50) return `Lluvia probable: ${lluvia}%${cuando}. Elige calzado cerrado y una capa impermeable.`
  if (lluvia >= 25) return `Puede llover (${lluvia}%${cuando}). Lleva algo ligero para cubrirte.`
  if (c.temp_min < 10) return `La mínima baja a ${g(c.temp_min)}; una capa abrigada puede ser suficiente.`
  return `Se esperan ${g(c.temp_min)}–${g(c.temp_max)} y la lluvia no supera ${lluvia}%; no necesitas sumar capas por precaución.`
}

function obtenerUbicacionActual() {
  if (!navigator.geolocation) return Promise.resolve(null)
  return new Promise((resolver) => navigator.geolocation.getCurrentPosition(
    ({ coords }) => resolver({ lat: coords.latitude, lon: coords.longitude }),
    () => resolver(null),
    { enableHighAccuracy: false, maximumAge: 15 * 60 * 1000, timeout: 10_000 },
  ))
}

// ------------------------------------------------------------------ sugerencias
async function sugerir() {
  if (!plan) return mensaje($('#msg-dia'), 'Cuéntame qué vas a hacer hoy para elegir bien.')
  const boton = $('#btn-sugerir'); boton.disabled = true; boton.textContent = 'Pensando…'
  try {
    const noche = $('#noche').checked
    const ciudad = $('#viajo').checked ? $('#ciudad').value.trim() || null : null
    const { data, error } = await supabase.from('dias')
      .upsert({ usuario_id: usuario.id, fecha: hoy, animo, planes: plan, sale_de_noche: noche, ciudad_destino: ciudad, clima }, { onConflict: 'usuario_id,fecha' })
      .select().single()
    if (error) throw error
    dia = data

    const r = await supabase.from('v_prendas').select('*').neq('estado', 'archivada')
    if (r.error) throw r.error
    armario = r.data
    if (!armario.length) {
      $('#sugerencias').innerHTML = '<section class="tarjeta"><p>Tu armario está vacío. <a href="./armario.html">Agrega algunas prendas</a> y vuelve aquí.</p></section>'
      return
    }
    const rutas = armario.map((p) => p.foto_path).filter(Boolean)
    if (rutas.length) {
      const { data: f } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
      urls = Object.fromEntries((f ?? []).filter((x) => x.signedUrl).map((x) => [x.path, x.signedUrl]))
    }

    const [ocasion, formalidadBase] = PLANES[plan]
    let formalidad = formalidadBase
    if (animo === 'Quiero verme elegante') formalidad = Math.min(5, formalidad + 1)
    if (animo === 'Quiero ir cómodo/a' || animo === 'Cansado/a') formalidad = Math.max(1, formalidad - 1)
    const franjas = (clima?.franjas ?? []).filter((f) => noche || f.franja !== 'noche')
    let temperatura = franjas.length ? Math.min(...franjas.map((f) => f.temp_min)) : undefined
    if (animo === 'Con frío' && temperatura !== undefined) temperatura -= 3
    const probLluvia = franjas.length ? Math.max(...franjas.map((f) => f.lluvia_prob)) : 0

    const estilo = await cargarEstilo(supabase) // lo que ha aprendido de tus pintas (null si falla)
    candidatos = generarCombinaciones(armario, {
      ocasion, formalidad, temperatura, probLluvia, fecha: hoy,
      coloresEvitar: perfil.colores_evitar ?? [], cantidad: 9,
      estilo: estilo ?? undefined,
    })
    mostrados = new Set()
    pintarSugerencias()
    $('#bloque-claude').hidden = false
    $('#btn-claude').href = `https://claude.ai/new?q=${encodeURIComponent(mensajeClaude())}`
    $('#btn-asistente').href = `./asistente.html?q=${encodeURIComponent(mensajeClaude().replace('Usa mi conector Armario. ', ''))}`
  } catch (e) {
    mensaje($('#msg-dia'), traducir(e.message))
  } finally {
    boton.disabled = false; boton.textContent = 'Sugerirme outfits'
  }
}

function pintarSugerencias() {
  const caja = $('#sugerencias')
  caja.replaceChildren()
  const visibles = candidatos.filter((_, i) => !mostrados.has(i)).slice(0, 3)
  if (!visibles.length) {
    caja.innerHTML = `<section class="tarjeta"><p>No encontré combinaciones completas con tu ropa disponible.
      Necesito al menos una prenda de arriba + una de abajo (o un vestido) y un calzado. <a href="./armario.html">Revisa tu armario</a>.</p></section>`
    return
  }
  const h = document.createElement('h2'); h.className = 'titulo-seccion'; h.textContent = 'Te propongo'
  caja.append(h)
  const grilla = document.createElement('div'); grilla.className = 'outfits'
  for (const c of visibles) grilla.append(tarjetaOutfit(c, candidatos.indexOf(c)))
  caja.append(grilla)
}

function tarjetaOutfit(c, idx) {
  const t = document.createElement('article'); t.className = 'tarjeta outfit'
  const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
  for (const p of c.prendas) {
    const completa = armario.find((x) => x.id === p.id)
    const f = document.createElement('figure')
    if (completa?.foto_path && urls[completa.foto_path]) {
      const img = document.createElement('img'); img.src = urls[completa.foto_path]; img.alt = p.nombre; img.loading = 'lazy'; f.append(img)
    } else {
      const s = document.createElement('div'); s.className = 'sin-imagen-mini'; s.textContent = p.categoria; f.append(s)
    }
    const cap = document.createElement('figcaption'); cap.textContent = p.nombre; f.append(cap)
    fotos.append(f)
  }
  const por = document.createElement('p'); por.className = 'razones'
  por.textContent = c.razones.length ? `Por qué funciona: ${c.razones.join(', ')}.` : 'Combinación equilibrada para tu día.'
  const acciones = document.createElement('div'); acciones.className = 'fila acciones'
  const si = boton('Me lo pongo', 'primario', () => aceptar(c, idx, t))
  const otra = boton('Otra opción', 'secundario', () => { mostrados.add(idx); pintarSugerencias() })
  const no = boton('No me gusta', 'secundario', () => { rechazando = { c, idx }; $('#chips-motivo').querySelectorAll('.chip').forEach((x) => x.setAttribute('aria-pressed', 'false')); $('#motivo-otro').value = ''; $('#dlg-motivo').showModal() })
  acciones.append(si, otra, no)
  t.append(fotos, por, acciones)
  return t
}

function boton(texto, clase, fn) {
  const b = document.createElement('button'); b.type = 'button'; b.className = clase; b.textContent = texto
  b.addEventListener('click', fn); return b
}

async function crearOutfit(c) {
  const id = crypto.randomUUID()
  let r = await supabase.from('outfits').insert({ id, origen: 'ia', nombre: plan ?? '' })
  if (r.error) throw r.error
  const capa = (g) => (['abrigo', 'calzado', 'accesorio'].includes(g) ? g : 'base')
  r = await supabase.from('outfit_prendas').insert(c.prendas.map((p) => ({ outfit_id: id, prenda_id: p.id, capa: capa(p.grupo) })))
  if (r.error) throw r.error
  return id
}

async function aceptar(c, idx, tarjeta) {
  tarjeta.querySelectorAll('button').forEach((b) => (b.disabled = true))
  try {
    const outfit_id = await crearOutfit(c)
    let r = await supabase.from('sugerencias').insert({ outfit_id, dia_id: dia.id, puntaje: c.puntaje, explicacion: c.razones.join(', '), estado: 'aceptada' })
    if (r.error) throw r.error
    r = await supabase.from('usos').insert({ outfit_id, dia_id: dia.id, fecha: hoy })
    if (r.error) throw r.error
    tarjeta.querySelector('.acciones').replaceChildren(Object.assign(document.createElement('p'), { className: 'msg ok', textContent: '¡Listo! Lo guardé en tu historial. Que te vaya bien hoy.' }))
  } catch (e) {
    tarjeta.querySelectorAll('button').forEach((b) => (b.disabled = false))
    alert(traducir(e.message))
  }
}

async function guardarRechazo() {
  if (!rechazando) return
  const motivos = [...$('#chips-motivo').querySelectorAll('.chip[aria-pressed="true"]')].map((c) => c.textContent)
  const otro = $('#motivo-otro').value.trim()
  if (otro) motivos.push(otro)
  try {
    const outfit_id = await crearOutfit(rechazando.c)
    const r = await supabase.from('sugerencias').insert({
      outfit_id, dia_id: dia.id, puntaje: rechazando.c.puntaje, explicacion: rechazando.c.razones.join(', '),
      estado: 'rechazada', motivo_rechazo: motivos.join('; ') || null,
    })
    if (r.error) throw r.error
    mostrados.add(rechazando.idx)
    $('#dlg-motivo').close(); rechazando = null
    pintarSugerencias()
  } catch (e) {
    alert(traducir(e.message))
  }
}

// ------------------------------------------------------------------ Claude
function mensajeClaude() {
  const partes = [`Usa mi conector Armario. Hoy (${hoy}) voy a: ${plan}.`]
  if (animo) partes.push(`Me siento: ${animo.toLowerCase()}.`)
  if ($('#noche').checked) partes.push('Salgo de noche.')
  if ($('#viajo').checked && $('#ciudad').value.trim()) partes.push(`Estoy en ${$('#ciudad').value.trim()}.`)
  if (dia?.id) partes.push(`Ya registré el día (dia_id ${dia.id}).`)
  partes.push('Mira mis prendas y sus fotos, revisa mi historial y propónme 2 o 3 outfits explicando por qué.')
  return partes.join(' ')
}

async function copiarMensaje() {
  try { await navigator.clipboard.writeText(mensajeClaude()); mensaje($('#msg-copiar'), 'Copiado. Pégalo en un chat de Claude con el conector Armario activo.', 'ok') }
  catch (_) { mensaje($('#msg-copiar'), mensajeClaude(), 'ok') }
}

// ------------------------------------------------------------------ calendario
/** Si en el calendario dejó lista una pinta para hoy, la muestra arriba. */
async function mostrarPlaneada() {
  const { data, error } = await supabase.from('pintas_planeadas')
    .select('id, momento, outfits(id, nombre, vista_path, outfit_prendas(capa, prendas(id, nombre, colores, foto_path, categorias(nombre))))')
    .eq('fecha', hoy).order('creado')
  if (error || !data?.length) return // sin migración o sin nada planeado: no se muestra
  const rutas = data.flatMap((x) => [x.outfits?.vista_path, ...(x.outfits?.outfit_prendas ?? []).map((op) => op.prendas?.foto_path)]).filter(Boolean)
  const firmadas = {}
  if (rutas.length) {
    const { data: f } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const x of f ?? []) if (x.signedUrl) firmadas[x.path] = x.signedUrl
  }
  const { data: puestas } = await supabase.from('usos').select('outfit_id').eq('fecha', hoy)
  const caja = $('#planeada')
  caja.replaceChildren(Object.assign(document.createElement('h2'), { textContent: data.length === 1 ? 'Tu pinta lista para hoy' : 'Tus pintas listas para hoy' }))
  for (const x of data) {
    const o = x.outfits
    if (!o) continue
    const art = document.createElement('div'); art.className = 'pinta-dia'
    const h = document.createElement('h4'); h.textContent = x.momento || o.nombre
    const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
    for (const op of o.outfit_prendas ?? []) {
      const p = op.prendas; if (!p) continue
      const fig = document.createElement('figure')
      if (p.foto_path && firmadas[p.foto_path]) fig.append(Object.assign(document.createElement('img'), { src: firmadas[p.foto_path], alt: p.nombre, loading: 'lazy' }))
      else fig.append(Object.assign(document.createElement('div'), { className: 'sin-imagen-mini', textContent: p.categorias?.nombre ?? '' }))
      fig.append(Object.assign(document.createElement('figcaption'), { textContent: p.nombre }))
      fotos.append(fig)
    }
    const b = document.createElement('button'); b.type = 'button'; b.className = 'primario'
    const ya = (puestas ?? []).some((u) => u.outfit_id === o.id)
    b.textContent = ya ? '✓ Ya la registraste hoy' : 'Me la pongo'
    b.disabled = ya
    b.addEventListener('click', async () => {
      b.disabled = true
      const { error: e } = await supabase.from('usos').insert({ outfit_id: o.id, fecha: hoy, dia_id: dia?.id ?? null })
      if (e) { b.disabled = false; return mensaje($('#msg-dia'), traducir(e.message)) }
      b.textContent = '✓ ¡Que te vaya bien!'
    })
    if (o.vista_path && firmadas[o.vista_path]) {
      art.append(h, Object.assign(document.createElement('img'), { className: 'vista-ia-sola', src: firmadas[o.vista_path], alt: 'Cómo se ve la pinta' }), fotos, b)
    } else art.append(h, fotos, b)
    caja.append(art)
  }
  const a = Object.assign(document.createElement('a'), { href: `./calendario.html?dia=${hoy}`, className: 'enlace', textContent: 'Ver en el calendario →' })
  caja.append(a)
  caja.hidden = false
}

/** Con Google Calendar conectado (y permiso vigente en esta pestaña), muestra los eventos de hoy y sugiere el plan. */
async function mostrarEventos() {
  if (!googleConectado() || !tieneTokenGoogle()) return
  try {
    const eventos = await eventosGoogle(hoy, hoy)
    if (!eventos.length) return
    const p = $('#eventos-hoy')
    p.textContent = `En tu calendario: ${eventos.slice(0, 4).map(etiquetaEvento).join(' · ')}${eventos.length > 4 ? '…' : ''}`
    p.hidden = false
    const sugerido = planDelDia(eventos)
    if (sugerido && !plan) { plan = sugerido; marcar('#chips-plan', plan) }
  } catch { /* sin permiso vigente: no pasa nada, Hoy funciona igual */ }
}
