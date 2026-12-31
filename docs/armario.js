import { supabase, $, mensaje, traducir, COLORES, montarNav, aviso, hoyBogota } from './app.js'
import { mejorarFoto, modeloDescargado, cancelarMejora } from './lib/mejorar-foto.js'
import { SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY } from './config.js'
import { limpiarPrecio, leerPrecio, textoCostoPorUso, validarFechaCompra, textoColores, normalizarColores, avisoColor } from './lib/reglas.js'
import { elegirPrendas, cambiarEstado } from './lib/lavanderia.js'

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
let fotoNueva = null // Blob que se sube al guardar (null = no cambiar la foto)
let fotoOriginal = null // la foto elegida (o la guardada, si se mejora una existente), sin ajustes
let fotoMejorada = null // resultado de mejorarFoto
let origenGuardado = false // fotoOriginal es la foto que ya estaba guardada
let usar = 'mejorada' // qué versión se guarda: 'mejorada' | 'original'
let procesando = 0 // turno de la mejora en curso (0 = ninguna); para ignorar resultados viejos
let urlsVista = [] // object URLs que hay que liberar
const PREFS_FOTO = 'armario-foto'
const prefsFoto = { auto: true, liviano: false, ...JSON.parse(localStorage.getItem(PREFS_FOTO) || '{}') }
let planchado = 0 // turno del último "Planchar con IA"
let analisis = 0 // turno del último "Rellenar con IA" (para ignorar respuestas viejas)
let coloresElegidos = []
let coloresIA = [] // los colores que vio la IA, escritos (para comparar con los marcados)
const FILTRO_LAVANDERIA = 'lavanderia'
/** "La compré: agregarla" (¿Me lo compro?): foto y datos para abrir Agregar prenda ya lleno. */
const BORRADOR = 'armario.borrador'

const dlg = $('#dlg'), form = $('#form'), msgForm = $('#msg-form')

// ------------------------------------------------------------------ inicio
const { data: { session } } = await supabase.auth.getSession()
if (!session) location.replace('./index.html')
else iniciar(session)

if (!GRUPOS.some(([g]) => g === filtro) && filtro !== FILTRO_LAVANDERIA) filtro = 'todo'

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
  prepararFormulario()
  $('#btn-ya-lave').addEventListener('click', yaLaveTodo)
  await cargarPrendas()
  abrirBorrador()
}

// ------------------------------------------------------------------ lista
async function cargarPrendas() {
  const { data, error } = await supabase.from('v_prendas')
    .select('id, nombre, categoria_id, categoria, grupo, colores, estampado, formalidad, calidez, apta_lluvia, favorita, estado, notas, foto_path, ocasiones, veces_usada, precio, fecha_compra, ultimo_uso, estado_desde')
    .neq('estado', 'archivada').order('grupo').order('nombre')
  if (error) return mensaje($('#msg-lista'), `No se pudieron cargar tus prendas: ${error.message}`)
  prendas = data
  const rutas = prendas.map((p) => p.foto_path).filter(Boolean)
  urls = {}
  if (rutas.length) {
    const { data: firmadas } = await supabase.storage.from(BUCKET).createSignedUrls(rutas, 3600)
    for (const f of firmadas ?? []) if (f.signedUrl) urls[f.path] = f.signedUrl
  }
  // Fase 14: el filtro "En lavandería (n)" solo aparece si hay algo ahí
  if (filtro === FILTRO_LAVANDERIA && !enLavanderia().length) filtro = 'todo'
  pintarFiltros()
  pintarGrilla()
}

const enLavanderia = () => prendas.filter((p) => p.estado === 'lavanderia')

function pintarFiltros() {
  const nav = $('#filtros')
  nav.replaceChildren()
  const n = enLavanderia().length
  const opciones = n ? [...GRUPOS, [FILTRO_LAVANDERIA, `En lavandería (${n})`]] : GRUPOS
  for (const [g, nombre] of opciones) {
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
  const lista = filtro === FILTRO_LAVANDERIA ? enLavanderia() : prendas.filter((p) => filtro === 'todo' || p.grupo === filtro)
  $('#barra-lavanderia').hidden = !(filtro === FILTRO_LAVANDERIA && enLavanderia().length)
  $('#sub').textContent = $('#sub').textContent.split(' · ')[0] + ` · ${prendas.length} prenda${prendas.length === 1 ? '' : 's'}`
  grilla.replaceChildren()
  if (!lista.length) {
    if (prendas.length) {
      const vacio = document.createElement('p')
      vacio.className = 'vacio'
      vacio.textContent = 'No hay prendas de este tipo.'
      grilla.append(vacio)
    } else {
      // Bienvenida, como en la app
      const t = document.createElement('section')
      t.className = 'tarjeta vacio-bienvenida'
      t.innerHTML = '<h2>Tu armario empieza aquí</h2><p>Guarda algunas prendas y te ayudamos a combinarlas para tus planes.</p>' +
        '<p class="destacado">Toca “Agregar prenda” cuando quieras empezar.</p>'
      grilla.append(t)
    }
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
      // el nombre del color escrito, no solo el fondo: sirve también con daltonismo
      const t = document.createElement('span'); t.textContent = [p.categoria, p.colores?.[0]].filter(Boolean).join(' · '); marco.append(t)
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
/** Llena el selector de tipo de prenda, agrupado como los optgroup de siempre (incluye las categorías propias). */
function pintarCategorias() {
  const sel = form.categoria, valor = sel.value
  sel.replaceChildren(new Option('Elige…', ''))
  for (const [g, nombre] of GRUPOS.slice(1)) {
    const delGrupo = categorias.filter((c) => c.grupo === g)
    if (!delGrupo.length) continue
    const og = document.createElement('optgroup'); og.label = nombre
    for (const c of delGrupo) og.append(new Option(c.nombre, c.id))
    sel.append(og)
  }
  sel.value = valor
}

// ------------------------------------------------------------------ categorías propias
const claveCategoria = (t) => t.toLowerCase().normalize('NFD').replace(/\p{M}+/gu, '').replace(/\s+/g, ' ').trim()
let grupoNuevo = ''

function prepararCategorias() {
  const dlg = $('#dlg-categoria'), caja = $('#categoria-grupos'), msg = $('#msg-categoria')
  for (const [g, nombre] of GRUPOS.slice(1)) {
    const b = document.createElement('button')
    b.type = 'button'; b.className = 'chip'; b.textContent = nombre; b.setAttribute('aria-pressed', 'false')
    b.addEventListener('click', () => {
      grupoNuevo = g
      caja.querySelectorAll('.chip').forEach((x) => x.setAttribute('aria-pressed', String(x === b)))
      mensaje(msg, '')
    })
    caja.append(b)
  }
  $('#btn-crear-categoria').addEventListener('click', () => {
    $('#categoria-nombre').value = ''; grupoNuevo = ''
    caja.querySelectorAll('.chip').forEach((x) => x.setAttribute('aria-pressed', 'false'))
    mensaje(msg, '')
    dlg.showModal()
  })
  $('#categoria-cancelar').addEventListener('click', () => dlg.close())
  $('#categoria-crear').addEventListener('click', async () => {
    const nombre = $('#categoria-nombre').value.trim().replace(/\s+/g, ' ')
    if (!nombre) return mensaje(msg, 'Escribe un nombre para la categoría.')
    if (nombre.length > 40) return mensaje(msg, 'El nombre no puede superar 40 caracteres.')
    if (!grupoNuevo) return mensaje(msg, 'Elige un grupo válido para la categoría.')
    if (categorias.some((c) => claveCategoria(c.nombre) === claveCategoria(nombre))) return mensaje(msg, 'Ya existe una categoría con ese nombre.')
    const boton = $('#categoria-crear'); boton.disabled = true; boton.textContent = 'Creando…'
    const { data, error } = await supabase.from('categorias')
      .insert({ nombre, grupo: grupoNuevo, orden: 1000, usuario_id: usuario.id })
      .select('id, nombre, grupo').single()
    boton.disabled = false; boton.textContent = 'Crear'
    if (error) return mensaje(msg, `No se pudo crear la categoría: ${traducir(error.message)}`)
    categorias.push(data)
    pintarCategorias()
    form.categoria.value = data.id
    dlg.close()
    aviso('Categoría creada')
  })
}

function prepararFormulario() {
  pintarCategorias()
  prepararCategorias()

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

  for (const input of [$('#in-camara'), $('#in-galeria')]) {
    // antes de abrir la cámara, soltar el modelo: si la pestaña ocupa mucha memoria, Android la cierra y la página vuelve al inicio
    input.addEventListener('click', () => {
      if (!procesando) return
      cancelarMejora(); procesando = 0
      $('#estado-foto').textContent = ''
    })
    input.addEventListener('change', () => elegirFoto(input))
  }
  $('#btn-mejorar').addEventListener('click', () => procesarFoto(true))
  $('#btn-rellenar').addEventListener('click', () => rellenarConIA())
  $('#btn-color-ia').addEventListener('click', () => rellenarConIA(true))
  $('#btn-usar-colores-ia').addEventListener('click', () => {
    if (!coloresIA.length) return
    coloresElegidos = [...coloresIA]
    for (const c of coloresElegidos) if (!COLORES[c] && !$(`#chips-colores [data-color="${CSS.escape(c)}"]`)) $('#chips-colores').append(chipColor(c, null))
    marcarColores()
  })
  // Fase 12: compra (precio y fecha), con el costo por uso
  $('#btn-compra').addEventListener('click', () => abrirCompra($('#campos-compra').hidden))
  form.precio.addEventListener('input', () => {
    const limpio = limpiarPrecio(form.precio.value)
    if (form.precio.value !== limpio) form.precio.value = limpio
    textoCosto()
  })
  form.fecha_compra.addEventListener('input', () => { $('#btn-quitar-fecha').hidden = !form.fecha_compra.value })
  $('#btn-quitar-fecha').addEventListener('click', () => { form.fecha_compra.value = ''; $('#btn-quitar-fecha').hidden = true })
  $('#btn-planchar').addEventListener('click', () => plancharConIA())
  $('#op-original').addEventListener('click', () => elegirVersion('original'))
  $('#op-mejorada').addEventListener('click', () => elegirVersion('mejorada'))
  const auto = $('#auto-mejorar'), liviano = $('#btn-liviano')
  auto.checked = prefsFoto.auto
  liviano.setAttribute('aria-pressed', String(prefsFoto.liviano))
  auto.addEventListener('change', () => guardarPrefsFoto({ auto: auto.checked }))
  liviano.addEventListener('click', () => {
    guardarPrefsFoto({ liviano: !prefsFoto.liviano })
    liviano.setAttribute('aria-pressed', String(prefsFoto.liviano))
    $('#estado-foto').textContent = prefsFoto.liviano
      ? 'Modo liviano: descarga ~5 MB, pero recorta peor las prendas claras sobre fondo claro.'
      : 'Modo calidad: descarga ~100 MB la primera vez (mejor con WiFi).'
  })
  $('#btn-agregar').addEventListener('click', () => abrir(null))
  $('#btn-cancelar').addEventListener('click', () => dlg.close())
  dlg.addEventListener('close', () => { cancelarMejora(); procesando = 0; analisis++; planchado++; limpiarVista() })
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
  pintarColoresIA()
}

/** "🎨 La IA ve: …", un aviso si no coincide con el principal marcado y "Marcar estos colores". */
function pintarColoresIA() {
  $('#colores-ia').hidden = !coloresIA.length
  if (!coloresIA.length) return
  $('#colores-ia-texto').textContent = `🎨 La IA ve: ${textoColores(coloresIA)}`
  mensaje($('#colores-ia-aviso'), avisoColor(coloresElegidos, coloresIA) ?? '')
  $('#btn-usar-colores-ia').hidden = coloresElegidos.join('|') === coloresIA.join('|')
}

function abrirCompra(abierta) {
  $('#campos-compra').hidden = !abierta
  $('#btn-compra').setAttribute('aria-expanded', String(abierta))
  $('#btn-compra').textContent = abierta ? 'Compra (opcional) ▴' : 'Compra (opcional) ▾'
}

function textoCosto() {
  $('#txt-costo').textContent = textoCostoPorUso(leerPrecio(form.precio.value), editando?.veces_usada ?? 0) ?? 'Sirve para calcular cuánto te cuesta cada uso.'
}

function abrir(p) {
  editando = p; analisis++
  reiniciarFoto()
  $('#estado-ia').textContent = ''
  $('#btn-rellenar').disabled = false; $('#btn-color-ia').disabled = false; $('#btn-planchar').disabled = false; $('#btn-mejorar').disabled = false; $('#btn-guardar').disabled = false
  coloresIA = []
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
  form.precio.value = p?.precio != null ? String(p.precio) : ''
  form.fecha_compra.value = p?.fecha_compra ?? ''
  form.fecha_compra.max = hoyBogota()
  $('#btn-quitar-fecha').hidden = !p?.fecha_compra
  abrirCompra(!!(p?.precio != null || p?.fecha_compra))
  textoCosto()
  coloresElegidos = [...(p?.colores ?? [])]
  for (const c of coloresElegidos) if (!COLORES[c] && !$(`#chips-colores [data-color="${CSS.escape(c)}"]`)) $('#chips-colores').append(chipColor(c, null))
  marcarColores()
  const elegidas = new Set(p?.ocasiones ?? [])
  $('#chips-ocasiones').querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(elegidas.has(c.textContent))))
  form.formalidad.dispatchEvent(new Event('input'))
  mostrarFoto()
  dlg.showModal()
}

function guardarPrefsFoto(cambios) {
  Object.assign(prefsFoto, cambios)
  localStorage.setItem(PREFS_FOTO, JSON.stringify(prefsFoto))
}

function reiniciarFoto() {
  cancelarMejora(); planchado++
  fotoNueva = null; fotoOriginal = null; fotoMejorada = null; origenGuardado = false; usar = 'mejorada'; procesando = 0
  $('#estado-foto').textContent = ''
}

function limpiarVista() {
  for (const u of urlsVista) URL.revokeObjectURL(u)
  urlsVista = []
}

function urlDe(blob) {
  const u = URL.createObjectURL(blob)
  urlsVista.push(u)
  return u
}

/** Muestra la foto: Antes/Después si hay mejorada; si no, la nueva o la guardada. */
function mostrarFoto() {
  limpiarVista()
  const comparar = !!(fotoOriginal && fotoMejorada)
  const sola = comparar ? null : fotoOriginal ? urlDe(fotoOriginal) : editando?.foto_path ? urls[editando.foto_path] : null
  $('#comparar').hidden = !comparar
  $('#vista-foto').hidden = !sola
  $('#sin-foto').hidden = comparar || !!sola
  if (sola) $('#vista-foto').src = sola
  if (comparar) {
    $('#img-antes').src = urlDe(fotoOriginal)
    $('#img-despues').src = urlDe(fotoMejorada)
    $('#op-original').setAttribute('aria-pressed', String(usar === 'original'))
    $('#op-mejorada').setAttribute('aria-pressed', String(usar === 'mejorada'))
  }
  $('#acciones-foto').hidden = !(comparar || sola)
}

function elegirVersion(version) {
  usar = version
  // si "original" es la foto que ya estaba guardada, no hay nada nuevo que subir
  fotoNueva = usar === 'mejorada' && fotoMejorada ? fotoMejorada : origenGuardado ? null : fotoOriginal
  $('#op-original').setAttribute('aria-pressed', String(usar === 'original'))
  $('#op-mejorada').setAttribute('aria-pressed', String(usar === 'mejorada'))
}

async function elegirFoto(input) {
  const archivo = input.files?.[0]
  input.value = ''
  if (!archivo) return
  try {
    reiniciarFoto()
    coloresIA = []; pintarColoresIA() // eran de la foto anterior
    fotoOriginal = await aJpeg(await reducir(archivo))
    elegirVersion('original')
    mostrarFoto()
    mensaje(msgForm, '')
  } catch (_) {
    reiniciarFoto(); mostrarFoto()
    mensaje(msgForm, 'No pude leer esa imagen. Usa una foto JPG o PNG, o tómala con "Tomar foto". Las fotos HEIC de iPhone no siempre se pueden leer: cámbialas a JPG.')
    return
  }
  if (!editando) rellenarConIA() // prenda nueva: sugerir los datos de una vez
  if (prefsFoto.auto) procesarFoto()
}

const ETAPAS = { fondo: 'Quitando el fondo…', color: 'Conservando el color original…' }

/** Quita el fondo y deja la foto de catálogo (en el navegador). Mientras tanto, Guardar queda deshabilitado. */
async function procesarFoto(conIA = false) {
  if (procesando) return
  const turno = Date.now()
  const estado = $('#estado-foto'), botonMejorar = $('#btn-mejorar'), botonGuardar = $('#btn-guardar')
  try {
    if (!fotoOriginal && editando?.foto_path) {
      fotoOriginal = await (await fetch(urls[editando.foto_path])).blob()
      origenGuardado = true
    }
    if (!fotoOriginal) return
    procesando = turno
    botonMejorar.disabled = true; botonGuardar.disabled = true
    let listo
    if (conIA) {
      estado.textContent = 'Analizando la prenda y completando con cuidado las partes cortadas…'
      fotoMejorada = await generarFotoIA(fotoOriginal, 'mejorar')
      listo = 'Lista. Revisa la prenda y las partes inferidas antes de elegir cuál guardar.'
    } else {
      const modo = prefsFoto.liviano ? 'liviano' : 'auto'
      const wifi = (await modeloDescargado(modo)) ? '' : ' · mejor con WiFi'
      estado.textContent = 'Preparando…'
      const r = await mejorarFoto(fotoOriginal, {
        modo,
        onProgreso: ({ etapa, porcentaje }) => {
          if (procesando !== turno) return
          estado.textContent = etapa === 'descarga'
            ? `Descargando modelo (solo la primera vez)… ${porcentaje} %${wifi}`
            : ETAPAS[etapa] ?? estado.textContent
        },
      })
      fotoMejorada = r.mejorada
      listo = r.aviso ?? `Listo (${(r.ms / 1000).toFixed(1)} s). Elige cuál guardar.`
    }
    if (procesando !== turno) return // se cerró el formulario o se eligió otra foto
    elegirVersion('mejorada')
    mostrarFoto()
    estado.textContent = listo
  } catch (err) {
    if (procesando !== turno || err?.name === 'AbortError') return
    console.error(err)
    estado.textContent = err?.message || 'No pude mejorar la foto. Puedes guardar la original.'
  } finally {
    // si ya empezó otra mejora (otra foto), esa maneja los botones
    if (procesando === turno) procesando = 0
    if (!procesando) { botonMejorar.disabled = false; botonGuardar.disabled = false }
  }
}

/**
 * "Rellenar con IA": manda la foto a analizar-prenda y precarga el formulario. No guarda nada.
 * Con soloColor ("🎨 Que la IA me diga el color") solo dice los colores que ve, sin cambiar lo que marcaste.
 */
async function rellenarConIA(soloColor = false) {
  const turno = ++analisis
  const estado = $('#estado-ia'), botones = [$('#btn-rellenar'), $('#btn-color-ia')]
  try {
    let fuente = fotoOriginal ?? fotoNueva
    if (!fuente && editando?.foto_path) fuente = await (await fetch(urls[editando.foto_path])).blob()
    if (!fuente) return
    botones.forEach((b) => (b.disabled = true))
    estado.className = 'ayuda'; estado.textContent = soloColor ? 'Mirando de qué color es…' : 'Mirando la prenda…'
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
    const s = cuerpo.sugerencia
    coloresIA = normalizarColores(s.colores)
    if (soloColor) {
      estado.className = 'ayuda'; estado.textContent = ''
      pintarColoresIA()
      return
    }
    aplicarSugerencia(s)
    estado.className = 'ayuda ia-ok'
    estado.textContent = textoListo(s)
  } catch (err) {
    if (turno !== analisis) return
    estado.className = 'ayuda'; estado.textContent = err.message
  } finally {
    if (turno === analisis) botones.forEach((b) => (b.disabled = false))
  }
}

const textoListo = (s) => `Datos sugeridos${s.confianza < 0.6 ? ' con baja confianza' : ''}: ${s.categoria} · ${s.colores.join(', ')} · ${s.estampado}. Revísalos abajo antes de guardar.`

/**
 * "La compré: agregarla" desde ¿Me lo compro?: abre Agregar prenda con la foto y los datos ya listos,
 * sin volver a llamar a la IA. El borrador se usa una sola vez.
 */
async function abrirBorrador() {
  let b = null
  try { b = JSON.parse(sessionStorage.getItem(BORRADOR) || 'null') } catch { /* nada */ }
  sessionStorage.removeItem(BORRADOR)
  if (!b?.foto || !b?.sugerencia) {
    // "Ya la compré: agregarla" desde la lista de deseos: abre Agregar prenda vacío
    if (new URLSearchParams(location.search).has('agregar')) {
      const url = new URL(location.href); url.searchParams.delete('agregar'); history.replaceState(null, '', url)
      abrir(null)
    }
    return
  }
  abrir(null)
  try {
    fotoOriginal = await (await fetch(b.foto)).blob()
    elegirVersion('original')
    mostrarFoto()
  } catch { /* sin foto: igual quedan los datos */ }
  aplicarSugerencia(b.sugerencia)
  coloresIA = normalizarColores(b.sugerencia.colores)
  pintarColoresIA()
  $('#estado-ia').className = 'ayuda ia-ok'; $('#estado-ia').textContent = textoListo(b.sugerencia)
  if (fotoOriginal && prefsFoto.auto) procesarFoto()
}

/** "Ya lavé todo": las que marques vuelven a estar disponibles para tus sugerencias. */
async function yaLaveTodo() {
  const lista = enLavanderia()
  if (!lista.length) return
  const ids = await elegirPrendas({
    titulo: 'Ya lavé todo', texto: 'Las que marques vuelven a estar disponibles para tus sugerencias.',
    boton: 'Volver a disponibles', prendas: lista, marcadas: lista.map((p) => p.id),
  })
  if (!ids?.length) return
  const b = $('#btn-ya-lave'); b.disabled = true; b.textContent = 'Actualizando…'
  try {
    await cambiarEstado(ids, 'disponible')
    filtro = 'todo'
    const url = new URL(location.href); url.searchParams.delete('tipo'); history.replaceState(null, '', url)
    mensaje($('#msg-lista'), '')
    await cargarPrendas()
  } catch (e) {
    mensaje($('#msg-lista'), `No pude actualizar tus prendas: ${traducir(e.message)}`)
  } finally {
    b.disabled = false; b.textContent = 'Ya lavé todo'
  }
}

async function generarFotoIA(fuente, modo) {
  const imagen = await aDataUrl(await aJpeg(await reducir(fuente, 1024)))
  const imagen_pequena = await aDataUrl(await aJpeg(await reducir(fuente, 500)))
  const { data: { session } } = await supabase.auth.getSession()
  if (!session) throw new Error('Tu sesión venció. Vuelve a entrar.')
  const r = await fetch(`${SUPABASE_URL}/functions/v1/planchar-prenda`, {
    method: 'POST',
    headers: { 'Content-Type': 'application/json', apikey: SUPABASE_PUBLISHABLE_KEY, Authorization: `Bearer ${session.access_token}` },
    body: JSON.stringify({ modo, imagen, imagen_pequena }),
    signal: AbortSignal.timeout(140_000),
  }).catch(() => { throw new Error('No pude conectarme con la IA. Intenta de nuevo.') })
  const cuerpo = await r.json().catch(() => null)
  if (!r.ok || !cuerpo?.imagen) {
    throw new Error(cuerpo?.error ?? `La IA no pudo ${modo === 'mejorar' ? 'mejorar' : 'planchar'} la foto. Intenta de nuevo.`)
  }
  const mime = cuerpo.mime ?? 'image/png'
  const salida = await (await fetch(`data:${mime};base64,${cuerpo.imagen}`)).blob()
  return aJpeg(await reducir(salida))
}

/**
 * "Planchar con IA" (de pago, lo pide la persona): la función planchar-prenda devuelve la prenda sin arrugas
 * y bien presentada. Queda como la versión "Después"; la original sigue disponible en "Antes".
 */
async function plancharConIA() {
  if (procesando) return mensaje(msgForm, 'Espera a que termine de mejorar la foto.')
  const turno = ++planchado
  const estado = $('#estado-foto'), boton = $('#btn-planchar'), guardarBtn = $('#btn-guardar')
  try {
    if (!fotoOriginal && editando?.foto_path) {
      fotoOriginal = await (await fetch(urls[editando.foto_path])).blob()
      origenGuardado = true
    }
    if (!fotoOriginal) return
    boton.disabled = true; guardarBtn.disabled = true
    estado.textContent = '👔 Planchando la prenda con IA… (puede tardar hasta un minuto)'
    const resultado = await generarFotoIA(fotoOriginal, 'planchar')
    if (turno !== planchado || !dlg.open) return // se cerró el formulario o se eligió otra foto
    fotoMejorada = resultado
    if (turno !== planchado) return
    elegirVersion('mejorada')
    mostrarFoto()
    estado.textContent = '👔 Lista. Revisa el color, las mangas y los detalles antes de elegir cuál guardar.'
  } catch (err) {
    if (turno !== planchado) return
    estado.textContent = err.message
  } finally {
    if (turno === planchado) { boton.disabled = false; if (!procesando) guardarBtn.disabled = false }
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
  if (procesando) return mensaje(msgForm, 'Espera a que termine de mejorar la foto.')
  const nombre = form.nombre.value.trim()
  if (!nombre) return mensaje(msgForm, 'Ponle un nombre a la prenda.')
  if (!form.categoria.value) return mensaje(msgForm, 'Elige el tipo de prenda.')
  if (!coloresElegidos.length) return mensaje(msgForm, 'Marca al menos un color.')
  const errorFecha = validarFechaCompra(form.fecha_compra.value || null, hoyBogota())
  if (errorFecha) return mensaje(msgForm, errorFecha)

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
      precio: leerPrecio(form.precio.value), fecha_compra: form.fecha_compra.value || null,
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
