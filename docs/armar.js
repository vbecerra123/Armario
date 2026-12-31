// "Armar mi pinta": la persona elige una prenda por paso (arriba, abajo, abrigo, zapatos, accesorios).
// En cada paso se ordenan primero las que mejor combinan con lo ya elegido (armonía de color del motor).
// Al final: la pinta completa, un análisis con reglas (colores, estampados, formalidad, clima, lluvia)
// y la opinión del asistente de IA. Se puede registrar como "me la pongo hoy" o guardar como favorita.
import { supabase, $, mensaje, traducir, montarNav, COLORES, registrarPuestaHoy } from './app.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'
import { armonia, abrigoNecesario, gustoPinta, CHOQUES } from './lib/motor.js'
import { cargarEstilo, describirEstilo } from './lib/estilo.js'
import { pronostico } from './lib/clima.js'
import { markdown } from './lib/markdown.js'
import { montarVista } from './lib/vista.js'
import { PLANES, esFecha, fechaLarga, sumarDias, planearPinta } from './lib/calendario.js'

montarNav('armar')

const BUCKET = 'prendas'
const hoy = new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })

// Si viene del calendario: ?fecha=YYYY-MM-DD&momento=Reunión · 9:00&evento=<id de Google>&plan=Oficina
const params = new URLSearchParams(location.search)
const para = {
  fecha: esFecha(params.get('fecha')) && params.get('fecha') >= hoy ? params.get('fecha') : null,
  momento: params.get('momento')?.slice(0, 140) || null,
  evento: params.get('evento')?.slice(0, 300) || null,
  plan: PLANES[params.get('plan')] ? params.get('plan') : null,
}
const objetivo = para.plan ? PLANES[para.plan][1] : null // formalidad que pide el plan
const diaClima = para.fecha ?? hoy
const esHoy = diaClima === hoy
const nombreDia = esHoy ? 'hoy' : `el ${fechaLarga(diaClima, { weekday: 'long', day: 'numeric', month: 'short' })}`

// Pasos. "superior" ofrece también vestido/enterizo (grupo completo), que se salta "abajo".
const PASOS = [
  { id: 'superior', titulo: 'Arriba', pregunta: '¿Qué te pones arriba?', grupos: ['superior'], alterno: { grupos: ['completo'], texto: 'Vestido o enterizo' } },
  { id: 'inferior', titulo: 'Abajo', pregunta: '¿Y abajo?', grupos: ['inferior'] },
  { id: 'abrigo', titulo: 'Abrigo', pregunta: '¿Algo para abrigarte?', grupos: ['abrigo'], opcional: 'Sin abrigo' },
  { id: 'calzado', titulo: 'Zapatos', pregunta: '¿Qué zapatos?', grupos: ['calzado'], opcional: 'Sin zapatos' },
  { id: 'accesorio', titulo: 'Accesorios', pregunta: '¿Algún accesorio? (puedes elegir varios)', grupos: ['accesorio'], opcional: 'Sin accesorios', multiple: true },
]
const ETIQUETA = { superior: 'Arriba', completo: 'Vestido / enterizo', inferior: 'Abajo', abrigo: 'Abrigo', calzado: 'Zapatos', accesorio: 'Accesorio' }

let usuario, perfil, armario = [], urls = {}, clima = null, estilo = null
let paso = 0
let verAlterno = false // en el paso 1: mostrar vestidos/enterizos en vez de prendas de arriba
const eleccion = { superior: null, inferior: null, abrigo: null, calzado: null, accesorio: [] } // superior puede ser un "completo"
let outfitId = null // se crea una sola vez al guardar/poner

// ------------------------------------------------------------------ inicio
const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session.user)

async function iniciar(u) {
  usuario = u
  const [p, prendas, e] = await Promise.all([
    supabase.from('perfiles').select('apodo, ciudad, lat, lon, colores_evitar').eq('id', u.id).single(),
    supabase.from('v_prendas')
      .select('id, nombre, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, favorita, estado, veces_usada, foto_path, ocasiones')
      .eq('estado', 'disponible').order('nombre'),
    cargarEstilo(supabase), // lo aprendido de tus pintas; null si falla
  ])
  estilo = e
  if (p.error || prendas.error) return mensaje(pasoCaja(), traducir((p.error ?? prendas.error).message))
  perfil = p.data; armario = prendas.data
  const rutas = armario.map((x) => x.foto_path).filter(Boolean)
  if (rutas.length) {
    const { data } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const f of data ?? []) if (f.signedUrl) urls[f.path] = f.signedUrl
  }
  // el clima no es obligatorio: si falla (o el día está a más de 7 días), el análisis lo omite
  pronostico(perfil.lat, perfil.lon, perfil.ciudad, diaClima).then((c) => (clima = c)).catch(() => {})

  if (para.fecha) {
    const b = $('#para-dia'); b.hidden = false
    b.textContent = `Para ${nombreDia}${para.momento ? ` · ${para.momento}` : ''}${para.plan ? ` (${para.plan.toLowerCase()})` : ''}`
  }
  $('#fecha-plan').min = hoy
  $('#fecha-plan').value = para.fecha ?? sumarDias(hoy, 1)
  if (para.fecha && !esHoy) { // viene a planear otro día: ese es el botón principal
    $('#btn-poner').hidden = true
    $('#btn-planear').className = 'primario'
    $('#btn-planear').textContent = `Guardar para ${nombreDia}`
  }
  $('#btn-planear').addEventListener('click', planear)

  $('#btn-poner').addEventListener('click', () => guardar(true))
  $('#btn-favorita').addEventListener('click', () => guardar(false))
  $('#btn-cambiar').addEventListener('click', () => irA(0))
  $('#btn-reiniciar').addEventListener('click', reiniciar)
  pintar()
}

const pasoCaja = () => { const c = $('#paso'); c.replaceChildren(); const m = document.createElement('p'); m.className = 'msg'; c.append(m); return m }

// ------------------------------------------------------------------ navegación
const esCompleto = () => eleccion.superior?.grupo === 'completo'
/** Pasos que aplican ahora (con vestido no hay "abajo"). */
const pasosActivos = () => PASOS.filter((p) => !(p.id === 'inferior' && esCompleto()))

function irA(i) {
  const activos = pasosActivos()
  paso = Math.max(0, Math.min(i, activos.length)) // activos.length = resumen
  pintar()
  window.scrollTo({ top: 0, behavior: 'smooth' })
}

function siguiente() { irA(paso + 1) }

function reiniciar() {
  Object.assign(eleccion, { superior: null, inferior: null, abrigo: null, calzado: null, accesorio: [] })
  verAlterno = false; outfitId = null
  irA(0)
}

/** Prendas elegidas, en orden de capas. */
function elegidas() {
  return [eleccion.superior, esCompleto() ? null : eleccion.inferior, eleccion.abrigo, eleccion.calzado, ...eleccion.accesorio].filter(Boolean)
}

function pintar() {
  const activos = pasosActivos()
  const enResumen = paso >= activos.length
  pintarPasos(activos, enResumen)
  pintarLlevas(enResumen)
  $('#paso').hidden = enResumen
  $('#resumen').hidden = !enResumen
  if (enResumen) pintarResumen()
  else pintarPaso(activos[paso])
}

function pintarPasos(activos, enResumen) {
  const ol = $('#pasos')
  ol.replaceChildren()
  ;[...activos, { id: 'resumen', titulo: 'Tu pinta' }].forEach((p, i) => {
    const li = document.createElement('li')
    const b = document.createElement('button')
    b.type = 'button'; b.textContent = p.titulo
    const hecho = p.id === 'resumen' ? false : p.id === 'accesorio' ? eleccion.accesorio.length > 0 : !!eleccion[p.id]
    if (i === paso || (enResumen && p.id === 'resumen')) b.setAttribute('aria-current', 'step')
    if (hecho) b.classList.add('hecho')
    // se puede volver a cualquier paso; avanzar al resumen solo si ya hay base
    b.disabled = p.id === 'resumen' && !puedeResumen()
    b.addEventListener('click', () => irA(i))
    li.append(b); ol.append(li)
  })
}

const puedeResumen = () => !!eleccion.superior && (esCompleto() || !!eleccion.inferior)

function pintarLlevas(enResumen) {
  const piezas = elegidas()
  $('#llevas').hidden = enResumen || !piezas.length
  const caja = $('#llevas-fotos')
  caja.replaceChildren(...piezas.map((p) => figura(p)))
}

// ------------------------------------------------------------------ un paso
function pintarPaso(def) {
  const caja = $('#paso')
  caja.replaceChildren()
  const h = document.createElement('h2'); h.textContent = def.pregunta
  caja.append(h)

  // paso 1: alternar entre "arriba" y "vestido o enterizo"
  let grupos = def.grupos
  if (def.alterno) {
    const hayAlterno = armario.some((p) => def.alterno.grupos.includes(p.grupo))
    if (hayAlterno) {
      const tabs = document.createElement('div'); tabs.className = 'chips'
      for (const [alterno, texto] of [[false, 'Arriba + abajo'], [true, def.alterno.texto]]) {
        const b = document.createElement('button')
        b.type = 'button'; b.className = 'chip'; b.textContent = texto
        b.setAttribute('aria-pressed', String(verAlterno === alterno))
        b.addEventListener('click', () => { verAlterno = alterno; pintar() })
        tabs.append(b)
      }
      caja.append(tabs)
    }
    if (verAlterno) grupos = def.alterno.grupos
  }

  const opciones = ordenar(armario.filter((p) => grupos.includes(p.grupo)))
  if (!opciones.length) {
    const p = document.createElement('p'); p.className = 'vacio'
    p.textContent = `No tienes prendas disponibles de este tipo. `
    const a = document.createElement('a'); a.href = './armario.html'; a.textContent = 'Agrégalas en tu armario'
    p.append(a, '.')
    caja.append(p)
  } else {
    const grilla = document.createElement('div'); grilla.className = 'grilla-armar'
    opciones.forEach(({ prenda, puntaje }, i) => grilla.append(opcion(def, prenda, i < 3 && puntaje >= 1 && elegidas().length > 0)))
    caja.append(grilla)
  }

  // botones de abajo
  const fila = document.createElement('div'); fila.className = 'fila acciones'
  if (paso > 0) fila.append(boton('← Atrás', 'secundario', () => irA(paso - 1)))
  if (def.opcional) fila.append(boton(def.opcional, 'secundario', () => {
    if (def.multiple) eleccion[def.id] = []; else eleccion[def.id] = null
    siguiente()
  }))
  const listo = def.multiple ? eleccion.accesorio.length > 0 : !!eleccion[def.id]
  if (listo) fila.append(boton(paso === pasosActivos().length - 1 ? 'Ver mi pinta' : 'Siguiente →', 'primario', siguiente))
  caja.append(fila)
}

/** Ordena por lo bien que combina con lo ya elegido; sin nada elegido, favoritas y menos usadas primero. */
function ordenar(lista) {
  const ya = elegidas()
  const evitar = new Set(perfil.colores_evitar ?? [])
  return lista.map((prenda) => {
    let puntaje = 0
    if (ya.length) {
      const otras = ya.filter((q) => q.id !== prenda.id)
      if (otras.length) {
        puntaje = otras.reduce((s, q) => s + armonia(prenda.colores, q.colores), 0) / otras.length
        const media = otras.reduce((s, q) => s + q.formalidad, 0) / otras.length
        puntaje -= Math.abs(prenda.formalidad - media) * 0.3
        const estampados = otras.filter((q) => q.estampado && q.estampado !== 'liso').length
        if (estampados && prenda.estampado && prenda.estampado !== 'liso') puntaje -= 1
        // lo que has armado, usado y marcado como favorita antes
        puntaje += gustoPinta(estilo, [...otras, prenda]).valor * 0.8
      }
    }
    if (objetivo !== null && prenda.grupo !== 'accesorio') puntaje -= Math.abs(prenda.formalidad - objetivo) * 0.25
    if (prenda.colores.some((c) => evitar.has(c))) puntaje -= 0.8
    if (prenda.favorita) puntaje += 0.2
    puntaje -= prenda.veces_usada * 0.01
    return { prenda, puntaje }
  }).sort((a, b) => b.puntaje - a.puntaje)
}

function opcion(def, prenda, sugerida) {
  const b = document.createElement('button')
  b.type = 'button'; b.className = 'opcion-prenda'
  const marcada = def.multiple ? eleccion.accesorio.some((x) => x.id === prenda.id) : eleccion[def.id]?.id === prenda.id
  b.setAttribute('aria-pressed', String(marcada))
  b.append(figura(prenda))
  if (sugerida) { const s = document.createElement('span'); s.className = 'sugerida'; s.textContent = 'Combina'; b.append(s) }
  b.addEventListener('click', () => {
    if (def.multiple) {
      eleccion.accesorio = marcada ? eleccion.accesorio.filter((x) => x.id !== prenda.id) : [...eleccion.accesorio, prenda]
      pintar()
      return
    }
    eleccion[def.id] = prenda
    if (prenda.grupo === 'completo') eleccion.inferior = null // con vestido/enterizo no hay "abajo"
    outfitId = null
    siguiente() // una sola prenda: avanza solo
  })
  return b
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

// ------------------------------------------------------------------ resumen
function pintarResumen() {
  const piezas = elegidas()
  const fotos = $('#final-fotos')
  fotos.replaceChildren(...piezas.map((p) => {
    const f = figura(p)
    const e = document.createElement('span'); e.className = 'capa'; e.textContent = ETIQUETA[p.grupo] ?? p.grupo
    f.prepend(e)
    return f
  }))
  const lista = $('#analisis')
  lista.replaceChildren(...analizar(piezas).map((t) => Object.assign(document.createElement('li'), { textContent: t })))
  $('#btn-poner').disabled = false; $('#btn-favorita').disabled = false; $('#btn-planear').disabled = false
  mensaje($('#msg-final'), '')
  // la IA junta las prendas en una imagen (crea la pinta si aún no está guardada)
  montarVista($('#vista-armar'), { prendas: piezas, urls, usuarioId: usuario.id, asegurarOutfit: crearOutfit })
  opinarIA(piezas)
}

/** Análisis con reglas (rápido, sin IA). */
function analizar(piezas) {
  const notas = []
  // colores
  let suma = 0, pares = 0
  const choques = []
  for (let i = 0; i < piezas.length; i++) {
    for (let j = i + 1; j < piezas.length; j++) {
      suma += armonia(piezas[i].colores, piezas[j].colores); pares++
      for (const a of piezas[i].colores) for (const b of piezas[j].colores) {
        if (CHOQUES.has([a, b].sort().join('|'))) choques.push(`${a} con ${b}`)
      }
    }
  }
  const color = pares ? suma / pares : 0
  if (choques.length) notas.push(`⚠️ Ojo con los colores: ${[...new Set(choques)].slice(0, 2).join(' y ')} suelen chocar.`)
  else if (color >= 1) notas.push('🎨 Los colores combinan muy bien.')
  else if (color >= 0.3) notas.push('🎨 Los colores funcionan.')
  else notas.push('🎨 Los colores no se lucen mucho juntos; un neutro (negro, blanco, beige, denim) ayudaría.')

  const evitar = (perfil.colores_evitar ?? []).filter((c) => piezas.some((p) => p.colores.includes(c)))
  if (evitar.length) notas.push(`🙅 Incluye ${evitar.join(', ')}, que marcaste como color a evitar.`)

  // estampados
  const estampados = piezas.filter((p) => p.estampado && p.estampado !== 'liso')
  if (estampados.length > 1) notas.push(`⚠️ Hay ${estampados.length} prendas estampadas (${estampados.map((p) => p.nombre).join(', ')}); suele verse mejor una sola protagonista.`)
  else if (estampados.length === 1) notas.push(`✨ "${estampados[0].nombre}" es la protagonista; lo demás la acompaña.`)

  // formalidad
  const forms = piezas.filter((p) => p.grupo !== 'accesorio')
  const fMin = Math.min(...forms.map((p) => p.formalidad)), fMax = Math.max(...forms.map((p) => p.formalidad))
  if (fMax - fMin >= 2) {
    const casual = forms.find((p) => p.formalidad === fMin), formal = forms.find((p) => p.formalidad === fMax)
    notas.push(`⚠️ Mezcla algo muy casual (${casual.nombre}) con algo formal (${formal.nombre}).`)
  } else {
    const media = Math.round(forms.reduce((s, p) => s + p.formalidad, 0) / forms.length)
    notas.push(`👔 Nivel: ${['', 'muy casual', 'casual', 'smart casual', 'formal', 'de gala'][media]}.`)
  }
  if (objetivo !== null) {
    const media = forms.reduce((s, p) => s + p.formalidad, 0) / forms.length
    if (media < objetivo - 1) notas.push(`📌 Para ${para.momento ?? para.plan.toLowerCase()} quizá convenga algo un poco más formal.`)
    else if (media > objetivo + 1) notas.push(`📌 Para ${para.momento ?? para.plan.toLowerCase()} quizá quede muy formal.`)
    else notas.push(`📌 Va bien para ${para.momento ?? para.plan.toLowerCase()}.`)
  }

  // clima
  if (clima) {
    const deDia = clima.franjas?.filter((f) => f.franja !== 'noche') ?? []
    const temp = deDia.length ? Math.min(...deDia.map((f) => f.temp_min)) : clima.temp_min
    const lluvia = deDia.length ? Math.max(...deDia.map((f) => f.lluvia_prob)) : clima.lluvia_prob
    const necesario = abrigoNecesario(temp)
    const base = piezas.filter((p) => ['superior', 'completo', 'inferior'].includes(p.grupo))
    const total = Math.max(...base.map((p) => p.calidez)) + (eleccion.abrigo ? eleccion.abrigo.calidez * 0.7 : 0)
    if (total < necesario - 1) notas.push(`🥶 Podría darte frío: ${nombreDia} la mínima es ${temp}°C${eleccion.abrigo ? '' : '. Agrega un abrigo'}.`)
    else if (total > necesario + 1.5) notas.push(`🥵 Podría darte calor con ${clima.temp_max}°C de máxima.`)
    else notas.push(`🌤️ Va bien con el clima de ${nombreDia} (${clima.temp_min}–${clima.temp_max}°C).`)
    if (lluvia >= 50) {
      if (eleccion.calzado?.apta_lluvia || eleccion.abrigo?.apta_lluvia) notas.push(`☔ Hay ${lluvia}% de lluvia y llevas algo que la aguanta.`)
      else notas.push(`☔ Hay ${lluvia}% de probabilidad de lluvia y nada de esto es para lluvia.`)
    }
  }
  if (!eleccion.calzado) notas.push('👟 No elegiste zapatos.')

  // tu estilo (aprendido de tus pintas)
  const gusto = gustoPinta(estilo, piezas)
  if (gusto.parecida) notas.push('💜 Va con tu estilo: se parece a pintas que te han gustado.')
  else if (gusto.valor <= -0.35) notas.push('🤔 Es distinta a lo que sueles elegir; si te gusta, guárdala y la app aprende.')
  return notas
}

let turnoIA = 0
/** Pide la opinión al asistente (cuenta como 1 mensaje del tope diario). */
async function opinarIA(piezas) {
  const turno = ++turnoIA
  const caja = $('#opinion')
  caja.className = 'opinion-ia cargando'
  caja.textContent = 'La IA está mirando tu pinta…'
  const describir = (p) => `- ${ETIQUETA[p.grupo] ?? p.grupo}: ${p.nombre} (${p.categoria}; colores: ${p.colores.join(', ') || 'sin dato'}; ` +
    `estampado: ${p.estampado}; formalidad ${p.formalidad}/5; calidez ${p.calidez}/5${p.apta_lluvia ? '; apta para lluvia' : ''})`
  const climaTxt = clima ? `Clima de ${nombreDia} en ${clima.ciudad}: ${clima.temp_min}–${clima.temp_max}°C, lluvia hasta ${clima.lluvia_prob}%.` : ''
  const pregunta = [
    'Armé esta pinta yo misma/o y quiero tu opinión sincera. No me propongas otra pinta completa: solo dime qué tal está y, si hace falta, un cambio puntual con una prenda que yo tenga.',
    ...piezas.map(describir),
    para.fecha ? `Es para ${nombreDia}${para.momento ? `: ${para.momento}` : ''}${para.plan ? ` (plan: ${para.plan})` : ''}.` : '',
    climaTxt,
    describirEstilo(estilo) && `Lo que la app sabe de mi estilo: ${describirEstilo(estilo)}`,
    'Responde en 4 a 6 líneas: si combina y por qué, si va con el clima, para qué ocasiones sirve y un consejo concreto.',
  ].filter(Boolean).join('\n')
  try {
    const { data: { session } } = await supabase.auth.getSession()
    if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
    const r = await fetch(`${SUPABASE_URL}/functions/v1/asistente`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
      body: JSON.stringify({ mensajes: [{ role: 'user', content: pregunta }], detalle: 'breve' }),
      signal: AbortSignal.timeout(120_000),
    }).catch(() => { throw new Error('No pude conectarme con la IA.') })
    const cuerpo = await r.json().catch(() => null)
    if (turno !== turnoIA) return
    if (!r.ok || !cuerpo?.respuesta) throw new Error(cuerpo?.error || 'La IA no pudo opinar esta vez.')
    caja.className = 'opinion-ia'
    caja.innerHTML = markdown(cuerpo.respuesta) // markdown() escapa todo el HTML primero
  } catch (e) {
    if (turno !== turnoIA) return
    caja.className = 'opinion-ia'
    caja.replaceChildren()
    const p = document.createElement('p'); p.className = 'ayuda'; p.textContent = `${e.message} El análisis de arriba sigue siendo válido.`
    caja.append(p, boton('Intentar de nuevo', 'secundario', () => opinarIA(piezas)))
  }
}

// ------------------------------------------------------------------ guardar
async function crearOutfit() {
  if (outfitId) return outfitId
  const id = crypto.randomUUID()
  const nombre = para.momento ? `Para ${para.momento.split(' · ')[0]}`.slice(0, 60) : 'Armada por mí'
  let r = await supabase.from('outfits').insert({ id, origen: 'manual', nombre })
  if (r.error) throw r.error
  const capa = (g) => (['abrigo', 'calzado', 'accesorio'].includes(g) ? g : 'base')
  r = await supabase.from('outfit_prendas').insert(elegidas().map((p) => ({ outfit_id: id, prenda_id: p.id, capa: capa(p.grupo) })))
  if (r.error) throw r.error
  outfitId = id
  return id
}

async function guardar(ponerHoy) {
  const boton = ponerHoy ? $('#btn-poner') : $('#btn-favorita')
  boton.disabled = true
  try {
    const id = await crearOutfit()
    if (ponerHoy) {
      // si ya la habías registrado hoy (en otra pantalla), no se cuenta dos veces
      const nueva = await registrarPuestaHoy(id)
      mensaje($('#msg-final'), nueva ? '¡Listo! Quedó en tu historial y en Mis pintas. Que te vaya bien hoy.' : 'Ya la tenías registrada hoy.', 'ok')
    } else {
      const r = await supabase.from('outfits').update({ favorito: true }).eq('id', id)
      if (r.error) throw r.error
      boton.textContent = '★ Guardada como favorita'
      mensaje($('#msg-final'), 'Guardada en tus favoritas. La encuentras en Mis pintas.', 'ok')
    }
  } catch (e) {
    boton.disabled = false
    mensaje($('#msg-final'), traducir(e.message))
  }
}

/** Guarda la pinta en el calendario para la fecha elegida (y el evento, si vino de uno). */
async function planear() {
  const b = $('#btn-planear')
  const fecha = $('#fecha-plan').value
  if (!esFecha(fecha) || fecha < hoy) return mensaje($('#msg-final'), 'Elige una fecha de hoy en adelante.')
  b.disabled = true
  try {
    const id = await crearOutfit()
    const mismoDia = fecha === para.fecha
    await planearPinta(supabase, usuario.id, { fecha, outfitId: id, momento: mismoDia ? para.momento : null, eventoId: mismoDia ? para.evento : null })
    mensaje($('#msg-final'), `Guardada en tu calendario para ${fecha === hoy ? 'hoy' : `el ${fechaLarga(fecha)}`}.`, 'ok')
    const a = document.createElement('a'); a.href = `./calendario.html?dia=${fecha}`; a.textContent = ' Ver en el calendario →'
    $('#msg-final').append(a)
  } catch (e) {
    b.disabled = false
    mensaje($('#msg-final'), traducir(e.message))
  }
}
