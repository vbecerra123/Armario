import { supabase, $, mensaje, traducir, montarNav, COLORES, URL_MCP, leerPrefs, guardarPrefs, aviso } from './app.js'
import { geocodificar } from './lib/clima.js'
import { olvidarGoogleEnEsteNavegador } from './lib/calendario.js'

montarNav('ajustes')

const ACENTOS = {
  aurora: 'linear-gradient(135deg,#7c3aed,#ec4899,#f97316)',
  coral: 'linear-gradient(135deg,#f43f5e,#fb7185,#f59e0b)',
  oceano: 'linear-gradient(135deg,#2563eb,#06b6d4,#22d3ee)',
  menta: 'linear-gradient(135deg,#059669,#10b981,#a3e635)',
  noche: 'linear-gradient(135deg,#4f46e5,#8b5cf6,#d946ef)',
}

let usuario, perfil
const favoritos = new Set(), evitar = new Set()

const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session.user)

async function iniciar(u) {
  usuario = u
  prepararApariencia()
  prepararCuenta()
  $('#url-mcp').textContent = URL_MCP
  $('#btn-copiar-mcp').addEventListener('click', () => copiar(URL_MCP))
  $('#btn-exportar').addEventListener('click', exportar)
  $('#form-eliminar').addEventListener('submit', eliminarCuenta)

  const { data, error } = await supabase.from('perfiles').select('*').eq('id', u.id).single()
  if (error) return mensaje($('#msg-perfil'), traducir(error.message))
  perfil = data
  pintarPerfil()
  pintarColores()
  cargarResumen()
  comprobarAsistente()
}

// ------------------------------------------------------------------ perfil
function pintarPerfil() {
  const nombre = perfil.apodo || usuario.email.split('@')[0]
  $('#hero-nombre').textContent = nombre
  $('#hero-correo').textContent = `${usuario.email} · ${perfil.ciudad}`
  $('#avatar').textContent = nombre.trim().charAt(0).toUpperCase() || '·'
  const f = $('#form-perfil')
  f.apodo.value = perfil.apodo
  f.ciudad.value = perfil.ciudad
  f.estilo.value = perfil.estilo
}

$('#form-perfil').addEventListener('submit', async (e) => {
  e.preventDefault()
  const f = e.target, msg = $('#msg-perfil'), boton = $('#btn-perfil')
  const cambios = { apodo: f.apodo.value.trim(), estilo: f.estilo.value.trim() }
  boton.disabled = true
  try {
    const ciudad = f.ciudad.value.trim()
    if (ciudad && ciudad !== perfil.ciudad) {
      const g = await geocodificar(ciudad)
      if (!g) throw new Error(`No encontré la ciudad "${ciudad}". Prueba con otro nombre.`)
      Object.assign(cambios, { ciudad: g.nombre, lat: g.lat, lon: g.lon })
    }
    const { data, error } = await supabase.from('perfiles').update(cambios).eq('id', usuario.id).select().single()
    if (error) throw error
    perfil = data
    pintarPerfil()
    mensaje(msg, '')
    aviso('Perfil guardado')
  } catch (err) {
    mensaje(msg, traducir(err.message))
  } finally {
    boton.disabled = false
  }
})

// ------------------------------------------------------------------ colores
function pintarColores() {
  perfil.colores_favoritos.forEach((c) => favoritos.add(c))
  perfil.colores_evitar.forEach((c) => evitar.add(c))
  for (const [caja, conjunto, otro] of [['#chips-favoritos', favoritos, evitar], ['#chips-evitar', evitar, favoritos]]) {
    const nombres = new Set([...Object.keys(COLORES), ...conjunto])
    for (const nombre of nombres) {
      const b = document.createElement('button')
      b.type = 'button'; b.className = 'chip color'; b.dataset.color = nombre
      b.innerHTML = '<i></i><span></span>'
      b.querySelector('i').style.background = COLORES[nombre] ?? 'conic-gradient(red, yellow, lime, aqua, blue, magenta, red)'
      b.querySelector('span').textContent = nombre
      b.setAttribute('aria-pressed', String(conjunto.has(nombre)))
      b.addEventListener('click', () => {
        if (conjunto.has(nombre)) conjunto.delete(nombre)
        else {
          conjunto.add(nombre)
          // un color no puede estar en las dos listas
          if (otro.delete(nombre)) document.querySelector(`${caja === '#chips-favoritos' ? '#chips-evitar' : '#chips-favoritos'} [data-color="${CSS.escape(nombre)}"]`)?.setAttribute('aria-pressed', 'false')
        }
        b.setAttribute('aria-pressed', String(conjunto.has(nombre)))
      })
      $(caja).append(b)
    }
  }
}

$('#btn-colores').addEventListener('click', async () => {
  const boton = $('#btn-colores'); boton.disabled = true
  const { error } = await supabase.from('perfiles')
    .update({ colores_favoritos: [...favoritos], colores_evitar: [...evitar] }).eq('id', usuario.id)
  boton.disabled = false
  if (error) return mensaje($('#msg-colores'), traducir(error.message))
  mensaje($('#msg-colores'), '')
  aviso('Colores guardados')
})

// ------------------------------------------------------------------ apariencia y asistente (en este dispositivo)
function segmentado(sel, clave) {
  const caja = $(sel)
  const marcar = () => caja.querySelectorAll('button').forEach((b) => b.setAttribute('aria-pressed', String(b.dataset.valor === leerPrefs()[clave])))
  caja.querySelectorAll('button').forEach((b) => b.addEventListener('click', () => { guardarPrefs({ [clave]: b.dataset.valor }); marcar() }))
  marcar()
}

function prepararApariencia() {
  segmentado('#seg-tema', 'tema')
  segmentado('#seg-detalle', 'detalle')
  const caja = $('#acentos')
  for (const [nombre, fondo] of Object.entries(ACENTOS)) {
    const b = document.createElement('button')
    b.type = 'button'; b.style.background = fondo; b.title = nombre; b.setAttribute('aria-label', `Color ${nombre}`)
    b.setAttribute('aria-pressed', String(leerPrefs().acento === nombre))
    b.addEventListener('click', () => {
      guardarPrefs({ acento: nombre })
      caja.querySelectorAll('button').forEach((x) => x.setAttribute('aria-pressed', String(x === b)))
    })
    caja.append(b)
  }
}

async function comprobarAsistente() {
  const pill = $('#estado-asistente')
  // Una pregunta vacía no gasta cupo: la función responde antes de llamar al modelo.
  const { error } = await supabase.functions.invoke('asistente', { body: { mensajes: [] } })
  let codigo = null
  try { codigo = (await error?.context?.json?.())?.codigo } catch { /* sin cuerpo */ }
  if (codigo === 'sin_pregunta') { pill.textContent = 'Listo'; pill.classList.remove('apagado') }
  else if (codigo === 'sin_llave') pill.textContent = 'Falta configurar'
  else pill.textContent = 'No disponible'
}

// ------------------------------------------------------------------ cuenta
function prepararCuenta() {
  $('#dato-correo').textContent = usuario.email
  const prov = usuario.app_metadata?.provider ?? 'email'
  $('#dato-proveedor').textContent = prov === 'google' ? 'Google' : 'Correo y contraseña'
  $('#dato-desde').textContent = new Date(usuario.created_at).toLocaleDateString('es-CO', { month: 'long', year: 'numeric' })

  $('#form-clave').addEventListener('submit', async (e) => {
    e.preventDefault()
    const f = e.target, msg = $('#msg-clave')
    if (f.password.value.length < 8) return mensaje(msg, 'La contraseña debe tener al menos 8 caracteres.')
    const { error } = await supabase.auth.updateUser({ password: f.password.value })
    if (error) return mensaje(msg, traducir(error.message))
    f.reset(); mensaje(msg, ''); aviso('Contraseña actualizada')
  })
  $('#btn-salir').addEventListener('click', async () => {
    await supabase.auth.signOut()
    olvidarGoogleEnEsteNavegador() // la próxima persona en este navegador no hereda la conexión con Google
    location.replace('./index.html')
  })
}

// ------------------------------------------------------------------ datos
async function cargarResumen() {
  const contar = (tabla, filtro = (q) => q) => filtro(supabase.from(tabla).select('id', { count: 'exact', head: true })).then((r) => r.count ?? 0)
  const [prendas, usos, favs] = await Promise.all([
    contar('prendas', (q) => q.neq('estado', 'archivada')),
    contar('usos'),
    contar('prendas', (q) => q.eq('favorita', true)),
  ])
  $('#dato-prendas').textContent = prendas
  $('#dato-usos').textContent = usos
  $('#dato-favoritas').textContent = favs
}

async function exportar() {
  const boton = $('#btn-exportar'); boton.disabled = true
  try {
    const leer = (t) => supabase.from(t).select('*').then((r) => { if (r.error) throw r.error; return r.data })
    const [prendas, outfits, outfit_prendas, dias, sugerencias, usos] = await Promise.all(
      ['v_prendas', 'outfits', 'outfit_prendas', 'dias', 'sugerencias', 'usos'].map(leer))
    const datos = { exportado: new Date().toISOString(), perfil, prendas, outfits, outfit_prendas, dias, sugerencias, usos }
    const a = Object.assign(document.createElement('a'), {
      href: URL.createObjectURL(new Blob([JSON.stringify(datos, null, 2)], { type: 'application/json' })),
      download: `armario-${new Date().toISOString().slice(0, 10)}.json`,
    })
    a.click(); URL.revokeObjectURL(a.href)
  } catch (e) {
    aviso(traducir(e.message), 'error')
  } finally {
    boton.disabled = false
  }
}

/** Borra la cuenta con la función eliminar-cuenta (fotos, datos y usuario) y cierra la sesión. */
async function eliminarCuenta(e) {
  e.preventDefault()
  const f = e.target, msg = $('#msg-eliminar'), boton = $('#btn-eliminar-cuenta')
  if (f.confirmar.value.trim() !== 'ELIMINAR') return mensaje(msg, 'Escribe ELIMINAR, en mayúsculas, para confirmar.')
  if (!confirm('¿Seguro? Se borrará todo tu armario para siempre.')) return
  boton.disabled = true; boton.textContent = 'Eliminando…'
  const { error } = await supabase.functions.invoke('eliminar-cuenta', { body: { confirmar: 'ELIMINAR' } })
  if (error) {
    let texto = 'No se pudo eliminar la cuenta. Intenta de nuevo.'
    try { texto = (await error.context?.json?.())?.error ?? texto } catch { /* sin cuerpo */ }
    boton.disabled = false; boton.textContent = 'Eliminar mi cuenta para siempre'
    return mensaje(msg, texto)
  }
  await supabase.auth.signOut({ scope: 'local' }).catch(() => {})
  localStorage.clear(); sessionStorage.clear()
  alert('Tu cuenta y todos tus datos fueron eliminados.')
  location.replace('./index.html')
}

async function copiar(texto) {
  try { await navigator.clipboard.writeText(texto); aviso('Copiado') } catch { aviso('No pude copiar: selecciónalo a mano', 'error') }
}
