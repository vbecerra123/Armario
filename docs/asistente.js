import { supabase, $, montarNav, leerPrefs } from './app.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'

montarNav('asistente')

const GUARDADO = 'armario.chat'
const RAPIDAS = [
  ['👗 ¿Qué me pongo hoy?', 'según el clima y mis planes', '¿Qué me pongo hoy? Revisa el clima y propónme 2 o 3 outfits con mi ropa.'],
  ['🌧️ ¿Va a llover hoy?', 'clima por mañana, tarde y noche', '¿Cómo está el clima hoy en mi ciudad? ¿Necesito algo para la lluvia?'],
  ['🧺 Resumen de mi armario', 'qué tengo y qué me falta', 'Dame un resumen de mi armario y dime qué prendas me harían falta.'],
  ['🔁 Lo que no he usado', 'prendas olvidadas', '¿Qué prendas no he usado últimamente? Propónme cómo combinarlas.'],
]
const NOMBRES = {
  mi_perfil: 'perfil', actualizar_perfil: 'perfil', ver_catalogos: 'catálogos', agregar_prenda: 'agregó prenda',
  listar_prendas: 'armario', editar_prenda: 'editó prenda', resumen_armario: 'resumen', clima: 'clima',
  registrar_dia: 'tu día', generar_combinaciones: 'combinaciones', proponer_outfit: 'guardó outfit',
  responder_sugerencia: 'tu respuesta', registrar_uso: 'historial', historial: 'historial',
}

let mensajes = []
let ocupado = false
const entrada = $('#entrada')

const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session.user)

async function iniciar(usuario) {
  for (const [titulo, detalle, texto] of RAPIDAS) {
    const b = document.createElement('button')
    b.type = 'button'
    b.innerHTML = '<span></span><small></small>'
    b.querySelector('span').textContent = titulo
    b.querySelector('small').textContent = detalle
    b.addEventListener('click', () => enviar(texto))
    $('#rapidas').append(b)
  }
  supabase.from('perfiles').select('apodo').eq('id', usuario.id).single()
    .then(({ data }) => { if (data?.apodo) $('#saludo').textContent = `Hola, ${data.apodo}. ¿En qué te ayudo?` })

  try { mensajes = JSON.parse(sessionStorage.getItem(GUARDADO) || '[]') } catch { mensajes = [] }
  for (const m of mensajes) pintar(m)
  actualizarVacio()

  $('#form').addEventListener('submit', (e) => { e.preventDefault(); enviar(entrada.value) })
  entrada.addEventListener('keydown', (e) => {
    if (e.key === 'Enter' && !e.shiftKey) { e.preventDefault(); enviar(entrada.value) }
  })
  entrada.addEventListener('input', ajustarAltura)
  $('#btn-nueva').addEventListener('click', () => {
    mensajes = []; sessionStorage.removeItem(GUARDADO)
    $('#mensajes').replaceChildren(); actualizarVacio(); enfocar()
  })

  // Viene desde "Hoy" con la pregunta ya escrita
  const q = new URLSearchParams(location.search).get('q')
  // Solo deja la pregunta escrita: la persona la revisa y la envía. Enviarla sola permitiría que un enlace
  // ajeno le diera órdenes al asistente (archivar prendas, cambiar el perfil…) sin que la persona lo note.
  if (q) {
    history.replaceState(null, '', location.pathname)
    entrada.value = q.slice(0, 2000); ajustarAltura(); entrada.focus()
  }
}

async function enviar(texto) {
  texto = texto.trim()
  if (!texto || ocupado) return
  ocupado = true
  $('#btn-enviar').disabled = true
  entrada.value = ''; ajustarAltura()

  const mio = { role: 'user', content: texto }
  mensajes.push(mio); pintar(mio); actualizarVacio()
  const escribiendo = burbuja('ia')
  escribiendo.classList.add('escribiendo')
  escribiendo.innerHTML = '<i></i><i></i><i></i>'
  bajar()

  try {
    const data = await preguntar(estado => {
      escribiendo.classList.add('con-estado')
      escribiendo.innerHTML = '<i></i><i></i><i></i><span></span>'
      escribiendo.querySelector('span').textContent = estado
    })
    const suyo = { role: 'assistant', content: data.respuesta, herramientas: data.herramientas ?? [], outfits: data.outfits ?? [] }
    mensajes.push(suyo)
    escribiendo.remove(); pintar(suyo)
  } catch (e) {
    escribiendo.remove()
    mensajes.pop() // la pregunta no se respondió: se puede reintentar
    const b = burbuja('ia'); b.classList.add('error'); b.textContent = e.message
    entrada.value = texto
  } finally {
    sessionStorage.setItem(GUARDADO, JSON.stringify(mensajes.slice(-30)))
    ocupado = false
    $('#btn-enviar').disabled = false
    bajar(); enfocar()
  }
}

const AVANCE = {
  clima: 'Mirando el clima…', registrar_dia: 'Anotando tu día…', listar_prendas: 'Revisando tu armario…',
  resumen_armario: 'Resumiendo tu armario…', generar_combinaciones: 'Armando combinaciones…', historial: 'Revisando tu historial…',
  proponer_outfit: 'Guardando el outfit…', ver_catalogos: 'Revisando los catálogos…', agregar_prenda: 'Agregando la prenda…',
  editar_prenda: 'Actualizando la prenda…', registrar_uso: 'Guardando en tu historial…', responder_sugerencia: 'Guardando tu respuesta…',
  actualizar_perfil: 'Actualizando tu perfil…',
}

/** Llama a la función con streaming y va avisando el avance; devuelve { respuesta, herramientas }. */
async function preguntar(alAvanzar) {
  const { data: { session } } = await supabase.auth.getSession()
  if (!session) { location.replace('./index.html'); throw new Error('Tu sesión venció.') }
  let r
  try {
    r = await fetch(`${SUPABASE_URL}/functions/v1/asistente`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
      body: JSON.stringify({ mensajes: mensajes.map(({ role, content }) => ({ role, content })), detalle: leerPrefs().detalle, stream: true }),
      signal: AbortSignal.timeout(150_000),
    })
  } catch (e) {
    throw new Error(e.name === 'TimeoutError' ? 'El asistente tardó demasiado. Intenta de nuevo.' : 'No pude conectarme con el asistente. Revisa tu internet e intenta de nuevo.')
  }
  if (!r.ok) {
    const cuerpo = await r.json().catch(() => null)
    throw new Error(cuerpo?.codigo === 'sin_llave'
      ? 'El asistente aún no está configurado. Falta la llave gratuita del modelo (mira el README, sección "Asistente").'
      : cuerpo?.error || 'No pude conectarme con el asistente. Intenta de nuevo.')
  }
  const lector = r.body.pipeThrough(new TextDecoderStream()).getReader()
  let pendiente = '', vueltas = 0
  while (true) {
    const { value, done } = await lector.read()
    if (done) break
    pendiente += value
    let corte
    while ((corte = pendiente.indexOf('\n')) >= 0) {
      const linea = pendiente.slice(0, corte).trim()
      pendiente = pendiente.slice(corte + 1)
      if (!linea) continue
      const e = JSON.parse(linea)
      if (e.tipo === 'pensando') alAvanzar(vueltas++ ? 'Preparando tu respuesta…' : 'Pensando…')
      else if (e.tipo === 'herramientas') alAvanzar(AVANCE[e.nombres[0]] ?? 'Consultando tu armario…')
      else if (e.tipo === 'fin') { console.debug('asistente ms', e.ms); return e }
      else if (e.tipo === 'error') throw new Error(e.error)
    }
  }
  throw new Error('Se cortó la conexión con el asistente. Intenta de nuevo.')
}

// ------------------------------------------------------------------ pintar
function burbuja(quien) {
  const b = document.createElement('div')
  b.className = `burbuja ${quien}`
  $('#mensajes').append(b)
  return b
}

function pintar(m) {
  if (m.role === 'user') { burbuja('yo').textContent = m.content; return }
  const b = burbuja('ia')
  b.innerHTML = markdown(m.content)
  const usadas = [...new Set((m.herramientas ?? []).map((h) => NOMBRES[h] ?? h))]
  if (usadas.length) {
    const caja = document.createElement('div'); caja.className = 'herramientas-usadas'
    for (const u of usadas) { const s = document.createElement('span'); s.textContent = u; caja.append(s) }
    b.append(caja)
  }
  if (m.outfits?.length) pintarOutfits(m.outfits)
}

// ------------------------------------------------------------------ fotos de los outfits
const BUCKET = 'prendas'
const prendasVistas = new Map() // id → { nombre, categoria, foto_path }
const urlsFirmadas = new Map()  // ruta → { url, vence }

/** Pinta las tarjetas enseguida y luego carga los datos y las fotos con la sesión de la persona (RLS). */
function pintarOutfits(outfits) {
  const caja = document.createElement('div')
  caja.className = 'outfits-chat'
  $('#mensajes').append(caja)
  const tarjetas = outfits.map((o) => {
    const t = document.createElement('article'); t.className = 'outfit-chat'
    const h = document.createElement('h3'); h.textContent = o.titulo || 'Outfit'
    const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
    for (const id of o.prenda_ids) {
      const f = document.createElement('figure'); f.dataset.id = id
      f.innerHTML = '<div class="sin-imagen-mini cargando-foto"></div><figcaption></figcaption>'
      fotos.append(f)
    }
    t.append(h, fotos); caja.append(t)
    return t
  })
  completarOutfits(tarjetas).catch(() => {})
}

async function completarOutfits(tarjetas) {
  const ids = [...new Set(tarjetas.flatMap((t) => [...t.querySelectorAll('figure')].map((f) => f.dataset.id)))]
  const faltan = ids.filter((id) => !prendasVistas.has(id))
  if (faltan.length) {
    const { data } = await supabase.from('v_prendas').select('id, nombre, categoria, foto_path').in('id', faltan)
    for (const p of data ?? []) prendasVistas.set(p.id, p)
  }
  const ahora = Date.now()
  const rutas = ids.map((id) => prendasVistas.get(id)?.foto_path).filter((r) => r && !(urlsFirmadas.get(r)?.vence > ahora))
  if (rutas.length) {
    const { data } = await supabase.storage.from(BUCKET).createSignedUrls([...new Set(rutas)], 3600)
    for (const f of data ?? []) if (f.signedUrl) urlsFirmadas.set(f.path, { url: f.signedUrl, vence: ahora + 55 * 60_000 })
  }
  for (const t of tarjetas) {
    for (const f of t.querySelectorAll('figure')) {
      const p = prendasVistas.get(f.dataset.id)
      if (!p) { f.remove(); continue } // id que no es de su armario
      f.querySelector('figcaption').textContent = p.nombre
      const url = p.foto_path && urlsFirmadas.get(p.foto_path)?.url
      const marco = f.querySelector('.sin-imagen-mini')
      if (url) {
        const img = document.createElement('img'); img.src = url; img.alt = p.nombre; img.loading = 'lazy'
        img.addEventListener('click', () => ampliar(url, p.nombre))
        marco.replaceWith(img)
      } else {
        marco.classList.remove('cargando-foto'); marco.textContent = p.categoria
      }
    }
    if (!t.querySelector('figure')) t.remove()
  }
  bajar()
}

function ampliar(url, nombre) {
  let d = $('#dlg-foto')
  if (!d) {
    d = document.createElement('dialog'); d.id = 'dlg-foto'; d.className = 'dlg-foto'
    d.innerHTML = '<img alt=""><p></p>'
    d.addEventListener('click', () => d.close())
    document.body.append(d)
  }
  d.querySelector('img').src = url; d.querySelector('img').alt = nombre
  d.querySelector('p').textContent = nombre
  d.showModal()
}

/** Markdown mínimo y seguro: párrafos, viñetas, listas numeradas y **negritas**. */
function markdown(texto) {
  const escapar = (s) => s.replace(/[&<>"']/g, (c) => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' })[c])
  const enLinea = (s) => escapar(s).replace(/\*\*(.+?)\*\*/g, '<strong>$1</strong>').replace(/(^|\W)\*(?!\s)(.+?)\*(?=\W|$)/g, '$1<em>$2</em>')
  let html = '', lista = null
  const cerrar = () => { if (lista) { html += `</${lista}>`; lista = null } }
  for (const linea of texto.split('\n')) {
    const vineta = linea.match(/^\s*[-*•]\s+(.*)/), numero = linea.match(/^\s*\d+[.)]\s+(.*)/)
    if (vineta || numero) {
      const tipo = vineta ? 'ul' : 'ol'
      if (lista !== tipo) { cerrar(); html += `<${tipo}>`; lista = tipo }
      html += `<li>${enLinea((vineta ?? numero)[1])}</li>`
    } else if (linea.trim()) {
      cerrar()
      html += `<p>${enLinea(linea.replace(/^#+\s*/, ''))}</p>`
    } else cerrar()
  }
  cerrar()
  return html
}

/** Devuelve el foco al campo solo con mouse/teclado: en el celular abriría el teclado encima de la respuesta. */
function enfocar() { if (matchMedia('(pointer: fine)').matches) entrada.focus() }
function actualizarVacio() { $('#vacio').hidden = mensajes.length > 0 }
function ajustarAltura() { entrada.style.height = 'auto'; entrada.style.height = `${Math.min(entrada.scrollHeight, 160)}px` }
function bajar() { requestAnimationFrame(() => window.scrollTo({ top: document.body.scrollHeight, behavior: 'smooth' })) }
