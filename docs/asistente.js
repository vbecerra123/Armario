import { supabase, $, montarNav, leerPrefs } from './app.js'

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
    $('#mensajes').replaceChildren(); actualizarVacio(); entrada.focus()
  })

  // Viene desde "Hoy" con la pregunta ya escrita
  const q = new URLSearchParams(location.search).get('q')
  if (q) { history.replaceState(null, '', location.pathname); enviar(q) }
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
    const { data, error } = await supabase.functions.invoke('asistente', {
      body: { mensajes: mensajes.map(({ role, content }) => ({ role, content })), detalle: leerPrefs().detalle },
    })
    if (error) {
      let cuerpo = null
      try { cuerpo = await error.context?.json?.() } catch { /* sin cuerpo */ }
      throw new Error(cuerpo?.codigo === 'sin_llave'
        ? 'El asistente aún no está configurado. Falta la llave gratuita del modelo (mira el README, sección "Asistente").'
        : cuerpo?.error || 'No pude conectarme con el asistente. Revisa tu internet e intenta de nuevo.')
    }
    const suyo = { role: 'assistant', content: data.respuesta, herramientas: data.herramientas ?? [] }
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
    bajar(); entrada.focus()
  }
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

function actualizarVacio() { $('#vacio').hidden = mensajes.length > 0 }
function ajustarAltura() { entrada.style.height = 'auto'; entrada.style.height = `${Math.min(entrada.scrollHeight, 160)}px` }
function bajar() { requestAnimationFrame(() => window.scrollTo({ top: document.body.scrollHeight, behavior: 'smooth' })) }
