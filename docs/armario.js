import { supabase, $, mensaje, traducir, COLORES, montarNav } from './app.js'
import { mejorarLienzo, mejorarConIA } from './lib/mejora.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'

montarNav('armario')

const BUCKET = 'prendas'
const LADO_MAX = 1280 // px del lado más largo al comprimir
const CALIDAD = 0.82
const LADO_IA = 768 // px del lado más largo de la foto que se manda a "Rellenar con IA"

const GRUPOS = [
  ['todo', 'Todo'], ['superior', 'Arriba'], ['inferior', 'Abajo'], ['completo', 'Vestidos y enterizos'],
  ['abrigo', 'Abrigos'], ['calzado', 'Calzado'], ['accesorio', 'Accesorios'], ['pijama', 'Pijamas'], ['deporte', 'Deporte'],
]
const FORMALIDAD = ['', 'Muy casual (casa, deporte)', 'Casual', 'Smart casual', 'Formal (oficina)', 'Gala']
const CALIDEZ = ['', 'Muy fresca', 'Fresca', 'Normal', 'Abriga', 'Muy abrigada']

let usuario, categorias = [], ocasiones = [], prendas = [], urls = {}
let filtro = new URLSearchParams(location.search).get('tipo') ?? 'todo'
let editando = null // prenda en edición o null si es nueva
let fotoNueva = null // Blob comprimido pendiente de subir
let fotoOriginal = null // la foto elegida, comprimida pero sin ajustes (para volver a ella)
let mejorandoIA = false
let analisis = 0 // turno del último "Rellenar con IA" (para ignorar respuestas viejas)
let coloresElegidos = []

const dlg = $('#dlg'), form = $('#form'), msgForm = $('#msg-form')

// ------------------------------------------------------------------ inicio
const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session)

if (!GRUPOS.some(([g]) => g === filtro)) filtro = 'todo'

async function iniciar(session) {
  usuario = session.user
  const [perfil, cats, ocs] = await Promise.all([
    supabase.from('perfiles').select('apodo').eq('id', usuario.id).maybeSingle(),
    supabase.from('categorias').select('id, nombre, grupo').order('orden'),
    supabase.from('ocasiones').select('id, nombre').order('orden'),
  ])
  if (cats.error) return mensaje($('#msg-lista'), `No se pudo cargar el catálogo: ${cats.error.message}`)
  categorias = cats.data; ocasiones = ocs.data ?? []
  $('#sub').textContent = `Hola, ${perfil.data?.apodo || usuario.email}`
  pintarFiltros(); prepararFormulario()
  await cargarPrendas()
}

// ------------------------------------------------------------------ lista
async function cargarPrendas() {
  const { data, error } = await supabase.from('v_prendas')
    .select('id, nombre, categoria_id, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, favorita, estado, notas, foto_path, ocasiones, veces_usada')
    .neq('estado', 'archivada').order('grupo').order('nombre')
  if (error) return mensaje($('#msg-lista'), `No se pudieron cargar tus prendas: ${error.message}`)
  prendas = data
  const rutas = prendas.map((p) => p.foto_path).filter(Boolean)
  urls = {}
  if (rutas.length) {
    const { data: firmadas } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const f of firmadas ?? []) if (f.signedUrl) urls[f.path] = f.signedUrl
  }
  pintarGrilla()
}

function pintarFiltros() {
  const nav = $('#filtros')
  for (const [g, nombre] of GRUPOS) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'chip'; b.textContent = nombre; b.dataset.grupo = g
    b.setAttribute('aria-pressed', String(g === filtro))
    b.addEventListener('click', () => {
      filtro = g
      const url = new URL(location.href)
      if (g === 'todo') url.searchParams.delete('tipo'); else url.searchParams.set('tipo', g)
      history.replaceState(null, '', url)
      nav.querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(c.dataset.grupo === g)))
      pintarGrilla()
    })
    nav.append(b)
  }
}

function pintarGrilla() {
  const grilla = $('#grilla')
  const lista = prendas.filter((p) => filtro === 'todo' || p.grupo === filtro)
  $('#sub').textContent = $('#sub').textContent.split(' · ')[0] + ` · ${prendas.length} prenda${prendas.length === 1 ? '' : 's'}`
  grilla.replaceChildren()
  if (!lista.length) {
    const vacio = document.createElement('p')
    vacio.className = 'vacio'
    vacio.textContent = prendas.length ? 'No hay prendas de este tipo.' : 'Tu armario está vacío. Empieza con "+ Agregar prenda".'
    grilla.append(vacio)
    return
  }
  for (const p of lista) {
    const card = document.createElement('button')
    card.type = 'button'; card.className = 'tarjeta-prenda'
    card.setAttribute('aria-label', `Editar ${p.nombre}`)
    const marco = document.createElement('div')
    marco.className = 'marco'
    if (p.foto_path && urls[p.foto_path]) {
      const img = document.createElement('img')
      img.src = urls[p.foto_path]; img.alt = p.nombre; img.loading = 'lazy'
      marco.append(img)
    } else {
      marco.classList.add('sin-imagen')
      marco.style.background = COLORES[p.colores?.[0]] ?? 'var(--fondo)'
      const t = document.createElement('span'); t.textContent = p.categoria; marco.append(t)
    }
    if (p.estado !== 'disponible') {
      const e = document.createElement('span'); e.className = 'etiqueta'
      e.textContent = { lavanderia: 'Lavandería', prestada: 'Prestada' }[p.estado] ?? p.estado
      marco.append(e)
    }
    if (p.favorita) { const f = document.createElement('span'); f.className = 'fav'; f.textContent = '★'; f.title = 'Favorita'; marco.append(f) }
    const nombre = document.createElement('strong'); nombre.textContent = p.nombre
    const meta = document.createElement('span'); meta.className = 'meta'
    meta.textContent = [p.categoria, p.colores?.join(', ')].filter(Boolean).join(' · ')
    card.append(marco, nombre, meta)
    card.addEventListener('click', () => abrir(p))
    grilla.append(card)
  }
}

// ------------------------------------------------------------------ formulario
function prepararFormulario() {
  const sel = form.categoria
  sel.append(new Option('Elige…', ''))
  for (const [g, nombre] of GRUPOS.slice(1)) {
    const og = document.createElement('optgroup'); og.label = nombre
    for (const c of categorias.filter((c) => c.grupo === g)) og.append(new Option(c.nombre, c.id))
    sel.append(og)
  }

  const cajaColores = $('#chips-colores')
  for (const [nombre, hex] of Object.entries(COLORES)) cajaColores.append(chipColor(nombre, hex))
  form.otro_color.addEventListener('keydown', (e) => {
    if (e.key !== 'Enter') return
    e.preventDefault()
    const c = form.otro_color.value.trim().toLowerCase()
    if (c && !coloresElegidos.includes(c)) { coloresElegidos.push(c); if (!COLORES[c]) cajaColores.append(chipColor(c, null)) }
    form.otro_color.value = ''; marcarColores()
  })

  const cajaOcasiones = $('#chips-ocasiones')
  for (const o of ocasiones) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'chip'; b.textContent = o.nombre; b.dataset.id = o.id
    b.setAttribute('aria-pressed', 'false')
    b.addEventListener('click', () => b.setAttribute('aria-pressed', String(b.getAttribute('aria-pressed') !== 'true')))
    cajaOcasiones.append(b)
  }

  const textos = () => {
    $('#txt-formalidad').textContent = FORMALIDAD[form.formalidad.value]
    $('#txt-calidez').textContent = CALIDEZ[form.calidez.value]
  }
  form.formalidad.addEventListener('input', textos); form.calidez.addEventListener('input', textos)
  form.addEventListener('input', () => mensaje(msgForm, ''))

  for (const input of [$('#in-camara'), $('#in-galeria')]) input.addEventListener('change', () => elegirFoto(input))
  $('#btn-ia').addEventListener('click', mejorarIA)
  $('#btn-rellenar').addEventListener('click', () => rellenarConIA())
  $('#btn-original').addEventListener('click', () => { fotoNueva = fotoOriginal; mostrarFoto(vistaActual()) })
  $('#btn-agregar').addEventListener('click', () => abrir(null))
  $('#btn-cancelar').addEventListener('click', () => dlg.close())
  $('#btn-eliminar').addEventListener('click', eliminar)
  form.addEventListener('submit', guardar)
}

function chipColor(nombre, hex) {
  const b = document.createElement('button')
  b.type = 'button'; b.className = 'chip color'; b.dataset.color = nombre
  b.setAttribute('aria-pressed', 'false')
  if (hex) { const m = document.createElement('i'); m.style.background = hex; b.append(m) }
  b.append(nombre)
  b.addEventListener('click', () => {
    coloresElegidos = coloresElegidos.includes(nombre) ? coloresElegidos.filter((c) => c !== nombre) : [...coloresElegidos, nombre]
    marcarColores()
  })
  return b
}

function marcarColores() {
  $('#chips-colores').querySelectorAll('.chip').forEach((c) => {
    const i = coloresElegidos.indexOf(c.dataset.color)
    c.setAttribute('aria-pressed', String(i >= 0))
    c.dataset.orden = i === 0 ? 'principal' : ''
  })
  mensaje(msgForm, '')
}

function abrir(p) {
  editando = p; fotoNueva = null; fotoOriginal = null; analisis++
  $('#estado-ia').textContent = ''
  form.reset(); mensaje(msgForm, '')
  $('#dlg-titulo').textContent = p ? 'Editar prenda' : 'Agregar prenda'
  form.querySelectorAll('.solo-editar').forEach((el) => (el.hidden = !p))
  form.nombre.value = p?.nombre ?? ''
  form.categoria.value = p?.categoria_id ?? ''
  form.estampado.value = p?.estampado ?? 'liso'
  form.formalidad.value = p?.formalidad ?? 2
  form.calidez.value = p?.calidez ?? 3
  form.apta_lluvia.checked = !!p?.apta_lluvia
  form.favorita.checked = !!p?.favorita
  form.estado.value = p?.estado ?? 'disponible'
  form.notas.value = p?.notas ?? ''
  coloresElegidos = [...(p?.colores ?? [])]
  for (const c of coloresElegidos) if (!COLORES[c] && !$(`#chips-colores [data-color="${CSS.escape(c)}"]`)) $('#chips-colores').append(chipColor(c, null))
  marcarColores()
  const elegidas = new Set(p?.ocasiones ?? [])
  $('#chips-ocasiones').querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(elegidas.has(c.textContent))))
  form.formalidad.dispatchEvent(new Event('input'))
  mostrarFoto(p?.foto_path ? urls[p.foto_path] : null)
  dlg.showModal()
}

function vistaActual() {
  if (fotoNueva) return URL.createObjectURL(fotoNueva)
  return editando?.foto_path ? urls[editando.foto_path] : null
}

function mostrarFoto(src) {
  $('#vista-foto').hidden = !src; $('#sin-foto').hidden = !!src
  if (src) $('#vista-foto').src = src
  $('#acciones-foto').hidden = !src; $('#btn-rellenar').hidden = !src
  $('#btn-original').hidden = !fotoNueva || fotoNueva === fotoOriginal
}

async function elegirFoto(input) {
  const archivo = input.files?.[0]
  input.value = ''
  if (!archivo) return
  try {
    const lienzo = await reducir(archivo)
    fotoOriginal = await aJpeg(lienzo)
    mejorarLienzo(lienzo) // ajuste automático de luz y color (gratis, en el navegador)
    fotoNueva = await aJpeg(lienzo)
    mostrarFoto(URL.createObjectURL(fotoNueva))
    mensaje(msgForm, '')
    if (!editando) rellenarConIA() // prenda nueva: sugerir los datos de una vez
  } catch (_) {
    fotoNueva = null; fotoOriginal = null
    mensaje(msgForm, 'No pude leer esa imagen. Usa una foto JPG o PNG, o tómala con "Tomar foto".')
  }
}

async function mejorarIA() {
  if (mejorandoIA) return
  const boton = $('#btn-ia'), guardarBtn = $('#btn-guardar')
  try {
    // mejor partir de la foto sin ajustes; si no hay nueva, de la que ya está guardada
    let fuente = fotoOriginal ?? fotoNueva
    if (!fuente && editando?.foto_path) fuente = await (await fetch(urls[editando.foto_path])).blob()
    if (!fuente) return
    mejorandoIA = true; boton.disabled = true; guardarBtn.disabled = true
    boton.textContent = 'Mejorando…'
    $('#estado-foto').textContent = 'Quitando el fondo… puede tardar unos 15 segundos.'
    mensaje(msgForm, '')
    const { data: { session } } = await supabase.auth.getSession()
    if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
    const resultado = await mejorarConIA(fuente, session.access_token)
    const img = new Image(); img.src = resultado; await img.decode()
    fotoNueva = await aJpeg(await reducir(img))
    mostrarFoto(URL.createObjectURL(fotoNueva))
  } catch (err) {
    mensaje(msgForm, err.message)
  } finally {
    mejorandoIA = false; boton.disabled = false; guardarBtn.disabled = false
    boton.textContent = '✨ Mejorar con IA'
    $('#estado-foto').textContent = ''
  }
}

/** "Rellenar con IA": manda la foto a analizar-prenda y precarga el formulario. No guarda nada. */
async function rellenarConIA() {
  const turno = ++analisis
  const estado = $('#estado-ia'), boton = $('#btn-rellenar')
  try {
    let fuente = fotoOriginal ?? fotoNueva
    if (!fuente && editando?.foto_path) fuente = await (await fetch(urls[editando.foto_path])).blob()
    if (!fuente) return
    boton.disabled = true
    estado.className = 'ayuda'; estado.textContent = 'Mirando la prenda…'
    const imagen = await aDataUrl(await aJpeg(await reducir(fuente, LADO_IA)))
    const { data: { session } } = await supabase.auth.getSession()
    if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
    const r = await fetch(`${SUPABASE_URL}/functions/v1/analizar-prenda`, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
      body: JSON.stringify({ imagen_base64: imagen }),
      signal: AbortSignal.timeout(130_000),
    }).catch(() => { throw new Error('No pude conectarme con la IA. Llena los datos a mano.') })
    const cuerpo = await r.json().catch(() => null)
    if (turno !== analisis || !dlg.open) return // se cerró el formulario o se eligió otra foto
    if (!r.ok || !cuerpo?.sugerencia) throw new Error(cuerpo?.error || 'La IA no pudo analizar la foto. Llena los datos a mano.')
    aplicarSugerencia(cuerpo.sugerencia)
    estado.className = 'ayuda ia-ok'
    estado.textContent = `✨ Sugerido por IA${cuerpo.sugerencia.confianza < 0.6 ? ' (no está muy segura)' : ''}: revisa antes de guardar.`
  } catch (err) {
    if (turno !== analisis) return
    estado.className = 'ayuda'; estado.textContent = err.message
  } finally {
    if (turno === analisis) boton.disabled = false
  }
}

function aplicarSugerencia(s) {
  if (!form.nombre.value.trim()) form.nombre.value = s.nombre_sugerido
  form.categoria.value = s.categoria_id
  coloresElegidos = [...s.colores]
  for (const c of coloresElegidos) if (!COLORES[c] && !$(`#chips-colores [data-color="${CSS.escape(c)}"]`)) $('#chips-colores').append(chipColor(c, null))
  marcarColores()
  if ([...form.estampado.options].some((o) => o.value === s.estampado)) form.estampado.value = s.estampado
  form.formalidad.value = s.formalidad; form.calidez.value = s.calidez
  form.formalidad.dispatchEvent(new Event('input'))
  form.apta_lluvia.checked = s.apta_lluvia
  const ids = new Set(s.ocasiones.map((o) => String(o.id)))
  $('#chips-ocasiones').querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(ids.has(c.dataset.id))))
}

function aDataUrl(blob) {
  return new Promise((ok, falla) => {
    const lector = new FileReader()
    lector.onload = () => ok(String(lector.result)); lector.onerror = falla
    lector.readAsDataURL(blob)
  })
}

/** Dibuja la foto en un lienzo de máx. `ladoMax` px por lado. Respeta la orientación del celular. */
async function reducir(archivo, ladoMax = LADO_MAX) {
  let fuente = archivo instanceof HTMLImageElement ? archivo : null
  if (!fuente) try {
    fuente = await createImageBitmap(archivo, { imageOrientation: 'from-image' })
  } catch (_) {
    fuente = await new Promise((ok, falla) => {
      const img = new Image()
      img.onload = () => ok(img); img.onerror = falla
      img.src = URL.createObjectURL(archivo)
    })
  }
  const escala = Math.min(1, ladoMax / Math.max(fuente.width, fuente.height))
  const lienzo = document.createElement('canvas')
  lienzo.width = Math.round(fuente.width * escala); lienzo.height = Math.round(fuente.height * escala)
  lienzo.getContext('2d', { willReadFrequently: true }).drawImage(fuente, 0, 0, lienzo.width, lienzo.height)
  return lienzo
}

/** JPEG (≈150–300 KB). */
function aJpeg(lienzo) {
  return new Promise((ok, falla) => lienzo.toBlob((b) => (b ? ok(b) : falla(new Error('vacío'))), 'image/jpeg', CALIDAD))
}

async function guardar(e) {
  e.preventDefault()
  if (mejorandoIA) return mensaje(msgForm, 'Espera a que termine de mejorar la foto.')
  const nombre = form.nombre.value.trim()
  if (!nombre) return mensaje(msgForm, 'Ponle un nombre a la prenda.')
  if (!form.categoria.value) return mensaje(msgForm, 'Elige el tipo de prenda.')
  if (!coloresElegidos.length) return mensaje(msgForm, 'Marca al menos un color.')

  const boton = $('#btn-guardar'); boton.disabled = true; boton.textContent = 'Guardando…'
  const id = editando?.id ?? crypto.randomUUID()
  let rutaNueva = null
  try {
    if (fotoNueva) {
      rutaNueva = `${usuario.id}/${id}-${Date.now()}.jpg`
      const { error } = await supabase.storage.from(BUCKET).upload(rutaNueva, fotoNueva, { contentType: 'image/jpeg' })
      if (error) throw new Error(`No se pudo subir la foto: ${error.message}`)
    }
    const datos = {
      nombre, categoria_id: Number(form.categoria.value), colores: coloresElegidos,
      estampado: form.estampado.value, formalidad: Number(form.formalidad.value), calidez: Number(form.calidez.value),
      apta_lluvia: form.apta_lluvia.checked, favorita: form.favorita.checked, notas: form.notas.value.trim() || null,
      ...(rutaNueva ? { foto_path: rutaNueva } : {}),
      ...(editando ? { estado: form.estado.value } : {}),
    }
    const { error } = editando
      ? await supabase.from('prendas').update(datos).eq('id', id)
      : await supabase.from('prendas').insert({ id, ...datos })
    if (error) throw error

    const ocIds = [...$('#chips-ocasiones').querySelectorAll('.chip[aria-pressed="true"]')].map((c) => Number(c.dataset.id))
    if (editando) await supabase.from('prenda_ocasiones').delete().eq('prenda_id', id)
    if (ocIds.length) {
      const { error: eo } = await supabase.from('prenda_ocasiones').insert(ocIds.map((ocasion_id) => ({ prenda_id: id, ocasion_id })))
      if (eo) throw eo
    }
    // la foto anterior ya no se usa
    if (rutaNueva && editando?.foto_path) await supabase.storage.from(BUCKET).remove([editando.foto_path])

    dlg.close()
    await cargarPrendas()
  } catch (err) {
    if (rutaNueva && !editando) await supabase.storage.from(BUCKET).remove([rutaNueva])
    mensaje(msgForm, traducir(err.message))
  } finally {
    boton.disabled = false; boton.textContent = 'Guardar'
  }
}

async function eliminar() {
  if (!editando) return
  if (!confirm(`¿Eliminar "${editando.nombre}" de tu armario? Esto no se puede deshacer.\n\nSi solo ya no la usas, mejor cambia su estado a "Archivada".`)) return
  const { error } = await supabase.from('prendas').delete().eq('id', editando.id)
  if (error) return mensaje(msgForm, traducir(error.message))
  if (editando.foto_path) await supabase.storage.from(BUCKET).remove([editando.foto_path])
  dlg.close()
  await cargarPrendas()
}
