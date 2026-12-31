import { createClient } from './lib/supabase-js.js' // versión fija, guardada en la web (no se baja de un CDN)
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'

export const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY)
export const URL_MCP = `${SUPABASE_URL}/functions/v1/mcp`
export const BUCKET = 'prendas'

/** Fecha de hoy en Bogotá (como la app y la base), AAAA-MM-DD. */
export const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })

/** Sesión o, si no hay, de vuelta al inicio. Devuelve el usuario (o null mientras redirige). */
export async function exigirSesion() {
  const { data: { session } } = await supabase.auth.getSession()
  if (!session) { location.replace('./index.html'); return null }
  return session.user
}

/** URLs firmadas (1 hora) de las fotos: { ruta: url }. Sin error si falla: las fotos salen como muestra de color. */
export async function firmar(rutas) {
  const unicas = [...new Set(rutas.filter(Boolean))]
  if (!unicas.length) return {}
  const { data } = await supabase.storage.from(BUCKET).createSignedUrls(unicas, 3600)
  return Object.fromEntries((data ?? []).filter((x) => x.signedUrl).map((x) => [x.path, x.signedUrl]))
}

/**
 * Llama a una función del servidor (armar, maleta, analizar-prenda…). Las funciones responden
 * { error } con el mensaje ya en español (tope diario, IA ocupada…); si no, se usa `falla`.
 */
export async function llamarFuncion(nombre, cuerpo, { falla = 'Algo salió mal. Intenta de nuevo.', sinRed = 'No pude conectarme. Revisa tu internet.', espera = 130_000 } = {}) {
  const { data: { session } } = await supabase.auth.getSession()
  if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
  const r = await fetch(`${SUPABASE_URL}/functions/v1/${nombre}`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
    body: JSON.stringify(cuerpo),
    signal: AbortSignal.timeout(espera),
  }).catch((e) => { throw new Error(e?.name === 'TimeoutError' ? 'La IA tardó demasiado. Intenta de nuevo.' : sinRed) })
  const datos = await r.json().catch(() => null)
  if (!r.ok || !datos) throw new Error(datos?.error || falla)
  return datos
}

/**
 * "Me la pongo hoy" desde cualquier pantalla (Hoy, Armar, Mis pintas, Calendario): un solo lugar escribe en `usos`.
 * Si esa pinta ya quedó registrada hoy no se repite, porque cada fila suma `veces_usada` a sus prendas.
 * Devuelve false si ya estaba registrada (registrarPuestaHoy en la app).
 */
export async function registrarPuestaHoy(outfitId, diaId = null) {
  const fecha = hoyBogota()
  const ya = await supabase.from('usos').select('id').eq('outfit_id', outfitId).eq('fecha', fecha).limit(1)
  if (ya.error) throw ya.error
  if (ya.data?.length) return false
  const { error } = await supabase.from('usos').insert({ outfit_id: outfitId, fecha, ...(diaId ? { dia_id: diaId } : {}) })
  if (error) throw error
  return true
}

/**
 * Al volver a la pestaña (desde otra app o pestaña) lo de hoy pudo cambiar: se llama a `alVolver`.
 * Si pasó la medianoche con la página abierta, se recarga entera (el día de ayer ya no sirve).
 */
export function alVolverAVer(alVolver) {
  const dia = hoyBogota()
  const revisar = () => {
    if (document.visibilityState !== 'visible') return
    if (hoyBogota() !== dia) return location.reload()
    alVolver()
  }
  document.addEventListener('visibilitychange', revisar)
  // al volver con "atrás" el navegador puede mostrar la página guardada en memoria
  addEventListener('pageshow', (e) => { if (e.persisted) revisar() })
}

export const $ = (sel, raiz = document) => raiz.querySelector(sel)

// ------------------------------------------------------------------ preferencias de la web (en este navegador)
const PREFS = 'armario.prefs'
export const PREFS_INICIALES = { tema: 'sistema', paleta: 'lino', detalle: 'breve' }
/** Paletas de la app (PALETAS_FONDO en ui/theme/Color.kt): id, nombre y muestra; y el fondo claro/oscuro para la barra del navegador. */
export const PALETAS = [
  { id: 'lino', nombre: 'Lino', muestra: '#5C6B4F', claro: '#F6F4ED', oscuro: '#191B17' },
  { id: 'rosa', nombre: 'Rosa cálido', muestra: '#95586A', claro: '#FFF7F7', oscuro: '#21191D' },
  { id: 'cielo', nombre: 'Cielo', muestra: '#426C86', claro: '#F1F7FB', oscuro: '#151E24' },
  { id: 'lavanda', nombre: 'Lavanda', muestra: '#6B5D8C', claro: '#F7F4FC', oscuro: '#1D1A24' },
]
export function leerPrefs() {
  let p
  try { p = { ...PREFS_INICIALES, ...JSON.parse(localStorage.getItem(PREFS) || '{}') } } catch { p = { ...PREFS_INICIALES } }
  // Los acentos del diseño anterior (aurora, coral…) ya no existen: se usa la paleta Lino.
  if (!PALETAS.some((x) => x.id === p.paleta)) p.paleta = 'lino'
  delete p.acento
  return p
}
export function guardarPrefs(cambios) {
  const p = { ...leerPrefs(), ...cambios }
  localStorage.setItem(PREFS, JSON.stringify(p))
  aplicarPrefs(p)
  return p
}
export function aplicarPrefs(p = leerPrefs()) {
  document.documentElement.dataset.tema = p.tema
  document.documentElement.dataset.paleta = p.paleta
  // La barra del navegador del celular sigue el tema y la paleta elegidos (no solo los del sistema)
  const paleta = PALETAS.find((x) => x.id === p.paleta) ?? PALETAS[0]
  document.querySelectorAll('meta[name="theme-color"]').forEach((m) => {
    const oscuro = p.tema === 'oscuro' || (p.tema === 'sistema' && /dark/.test(m.media))
    m.setAttribute('content', oscuro ? paleta.oscuro : paleta.claro)
  })
}
aplicarPrefs()

// ------------------------------------------------------------------ colores de ropa (paleta común)
export const COLORES = {
  negro: '#1d1d1d', blanco: '#ffffff', gris: '#9a9a9a', beige: '#d9c7a7', crema: '#f2e8d0', hueso: '#ece4d4',
  camel: '#b8864f', 'café': '#6b4426', kaki: '#a39a6b', 'azul marino': '#1f2d52', azul: '#2f6fd1', denim: '#4a6a93',
  celeste: '#9cc8ec', verde: '#2f8a4b', 'verde oliva': '#6b6b2f', rojo: '#c62828', vinotinto: '#6d1a2a',
  rosado: '#f2a7bf', lila: '#c3a6e0', morado: '#6a3d9a', amarillo: '#f3d33b', mostaza: '#c9a227',
  naranja: '#ef7d22', terracota: '#c0603d', dorado: '#c9a64b', plateado: '#c4c7cc',
}

// ------------------------------------------------------------------ navegación de la app
const ICONOS = {
  hoy: '<path d="M12 3v2M12 19v2M5.6 5.6 7 7M17 17l1.4 1.4M3 12h2M19 12h2M5.6 18.4 7 17M17 7l1.4-1.4"/><circle cx="12" cy="12" r="4"/>',
  calendario: '<rect x="3.5" y="5" width="17" height="15.5" rx="2.5"/><path d="M3.5 10h17M8 3v4M16 3v4"/><path d="M8 14h2M14 14h2M8 17.5h2"/>',
  armario: '<path d="M12 4a2 2 0 0 1 2 2c0 1-1 1.5-2 2.2V9l8.5 6.3a1.5 1.5 0 0 1-.9 2.7H4.4a1.5 1.5 0 0 1-.9-2.7L12 9"/>',
  armar: '<rect x="4" y="3" width="16" height="7" rx="2"/><rect x="4" y="14" width="7" height="7" rx="2"/><path d="M17.5 14v7M14 17.5h7"/>',
  mas: '<rect x="4" y="4" width="6" height="6" rx="1.2"/><rect x="14" y="4" width="6" height="6" rx="1.2"/><rect x="4" y="14" width="6" height="6" rx="1.2"/><rect x="14" y="14" width="6" height="6" rx="1.2"/>',
  asistente: '<path d="M12 3l1.8 4.7L18.5 9.5l-4.7 1.8L12 16l-1.8-4.7L5.5 9.5l4.7-1.8z"/><path d="M19 15l.8 2.2L22 18l-2.2.8L19 21l-.8-2.2L16 18l2.2-.8z"/>',
  ajustes: '<circle cx="12" cy="12" r="3"/><path d="M19.4 15a1.7 1.7 0 0 0 .3 1.8l.1.1a2 2 0 1 1-2.8 2.8l-.1-.1a1.7 1.7 0 0 0-1.8-.3 1.7 1.7 0 0 0-1 1.5V21a2 2 0 1 1-4 0v-.1a1.7 1.7 0 0 0-1.1-1.5 1.7 1.7 0 0 0-1.8.3l-.1.1a2 2 0 1 1-2.8-2.8l.1-.1a1.7 1.7 0 0 0 .3-1.8 1.7 1.7 0 0 0-1.5-1H3a2 2 0 1 1 0-4h.1a1.7 1.7 0 0 0 1.5-1.1 1.7 1.7 0 0 0-.3-1.8l-.1-.1a2 2 0 1 1 2.8-2.8l.1.1a1.7 1.7 0 0 0 1.8.3H9a1.7 1.7 0 0 0 1-1.5V3a2 2 0 1 1 4 0v.1a1.7 1.7 0 0 0 1 1.5 1.7 1.7 0 0 0 1.8-.3l.1-.1a2 2 0 1 1 2.8 2.8l-.1.1a1.7 1.7 0 0 0-.3 1.8V9a1.7 1.7 0 0 0 1.5 1H21a2 2 0 1 1 0 4h-.1a1.7 1.7 0 0 0-1.5 1z"/>',
}
// Las mismas 5 pestañas de la app; el Asistente y "Más" se abren con los botones de arriba (como en la app).
const SECCIONES = [['hoy', 'Hoy', './hoy.html'], ['calendario', 'Calendario', './calendario.html'], ['armar', 'Armar', './armar.html'], ['armario', 'Armario', './armario.html'], ['ajustes', 'Ajustes', './ajustes.html']]

/** Percha minimalista de la marca (ic_marca_percha en la app). */
export const PERCHA = '<svg viewBox="14 14 80 66" fill="none" stroke="currentColor" stroke-width="6" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M54,39 C54,32 62,31 62,24 C62,18 54,18 54,24 M54,39 L22,61 C17,65 20,74 26,74 H82 C88,74 91,65 86,61 Z"/></svg>'

export const icono = (nombre) =>
  `<svg viewBox="0 0 24 24" width="22" height="22" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">${ICONOS[nombre]}</svg>`

/** Pinta la cabecera con el logo y la barra de secciones (abajo en el celular, arriba en el computador). */
export function montarNav(actual) {
  const principal = document.querySelector('main, .chat')
  if (principal) { principal.id ||= 'principal'; principal.tabIndex = -1 }
  const cab = document.createElement('header')
  cab.className = 'app-cabecera'
  cab.innerHTML = `
    <a class="saltar" href="#${principal?.id ?? 'principal'}">Saltar al contenido</a>
    <a class="logo" href="./hoy.html"><span class="logo-marca">${PERCHA}</span><span>Armario <b>IA</b></span></a>
    <div class="derecha">
      <nav class="nav-app" aria-label="Secciones">
        ${SECCIONES.map(([id, nombre, url]) => `<a href="${url}" ${id === actual ? 'aria-current="page"' : ''}>${icono(id)}<span>${nombre}</span></a>`).join('')}
      </nav>
      <a class="boton-asistente" href="./mas.html" aria-label="Más herramientas" title="Más" ${actual === 'mas' ? 'aria-current="page"' : ''}>${icono('mas')}</a>
      <a class="boton-asistente" href="./asistente.html" aria-label="Asistente" title="Asistente" ${actual === 'asistente' ? 'aria-current="page"' : ''}>${icono('asistente')}</a>
    </div>`
  document.body.prepend(cab)
}

/** Aviso flotante breve. */
export function aviso(texto, tipo = 'ok') {
  let t = document.querySelector('.aviso')
  if (!t) { t = document.createElement('div'); t.className = 'aviso'; t.setAttribute('role', 'status'); document.body.append(t) }
  t.textContent = texto
  t.dataset.tipo = tipo
  t.classList.add('visible')
  clearTimeout(t._t)
  t._t = setTimeout(() => t.classList.remove('visible'), 2600)
}

export function mensaje(el, texto, tipo = 'error') {
  el.textContent = texto
  el.className = `msg ${tipo}`
  el.setAttribute('role', tipo === 'error' ? 'alert' : 'status')
  el.hidden = !texto
}

/**
 * Pinta el formulario de entrar / crear cuenta / recuperar contraseña dentro de `contenedor`.
 * Llama a `alEntrar(session)` cuando hay sesión.
 */
export function montarLogin(contenedor, alEntrar) {
  contenedor.innerHTML = `
    <p class="saludo-sub" id="saludo-login">Qué bueno tenerte aquí.</p>
    <div class="tabs" role="tablist">
      <button type="button" class="tab activo" data-modo="entrar">Entrar</button>
      <button type="button" class="tab" data-modo="registro">Crear cuenta</button>
    </div>
    <form id="form-auth" novalidate>
      <label class="solo-registro" hidden>Apodo<input name="apodo" autocomplete="nickname" placeholder="¿Cómo te llamamos?"></label>
      <label>Correo<input name="email" type="email" autocomplete="email" spellcheck="false" required></label>
      <label class="no-recuperar">Contraseña<input name="password" type="password" autocomplete="current-password" minlength="8" required></label>
      <p class="msg" hidden></p>
      <button type="submit" class="primario">Entrar</button>
    </form>
    <button type="button" class="enlace" id="btn-olvide">Olvidé mi contraseña</button>
    <div class="separador"><span>o</span></div>
    <button type="button" class="google" id="btn-google">
      <svg width="18" height="18" viewBox="0 0 48 48" aria-hidden="true"><path fill="#FFC107" d="M43.6 20.5H42V20H24v8h11.3C33.7 32.7 29.2 36 24 36c-6.6 0-12-5.4-12-12s5.4-12 12-12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 12.9 4 4 12.9 4 24s8.9 20 20 20 20-8.9 20-20c0-1.3-.1-2.4-.4-3.5z"/><path fill="#FF3D00" d="m6.3 14.7 6.6 4.8C14.7 15.1 19 12 24 12c3.1 0 5.8 1.2 7.9 3.1l5.7-5.7C34 6.1 29.3 4 24 4 16.3 4 9.7 8.3 6.3 14.7z"/><path fill="#4CAF50" d="M24 44c5.2 0 9.9-2 13.4-5.2l-6.2-5.2C29.2 35.1 26.7 36 24 36c-5.2 0-9.6-3.3-11.3-8l-6.5 5C9.5 39.6 16.2 44 24 44z"/><path fill="#1976D2" d="M43.6 20.5H42V20H24v8h11.3c-.8 2.2-2.2 4.2-4.1 5.6l6.2 5.2C37 39.2 44 34 44 24c0-1.3-.1-2.4-.4-3.5z"/></svg>
      Continuar con Google
    </button>`

  const form = $('#form-auth', contenedor)
  const msg = $('.msg', form)
  const boton = $('button[type=submit]', form)
  let modo = 'entrar'

  const ponerModo = (m) => {
    modo = m
    contenedor.querySelectorAll('.tab').forEach((t) => t.classList.toggle('activo', t.dataset.modo === m))
    $('.solo-registro', form).hidden = m !== 'registro'
    $('.no-recuperar', form).hidden = m === 'recuperar'
    form.password.required = m !== 'recuperar'
    form.password.autocomplete = m === 'registro' ? 'new-password' : 'current-password'
    boton.textContent = { entrar: 'Entrar', registro: 'Crear cuenta', recuperar: 'Enviar enlace' }[m]
    $('#saludo-login', contenedor).textContent = m === 'registro' ? 'Un espacio para tu estilo.' : 'Qué bueno tenerte aquí.'
    mensaje(msg, '')
  }
  contenedor.querySelectorAll('.tab').forEach((t) => t.addEventListener('click', () => ponerModo(t.dataset.modo)))
  $('#btn-olvide', contenedor).addEventListener('click', () => ponerModo('recuperar'))
  form.addEventListener('input', () => mensaje(msg, ''))

  form.addEventListener('submit', async (e) => {
    e.preventDefault()
    const email = form.email.value.trim()
    const password = form.password.value
    if (!email || !form.email.checkValidity()) return mensaje(msg, 'Escribe un correo válido.')
    if (modo !== 'recuperar' && password.length < 8) return mensaje(msg, 'La contraseña debe tener al menos 8 caracteres.')

    boton.disabled = true
    try {
      if (modo === 'entrar') {
        const { data, error } = await supabase.auth.signInWithPassword({ email, password })
        if (error) throw error
        alEntrar(data.session)
      } else if (modo === 'registro') {
        const { data, error } = await supabase.auth.signUp({
          email, password,
          options: { data: { apodo: form.apodo.value.trim() }, emailRedirectTo: location.href },
        })
        if (error) throw error
        if (data.session) alEntrar(data.session)
        else mensaje(msg, 'Te enviamos un correo para confirmar tu cuenta. Ábrelo y vuelve aquí.', 'ok')
      } else {
        const { error } = await supabase.auth.resetPasswordForEmail(email, { redirectTo: new URL('./', import.meta.url).href })
        if (error) throw error
        mensaje(msg, 'Si el correo existe, te llegará un enlace para cambiar la contraseña.', 'ok')
      }
    } catch (err) {
      mensaje(msg, traducir(err.message))
    } finally {
      boton.disabled = false
    }
  })

  $('#btn-google', contenedor).addEventListener('click', async () => {
    const { error } = await supabase.auth.signInWithOAuth({ provider: 'google', options: { redirectTo: location.href } })
    if (error) mensaje(msg, traducir(error.message))
  })
}

export function traducir(m = '') {
  if (/invalid login credentials/i.test(m)) return 'Correo o contraseña incorrectos.'
  if (/email not confirmed/i.test(m)) return 'Primero confirma tu correo con el enlace que te enviamos.'
  if (/already registered/i.test(m)) return 'Ese correo ya tiene cuenta. Usa "Entrar".'
  if (/rate limit/i.test(m)) return 'Demasiados intentos. Espera un momento y vuelve a intentar.'
  if (/password/i.test(m) && /least/i.test(m)) return 'La contraseña es muy corta.'
  return m || 'Algo salió mal. Intenta de nuevo.'
}
