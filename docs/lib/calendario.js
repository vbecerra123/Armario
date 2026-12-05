// Calendario: planes del día, conexión de solo lectura con Google Calendar y pintas planeadas.
//
// Google Calendar se lee DESDE EL NAVEGADOR con Google Identity Services (token de 1 hora, sin backend):
// - permisos: solo lectura de eventos y de la lista de calendarios; la app nunca escribe en tu calendario;
// - el token vive en sessionStorage (se borra al cerrar la pestaña); no se guarda en la base de datos;
// - los eventos tampoco se guardan en la base: solo el título del evento al que asocias una pinta.
import { GOOGLE_CLIENT_ID } from '../google-config.js'

export const ZONA = 'America/Bogota'
export const hoyISO = () => new Date().toLocaleDateString('en-CA', { timeZone: ZONA })

// plan → ocasión del catálogo + formalidad sugerida (lo usan Hoy, Armar y el calendario)
export const PLANES = {
  'Universidad': ['universidad', 2], 'Oficina': ['oficina', 4], 'Reunión formal': ['reunión formal', 4],
  'Día normal': ['diario', 2], 'Cita': ['cita', 3], 'Fiesta': ['fiesta', 4], 'Casa': ['casa', 1], 'Deporte': ['deporte', 1],
}

// palabras del título del evento → plan (en este orden: lo más específico primero)
const PISTAS = [
  ['Reunión formal', /\b(entrevista|sustentacion|presentacion|comite|junta directiva|cliente|clientes|boda|matrimonio|grado|graduacion|gala|misa|funeral|velorio)\b/],
  ['Deporte', /\b(gym|gimnasio|futbol|partido|yoga|correr|running|entreno|entrenamiento|pilates|natacion|crossfit|bici|ciclismo|tenis|baloncesto|spinning|caminata)\b/],
  ['Fiesta', /\b(fiesta|rumba|cumple|cumpleanos|concierto|discoteca|farra|despedida|parche|integracion)\b/],
  ['Cita', /\b(cita|date|cena|almuerzo|brunch|aniversario)\b/],
  ['Universidad', /\b(clase|clases|universidad|u|parcial|examen|quiz|taller|laboratorio|lab|catedra|seminario|curso|colegio|tutoria|monitoria)\b/],
  ['Oficina', /\b(reunion|meeting|oficina|trabajo|standup|daily|sync|sprint|1:1|one on one|llamada|call|turno)\b/],
]
const normalizar = (t) => t.toLowerCase().normalize('NFD').replace(/[̀-ͯ]/g, '')

/** Adivina el plan de un evento por su título. null si no hay pistas. */
export function planDeEvento(titulo = '') {
  const t = normalizar(titulo)
  return PISTAS.find(([, re]) => re.test(t))?.[0] ?? null
}

/** El plan "más exigente" del día (el más formal), para precargar Hoy. */
export function planDelDia(eventos) {
  const planes = eventos.map((e) => planDeEvento(e.titulo)).filter(Boolean)
  return planes.sort((a, b) => PLANES[b][1] - PLANES[a][1])[0] ?? null
}

/** "Reunión con cliente · 9:00" o "Viaje · todo el día". */
export const etiquetaEvento = (e) => `${e.titulo} · ${e.todoElDia ? 'todo el día' : e.hora}`

/** "jueves 10 de diciembre" a partir de "2026-12-10". */
export const fechaLarga = (f, opciones = { weekday: 'long', day: 'numeric', month: 'long' }) =>
  new Date(`${f}T12:00:00-05:00`).toLocaleDateString('es-CO', { ...opciones, timeZone: ZONA })

export const esFecha = (f) => typeof f === 'string' && /^\d{4}-\d{2}-\d{2}$/.test(f) && !Number.isNaN(Date.parse(f))

/** Suma días a una fecha "YYYY-MM-DD". */
export function sumarDias(f, n) {
  const d = new Date(`${f}T12:00:00Z`); d.setUTCDate(d.getUTCDate() + n)
  return d.toISOString().slice(0, 10)
}

// ------------------------------------------------------------------ pintas planeadas
/** Guarda (o actualiza) una pinta para una fecha. */
export async function planearPinta(supabase, usuarioId, { fecha, outfitId, momento = null, eventoId = null }) {
  const { error } = await supabase.from('pintas_planeadas').upsert(
    { usuario_id: usuarioId, fecha, outfit_id: outfitId, momento: momento?.slice(0, 140) || null, evento_id: eventoId?.slice(0, 300) || null },
    { onConflict: 'usuario_id,fecha,outfit_id' },
  )
  if (error) throw error
}

// ------------------------------------------------------------------ Google Calendar
const ALCANCES = [
  'https://www.googleapis.com/auth/calendar.events.readonly',
  'https://www.googleapis.com/auth/calendar.calendarlist.readonly',
]
const API = 'https://www.googleapis.com/calendar/v3'

// Cada persona de la app conecta SU cuenta de Google. Todo lo guardado en el navegador lleva su id,
// así si otra persona entra en el mismo navegador no ve la conexión ni los eventos de la anterior.
let cuenta = { id: 'anonimo', correo: '' }
/** Llamar al abrir la página, con la sesión de Supabase. */
export function usarCuentaGoogleDe(usuario) { cuenta = { id: usuario.id, correo: usuario.email ?? '' } }
const claveToken = () => `armario-google-token:${cuenta.id}`       // sessionStorage: { token, vence }
const claveEventos = () => `armario-google-eventos:${cuenta.id}`   // sessionStorage: { [desde|hasta]: { guardado, eventos } }
const claveConectado = () => `armario-google:${cuenta.id}`         // localStorage: '1' si ya dio permiso alguna vez

export const googleConfigurado = () => !!GOOGLE_CLIENT_ID
export const googleConectado = () => googleConfigurado() && localStorage.getItem(claveConectado()) === '1'

/** Al cerrar sesión: borra el token y los eventos de esta pestaña (el permiso en Google sigue hasta "Desconectar"). */
export function olvidarGoogleEnEsteNavegador() {
  for (const almacen of [sessionStorage, localStorage]) {
    for (const k of Object.keys(almacen)) if (k.startsWith('armario-google')) almacen.removeItem(k)
  }
}

export class SinPermisoGoogle extends Error {
  constructor(m = 'Conecta tu Google Calendar para ver tus eventos.') { super(m) }
}

let gis = null
/** Carga el script de Google. Llámalo al abrir la página: así el clic de "Conectar" abre la ventana sin bloqueo. */
export function precargarGoogle() {
  if (!googleConfigurado()) return Promise.resolve(false)
  gis ??= new Promise((ok, mal) => {
    if (window.google?.accounts?.oauth2) return ok(true)
    const s = document.createElement('script')
    s.src = 'https://accounts.google.com/gsi/client'; s.async = true
    s.onload = () => ok(true)
    s.onerror = () => { gis = null; mal(new Error('No pude cargar el inicio de sesión de Google. Revisa tu conexión.')) }
    document.head.append(s)
  })
  return gis
}

function tokenGuardado() {
  try {
    const t = JSON.parse(sessionStorage.getItem(claveToken()) ?? 'null')
    return t && t.vence > Date.now() + 60_000 ? t.token : null
  } catch { return null }
}
export const tieneTokenGoogle = () => !!tokenGuardado()

/** Pide permiso (ventana de Google). Debe llamarse desde un clic. */
export async function conectarGoogle() {
  await precargarGoogle()
  return new Promise((ok, mal) => {
    const cliente = window.google.accounts.oauth2.initTokenClient({
      client_id: GOOGLE_CLIENT_ID,
      scope: ALCANCES.join(' '),
      prompt: googleConectado() ? '' : 'consent',
      ...(cuenta.correo ? { login_hint: cuenta.correo } : {}), // sugiere su correo; puede elegir otra cuenta de Google
      callback: (r) => {
        if (r.error) return mal(new Error('Google no dio el permiso.'))
        if (!window.google.accounts.oauth2.hasGrantedAllScopes(r, ...ALCANCES)) {
          return mal(new Error('Para ver tu calendario, marca las casillas de permiso de Google Calendar.'))
        }
        sessionStorage.setItem(claveToken(), JSON.stringify({ token: r.access_token, vence: Date.now() + Number(r.expires_in) * 1000 }))
        localStorage.setItem(claveConectado(), '1')
        sessionStorage.removeItem(claveEventos())
        ok(true)
      },
      error_callback: (e) => mal(new Error(e?.type === 'popup_closed' ? 'Cerraste la ventana de Google.'
        : e?.type === 'popup_failed_to_open' ? 'El navegador bloqueó la ventana de Google. Permite ventanas emergentes e intenta de nuevo.'
          : 'No se pudo conectar con Google.')),
    })
    cliente.requestAccessToken()
  })
}

/** Quita el permiso en Google y borra todo lo guardado en este navegador. */
export async function desconectarGoogle() {
  const token = tokenGuardado()
  sessionStorage.removeItem(claveToken()); sessionStorage.removeItem(claveEventos()); localStorage.removeItem(claveConectado())
  if (token) {
    await precargarGoogle().catch(() => {})
    await new Promise((ok) => (window.google?.accounts?.oauth2 ? window.google.accounts.oauth2.revoke(token, ok) : ok()))
  }
}

async function pedirGoogle(ruta, token) {
  const r = await fetch(`${API}${ruta}`, { headers: { Authorization: `Bearer ${token}` } })
  if (r.status === 401) { sessionStorage.removeItem(claveToken()); throw new SinPermisoGoogle('Tu conexión con Google venció. Vuelve a cargar tus eventos.') }
  if (r.status === 403) throw new SinPermisoGoogle('Google no permite leer tu calendario. Vuelve a conectarlo y acepta los permisos.')
  if (!r.ok) throw new Error(`Google Calendar respondió ${r.status}.`)
  return r.json()
}

/**
 * Eventos entre dos fechas (incluidas), de los calendarios que tienes visibles en Google.
 * Devuelve [{ id, titulo, fecha, hora, todoElDia, inicio, calendario, color, lugar }] ordenados.
 * Lanza SinPermisoGoogle si no hay token válido (hay que llamar conectarGoogle desde un clic).
 */
export async function eventosGoogle(desde, hasta) {
  const token = tokenGuardado()
  if (!token) throw new SinPermisoGoogle()
  const clave = `${desde}|${hasta}`
  const cache = JSON.parse(sessionStorage.getItem(claveEventos()) ?? '{}')
  if (cache[clave] && Date.now() - cache[clave].guardado < 5 * 60_000) return cache[clave].eventos

  const lista = await pedirGoogle('/users/me/calendarList?minAccessRole=reader&fields=items(id,summary,selected,primary,backgroundColor)', token)
  const calendarios = (lista.items ?? []).filter((c) => c.selected || c.primary).slice(0, 15)
  const q = new URLSearchParams({
    timeMin: `${desde}T00:00:00-05:00`, timeMax: `${sumarDias(hasta, 1)}T00:00:00-05:00`, timeZone: ZONA,
    singleEvents: 'true', orderBy: 'startTime', maxResults: '250',
    fields: 'items(id,summary,start,end,location,status,eventType)',
  })
  const porCalendario = await Promise.all(calendarios.map((c) =>
    pedirGoogle(`/calendars/${encodeURIComponent(c.id)}/events?${q}`, token)
      .then((r) => (r.items ?? []).map((e) => ({ e, c })))
      .catch((err) => { if (err instanceof SinPermisoGoogle) throw err; return [] }), // un calendario que falla no tumba los demás
  ))

  const eventos = []
  for (const { e, c } of porCalendario.flat()) {
    if (e.status === 'cancelled' || e.eventType === 'workingLocation' || e.eventType === 'outOfOffice') continue
    const base = { id: `${c.id}:${e.id}`.slice(0, 300), titulo: (e.summary || '(sin título)').slice(0, 120), calendario: c.summary, color: c.backgroundColor, lugar: e.location ?? '' }
    if (e.start?.date) { // todo el día (puede durar varios días; end.date es exclusivo)
      for (let f = e.start.date; f < (e.end?.date ?? sumarDias(e.start.date, 1)) && f <= hasta; f = sumarDias(f, 1)) {
        if (f >= desde) eventos.push({ ...base, fecha: f, hora: '', todoElDia: true, inicio: `${f}T00:00` })
      }
    } else if (e.start?.dateTime) {
      const d = new Date(e.start.dateTime)
      const fecha = d.toLocaleDateString('en-CA', { timeZone: ZONA })
      const hora = d.toLocaleTimeString('es-CO', { hour: 'numeric', minute: '2-digit', timeZone: ZONA })
      eventos.push({ ...base, fecha, hora, todoElDia: false, inicio: d.toISOString() })
    }
  }
  eventos.sort((a, b) => a.fecha.localeCompare(b.fecha) || (a.todoElDia ? -1 : b.todoElDia ? 1 : a.inicio.localeCompare(b.inicio)))
  cache[clave] = { guardado: Date.now(), eventos }
  try { sessionStorage.setItem(claveEventos(), JSON.stringify(cache)) } catch { /* sin espacio: no pasa nada */ }
  return eventos
}
