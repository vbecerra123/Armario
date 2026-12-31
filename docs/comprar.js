// "¿Me lo compro?" (Fase 13), como PantallaMeLoCompro en la app: foto de una prenda en la tienda →
// con cuántas cosas tuyas combina y si ya tienes algo así. La foto queda solo en memoria: no se sube
// salvo que la agregues a tu armario o la guardes en tu lista de deseos.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, llamarFuncion, BUCKET, COLORES } from './app.js'

montarNav('mas')

const LADO_IA = 768
const BORRADOR = 'armario.borrador' // lo lee armario.js para abrir "Agregar prenda" ya lleno
const VEREDICTOS = { buena: '👍 Buena compra', ya_tienes: '✋ Ya tienes algo así' }

let usuario
let foto = null // JPEG reducido (Blob) de la prenda de la tienda: lo que ve la IA y lo que se guarda en deseos
let fotoGrande = null // la misma foto a 1280 px, para agregarla al armario
let fotoUrl = null
let sugerencia = null, evaluacion = null, urls = {}
let turno = 0, guardado = false

if ((usuario = await exigirSesion())) {
  for (const input of [$('#in-camara'), $('#in-galeria')]) input.addEventListener('change', () => elegir(input))
  $('#btn-agregar').addEventListener('click', agregarAlArmario)
  $('#btn-deseo').addEventListener('click', guardarComoDeseo)
  $('#btn-otra').addEventListener('click', otraVez)
}

function paso(texto) {
  $('#paso').hidden = !texto
  $('#paso').textContent = texto ?? ''
  document.querySelectorAll('.boton-archivo input').forEach((i) => (i.disabled = !!texto))
}

async function elegir(input) {
  const archivo = input.files?.[0]
  input.value = ''
  if (!archivo) return
  const yo = ++turno
  otraVez(false)
  mensaje($('#msg'), '')
  try {
    paso('Preparando la foto…')
    foto = await reducir(archivo, LADO_IA)
    fotoGrande = await reducir(archivo, 1280)
    if (fotoUrl) URL.revokeObjectURL(fotoUrl)
    fotoUrl = URL.createObjectURL(foto)
    $('#foto').src = fotoUrl; $('#foto').hidden = false
    paso('Mirando la prenda…')
    const r = await llamarFuncion('analizar-prenda', { imagen_base64: await aDataUrl(foto) }, {
      falla: 'La IA no pudo analizar la foto.', sinRed: 'No pude conectarme con la IA.',
    })
    if (yo !== turno) return
    if (!r.sugerencia) throw new Error('La IA no pudo analizar la foto.')
    sugerencia = r.sugerencia
    paso('Comparando con tu armario…')
    const s = sugerencia
    evaluacion = await llamarFuncion('armar', {
      accion: 'comprar',
      candidata: {
        nombre: s.nombre_sugerido, categoria: s.categoria, colores: s.colores, estampado: s.estampado,
        formalidad: s.formalidad, calidez: s.calidez, apta_lluvia: s.apta_lluvia,
      },
    }, { falla: 'No pude comparar la prenda con tu armario.' })
    if (yo !== turno) return
    urls = await firmar([...(evaluacion.parecidas ?? []).map((p) => p.foto_path), ...(evaluacion.mejores ?? []).flatMap((c) => c.prendas.map((p) => p.foto_path))])
    paso(null)
    pintar()
  } catch (e) {
    if (yo !== turno) return
    paso(null)
    mensaje($('#msg'), e.message || 'No pude revisar la prenda.')
  }
}

function figura(p, esNueva) {
  const f = document.createElement('figure')
  if (esNueva && fotoUrl) f.append(Object.assign(document.createElement('img'), { src: fotoUrl, alt: 'La prenda nueva' }))
  else if (p.foto_path && urls[p.foto_path]) f.append(Object.assign(document.createElement('img'), { src: urls[p.foto_path], alt: p.nombre, loading: 'lazy' }))
  else {
    const s = Object.assign(document.createElement('div'), { className: 'sin-imagen-mini', textContent: [p.categoria, p.colores?.[0]].filter(Boolean).join(' · ') })
    s.style.background = COLORES[p.colores?.[0]] ?? ''
    f.append(s)
  }
  f.append(Object.assign(document.createElement('figcaption'), { textContent: esNueva ? 'La nueva' : p.nombre }))
  return f
}

function pintar() {
  const ev = evaluacion, s = sugerencia
  const v = $('#veredicto')
  v.replaceChildren(
    Object.assign(document.createElement('h2'), { className: 'veredicto', textContent: VEREDICTOS[ev.veredicto] ?? '🤔 Piénsalo' }),
    Object.assign(document.createElement('p'), { className: 'destacado', textContent: `${s.nombre_sugerido || s.categoria} · ${(s.colores ?? []).join(', ')}` }),
  )
  if (ev.posibles > 0) v.append(Object.assign(document.createElement('p'), { textContent: `Combina con ${ev.combina_con} de ${ev.posibles} prendas tuyas que podrían acompañarla.` }))
  const ul = document.createElement('ul'); ul.className = 'razones-lista'
  ul.append(...(ev.razones ?? []).map((t) => Object.assign(document.createElement('li'), { textContent: t })))
  v.append(ul)

  const mejores = ev.mejores ?? []
  $('#mejores').hidden = !mejores.length
  $('#lista-mejores').replaceChildren(...mejores.map((c) => {
    const fila = document.createElement('div'); fila.className = 'fotos-outfit pinta-compra'
    fila.append(...c.prendas.slice(0, 5).map((p) => figura(p, p.id === 'candidata')))
    return fila
  }))
  const parecidas = (ev.parecidas ?? []).slice(0, 4)
  $('#parecidas').hidden = !parecidas.length
  $('#lista-parecidas').replaceChildren(...parecidas.map((p) => figura(p, false)))
  $('#resultado').hidden = false
}

/** "La compré: agregarla": abre Agregar prenda con la foto y los datos, sin volver a llamar a la IA. */
async function agregarAlArmario() {
  if (!foto || !sugerencia) return
  try {
    sessionStorage.setItem(BORRADOR, JSON.stringify({ foto: await aDataUrl(fotoGrande ?? foto), sugerencia }))
  } catch {
    return mensaje($('#msg'), 'No pude pasar la foto a tu armario. Agrégala desde Mi armario.')
  }
  location.href = './armario.html'
}

async function guardarComoDeseo() {
  if (!sugerencia || guardado) return
  const b = $('#btn-deseo'); b.disabled = true; b.textContent = 'Guardando…'
  const s = sugerencia
  const id = crypto.randomUUID()
  const ruta = foto ? `${usuario.id}/deseos/${id}.jpg` : null
  try {
    if (ruta) {
      const { error } = await supabase.storage.from(BUCKET).upload(ruta, foto, { contentType: 'image/jpeg' })
      if (error) throw error
    }
    const { error } = await supabase.from('deseos').insert({
      id, nombre: (s.nombre_sugerido || s.categoria || 'Prenda').slice(0, 120), origen: 'compra', categoria_id: s.categoria_id ?? null,
      colores: (s.colores ?? []).slice(0, 10), estampado: s.estampado?.slice(0, 40) ?? null,
      ...(s.formalidad != null ? { formalidad: Math.min(5, Math.max(1, s.formalidad)) } : {}),
      ...(s.calidez != null ? { calidez: Math.min(5, Math.max(1, s.calidez)) } : {}),
      nota: evaluacion?.razones?.[0]?.slice(0, 300) ?? null, foto_path: ruta,
    })
    if (error) {
      if (ruta) await supabase.storage.from(BUCKET).remove([ruta])
      throw error
    }
    guardado = true
    b.textContent = '✓ Guardada en tu lista de deseos'
    $('#ver-deseos').hidden = false
  } catch (e) {
    b.disabled = false; b.textContent = 'Guardar en mi lista de deseos'
    mensaje($('#msg'), traducir(e.message))
  }
}

function otraVez(limpiarFoto = true) {
  if (limpiarFoto) { turno++; foto = null; fotoGrande = null; $('#foto').hidden = true; paso(null); mensaje($('#msg'), '') }
  sugerencia = null; evaluacion = null; guardado = false
  $('#resultado').hidden = true
  const b = $('#btn-deseo'); b.disabled = false; b.textContent = 'Guardar en mi lista de deseos'
  $('#ver-deseos').hidden = true
  if (limpiarFoto) scrollTo({ top: 0, behavior: 'smooth' })
}

// ------------------------------------------------------------------ fotos
/** JPEG de máx. `ladoMax` px por lado (respeta la orientación del celular). */
async function reducir(archivo, ladoMax) {
  let fuente
  try { fuente = await createImageBitmap(archivo, { imageOrientation: 'from-image' }) } catch {
    fuente = await new Promise((ok, falla) => {
      const img = new Image(); img.onload = () => ok(img)
      img.onerror = () => falla(new Error('No pude leer esa imagen. Usa una foto JPG o PNG.'))
      img.src = URL.createObjectURL(archivo)
    })
  }
  const escala = Math.min(1, ladoMax / Math.max(fuente.width, fuente.height))
  const lienzo = document.createElement('canvas')
  lienzo.width = Math.round(fuente.width * escala); lienzo.height = Math.round(fuente.height * escala)
  lienzo.getContext('2d').drawImage(fuente, 0, 0, lienzo.width, lienzo.height)
  return new Promise((ok, falla) => lienzo.toBlob((b) => (b ? ok(b) : falla(new Error('No pude leer esa imagen.'))), 'image/jpeg', 0.85))
}

function aDataUrl(blob) {
  return new Promise((ok, falla) => {
    const r = new FileReader()
    r.onload = () => ok(String(r.result)); r.onerror = falla
    r.readAsDataURL(blob)
  })
}
