// "Tu armario en números" (Fase 12), con lo que le falta al armario (Fase 13), como PantallaEstadisticas en la app.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, llamarFuncion, COLORES } from './app.js'
import { GRUPOS, pesos, porcentajeUso, textoCostoPorUso } from './lib/reglas.js'

montarNav('mas')

let usuario, categorias = []

if ((usuario = await exigirSesion())) {
  cargar()
}

async function cargar() {
  const { data: d, error } = await supabase.rpc('estadisticas_armario')
  $('#cargando').hidden = true
  if (error) mensaje($('#msg'), `No pude calcular tus cifras: ${traducir(error.message)}`)
  else {
    const urls = await firmar([...d.mas_usadas, ...d.menos_usadas, ...d.costo_por_uso].map((p) => p.foto_path))
    pintar(d, urls)
  }
  // Los huecos los calcula la función `armar`; si falla, la pantalla igual muestra las cifras.
  try {
    const r = await llamarFuncion('armar', { accion: 'huecos' }, { falla: 'No pude revisar qué le falta a tu armario.' })
    pintarHuecos(r.huecos ?? [])
  } catch { pintarHuecos([]) }
}

const tarjeta = (titulo) => {
  const t = document.createElement('section'); t.className = 'tarjeta'
  t.append(Object.assign(document.createElement('h2'), { textContent: titulo }))
  return t
}
const p = (texto, clase = '') => Object.assign(document.createElement('p'), { className: clase, textContent: texto })

function barra(fraccion, descripcion) {
  const b = document.createElement('div'); b.className = 'barra-progreso'
  b.setAttribute('role', 'img'); b.setAttribute('aria-label', descripcion)
  const i = document.createElement('span'); i.style.width = `${Math.round(Math.min(1, Math.max(0, fraccion)) * 100)}%`
  b.append(i)
  return b
}

function miniatura(prenda, urls, detalle) {
  const f = document.createElement('figure')
  if (prenda.foto_path && urls[prenda.foto_path]) f.append(Object.assign(document.createElement('img'), { src: urls[prenda.foto_path], alt: prenda.nombre, loading: 'lazy' }))
  else f.append(Object.assign(document.createElement('div'), { className: 'sin-imagen-mini' }))
  const cap = document.createElement('figcaption')
  cap.append(Object.assign(document.createElement('span'), { textContent: prenda.nombre }), document.createElement('br'),
    Object.assign(document.createElement('small'), { textContent: detalle }))
  f.append(cap)
  return f
}

function pintar(d, urls) {
  const caja = $('#cifras')
  caja.replaceChildren()

  // Resumen
  const pct = porcentajeUso(d)
  const r = tarjeta('Resumen')
  const cifras = document.createElement('div'); cifras.className = 'cifras'
  cifras.innerHTML = '<div><strong></strong><small></small></div><div><strong></strong><small>usada en 30 días</small></div>'
  cifras.querySelectorAll('strong')[0].textContent = d.total
  cifras.querySelector('small').textContent = d.total === 1 ? 'prenda' : 'prendas'
  cifras.querySelectorAll('strong')[1].textContent = `${pct} %`
  r.append(cifras, barra(pct / 100, `Usaste ${d.usadas_30} de ${d.total} prendas en los últimos 30 días`))
  if (d.con_precio > 0) r.append(p(`Valor de lo que tiene precio (${d.con_precio}): ${pesos(d.valor_total)}`, 'sub'))
  if (d.soltadas_anio > 0) r.append(p(`Este año soltaste ${d.soltadas_anio} ${d.soltadas_anio === 1 ? 'prenda' : 'prendas'}.`, 'destacado'))
  caja.append(r)

  const lista = (titulo, prendas, detalle) => {
    const t = tarjeta(titulo)
    const fila = document.createElement('div'); fila.className = 'fila-miniaturas'
    fila.append(...prendas.map((x) => miniatura(x, urls, detalle(x))))
    t.append(fila)
    caja.append(t)
  }
  if (d.mas_usadas.length) lista('Las que más usas', d.mas_usadas, (x) => `${x.veces_usada} ${x.veces_usada === 1 ? 'vez' : 'veces'}`)
  if (d.menos_usadas.length) lista('Las que menos usas', d.menos_usadas, (x) => (x.veces_usada === 0 ? 'Sin usar' : `${x.veces_usada} veces`))

  // Costo por uso
  const c = tarjeta('Costo por uso')
  if (!d.costo_por_uso.length) {
    c.append(p('Ponle precio a tus prendas (al editarlas, en "Compra") y aquí verás cuánto te cuesta cada vez que las usas.', 'sub'))
  } else {
    for (const x of d.costo_por_uso.slice(0, 10)) {
      const fila = document.createElement('div'); fila.className = 'fila-prenda'
      const marco = document.createElement('div'); marco.className = 'mini'
      if (x.foto_path && urls[x.foto_path]) marco.append(Object.assign(document.createElement('img'), { src: urls[x.foto_path], alt: '' }))
      const t = document.createElement('div')
      t.append(Object.assign(document.createElement('strong'), { textContent: x.nombre }), p(textoCostoPorUso(x.precio, x.veces_usada) ?? '', 'ayuda'))
      fila.append(marco, t)
      c.append(fila)
    }
    c.append(p('Entre más la uses, menos te cuesta cada vez.', 'ayuda'))
  }
  caja.append(c)

  // Colores
  if (d.colores.length) {
    const t = tarjeta('Tus colores principales')
    const total = Math.max(1, d.colores.reduce((a, x) => a + x.n, 0))
    for (const x of d.colores) {
      const fila = document.createElement('div'); fila.className = 'fila-color'
      const m = document.createElement('i'); m.style.background = COLORES[x.color] ?? '#9a9a9a'
      fila.append(m, Object.assign(document.createElement('span'), { className: 'nombre', textContent: x.color }),
        barra(x.n / total, `${x.color}: ${x.n} prendas`), Object.assign(document.createElement('small'), { textContent: x.n }))
      t.append(fila)
    }
    caja.append(t)
  }

  // Por tipo
  if (Object.keys(d.por_grupo ?? {}).length) {
    const t = tarjeta('Por tipo')
    for (const [g, nombre] of GRUPOS.slice(1)) {
      const n = d.por_grupo[g] ?? 0
      if (!n) continue
      const fila = document.createElement('div'); fila.className = 'dato'
      fila.append(Object.assign(document.createElement('span'), { textContent: nombre }), Object.assign(document.createElement('span'), { textContent: n }))
      t.append(fila)
    }
    caja.append(t)
  }
}

function pintarHuecos(huecos) {
  const caja = $('#lista-huecos')
  caja.replaceChildren()
  if (!huecos.length) { caja.append(p('Por ahora no vemos huecos importantes. ¡Bien!', 'sub')); return }
  for (const h of huecos) {
    const div = document.createElement('div'); div.className = 'hueco'
    div.append(Object.assign(document.createElement('strong'), { textContent: h.titulo }), p(h.motivo, 'ayuda'))
    if (h.desbloquea > 0) div.append(p(`Desbloquea unas ${h.desbloquea} combinaciones más.`, 'destacado'))
    const b = document.createElement('button'); b.type = 'button'; b.className = 'enlace'; b.textContent = 'Agregar a mi lista de deseos'
    b.addEventListener('click', () => desear(h, b))
    div.append(b)
    caja.append(div)
  }
}

/** "Agregar a mi lista de deseos" desde un hueco (agregarDesdeHueco en la app). */
async function desear(h, b) {
  b.disabled = true
  try {
    if (!categorias.length) categorias = (await supabase.from('categorias').select('id, nombre')).data ?? []
    const cat = categorias.find((c) => c.nombre.toLowerCase() === String(h.modelo?.categoria ?? '').toLowerCase())
    const m = h.modelo ?? {}
    const { error } = await supabase.from('deseos').insert({
      nombre: (h.sugerencia || 'Prenda').slice(0, 120), origen: 'hueco', categoria_id: cat?.id ?? null,
      colores: (m.colores ?? []).slice(0, 10), estampado: m.estampado?.slice(0, 40) ?? null,
      ...(m.formalidad != null ? { formalidad: Math.min(5, Math.max(1, m.formalidad)) } : {}),
      ...(m.calidez != null ? { calidez: Math.min(5, Math.max(1, m.calidez)) } : {}),
      nota: h.motivo?.slice(0, 300) || null,
    })
    if (error) throw error
    mensaje($('#msg-huecos'), `Listo: "${h.sugerencia}" quedó en tu lista de deseos.`, 'ok')
  } catch (e) {
    b.disabled = false
    mensaje($('#msg-huecos'), traducir(e.message))
  }
}
