// Reglas puras compartidas por varias pantallas: las mismas de la app Android
// (ReglasCompra, ReglasViaje, ReglasRetos, ReglasLavanderia y ReglasIA en android/app/src/main/kotlin/…).

/** Grupos de prendas, en el orden de los filtros (Catalogos.GRUPOS en la app). */
export const GRUPOS = [
  ['todo', 'Todo'], ['superior', 'Arriba'], ['inferior', 'Abajo'], ['completo', 'Vestidos y enterizos'],
  ['abrigo', 'Abrigos'], ['calzado', 'Calzado'], ['accesorio', 'Accesorios'], ['pijama', 'Pijamas'], ['deporte', 'Deporte'],
]

// ------------------------------------------------------------------ compra: precio y costo por uso (Fase 12)
export const PRECIO_MAX = 100_000_000
const MESES = ['ene', 'feb', 'mar', 'abr', 'may', 'jun', 'jul', 'ago', 'sept', 'oct', 'nov', 'dic']

/** Lo que escribe la persona → solo dígitos, sin ceros a la izquierda, máx. 9 cifras. */
export const limpiarPrecio = (texto = '') => String(texto).replace(/\D/g, '').replace(/^0+/, '').slice(0, 9)

/** "120000" → 120000 (o null si está vacío o se pasa del tope). */
export function leerPrecio(texto) {
  const t = limpiarPrecio(texto)
  if (!t) return null
  const n = Number(t)
  return n >= 0 && n <= PRECIO_MAX ? n : null
}

/** 120000 → "$ 120.000" */
export const pesos = (valor) => '$ ' + String(Math.round(valor)).replace(/\B(?=(\d{3})+(?!\d))/g, '.')

/** Costo por uso: el precio dividido entre las veces usada (sin usar todavía = el precio completo). */
export const costoPorUso = (precio, veces) => (precio == null ? null : Math.round(precio / Math.max(veces ?? 0, 1)))

export function textoCostoPorUso(precio, veces = 0) {
  if (precio == null) return null
  if (!veces || veces <= 0) return `Sin usar todavía · ${pesos(precio)}`
  return `${pesos(costoPorUso(precio, veces))} por uso · ${veces} ${veces === 1 ? 'vez' : 'veces'}`
}

/** "2026-03-05" → "5 mar 2026" */
export function fechaCorta(fecha) {
  const m = /^(\d{4})-(\d{2})-(\d{2})/.exec(fecha ?? '')
  return m ? `${Number(m[3])} ${MESES[Number(m[2]) - 1]} ${m[1]}` : (fecha ?? '')
}

/** La fecha de compra no puede ser futura. */
export function validarFechaCompra(fecha, hoy) {
  if (!fecha) return null
  if (!/^\d{4}-\d{2}-\d{2}$/.test(fecha) || Number.isNaN(Date.parse(fecha))) return 'La fecha de compra no es válida.'
  return fecha > hoy ? 'La fecha de compra no puede ser futura.' : null
}

/** "Usaste el 40 % de tu armario en los últimos 30 días." */
export const porcentajeUso = (e) => (e.total ? Math.round((e.usadas_30 * 100) / e.total) : 0)

// ------------------------------------------------------------------ colores que ve la IA
/** "verde oliva", "verde oliva y café", "negro, gris y blanco". */
export function textoColores(colores) {
  if (!colores.length) return ''
  if (colores.length === 1) return colores[0]
  return colores.slice(0, -1).join(', ') + ' y ' + colores.at(-1)
}

export const normalizarColores = (colores = []) => [...new Set(colores.map((c) => String(c).trim().toLowerCase()).filter(Boolean))]

/** Aviso si el color principal marcado no está entre los que ve la IA (útil con daltonismo). null si coincide. */
export function avisoColor(marcados, ia) {
  const principal = marcados[0]?.trim().toLowerCase()
  const vistos = normalizarColores(ia)
  if (!principal || !vistos.length || vistos.includes(principal)) return null
  return `Marcaste ${principal} como color principal, pero la IA ve ${textoColores(vistos)}. Revísalo antes de guardar.`
}

// ------------------------------------------------------------------ lavandería (Fase 14)
/** Después de "Me lo pongo": la ropa marcada por defecto; calzado y accesorios no. */
export const marcadasPorDefecto = (prendas) => prendas.filter((p) => !['calzado', 'accesorio'].includes(p.grupo)).map((p) => p.id)

// ------------------------------------------------------------------ viajes (Fase 16)
export const MAX_DIAS_VIAJE = 14
const DIAS_SEMANA = ['Dom', 'Lun', 'Mar', 'Mié', 'Jue', 'Vie', 'Sáb']
const mediodia = (f) => new Date(`${f}T12:00:00Z`)

export const diasViaje = (desde, hasta) => (desde && hasta ? Math.round((mediodia(hasta) - mediodia(desde)) / 86_400_000) + 1 : 0)

/** Validación antes de llamar a la función (los mismos textos que el servidor). */
export function validarViaje(ciudad, desde, hasta, hoy) {
  if (!ciudad.trim()) return 'Escribe la ciudad del viaje.'
  if (!desde || !hasta) return 'Elige la fecha de ida y la de regreso.'
  if (hasta < desde) return 'El regreso no puede ser antes de la ida.'
  if (desde < hoy) return 'El viaje no puede empezar en el pasado.'
  if (diasViaje(desde, hasta) > MAX_DIAS_VIAJE) return 'El viaje puede durar máximo 14 días.'
  return null
}

/** "20 – 24 dic · 5 días" */
export function rangoViaje(desde, hasta) {
  const [, ma, da] = desde.split('-'); const [, mb, db] = hasta.split('-')
  const corto = (m, d) => `${Number(d)} ${MESES[Number(m) - 1]}`
  const ini = ma === mb ? String(Number(da)) : corto(ma, da)
  const n = diasViaje(desde, hasta)
  return `${ini} – ${corto(mb, db)} · ${n} ${n === 1 ? 'día' : 'días'}`
}

/** "Sáb 20 · 18°–26° · lluvia 60 % (aprox.)" */
export function tituloDiaViaje(d) {
  const f = mediodia(d.fecha)
  const dia = `${DIAS_SEMANA[f.getUTCDay()]} ${f.getUTCDate()}`
  const clima = d.temp_min != null && d.temp_max != null ? ` · ${Math.round(d.temp_min)}°–${Math.round(d.temp_max)}°` : ''
  const lluvia = d.lluvia != null ? ` · lluvia ${Math.round(d.lluvia)} %` : ''
  const aprox = d.aproximado && clima ? ' (aprox.)' : ''
  return `${dia}${clima}${lluvia}${aprox}` + (d.plan ? ` · ${d.plan}` : '')
}

export function progresoMaleta(prendas) {
  if (!prendas.length) return 'Sin prendas todavía'
  return `${prendas.filter((p) => p.empacada).length} de ${prendas.length} empacadas`
}

// ------------------------------------------------------------------ retos y rachas (Fase 17)
export const TIPOS_RETO = [
  { tipo: 'sin_repetir_30', titulo: '30 días sin repetir pinta', descripcion: 'Cada día que registres algo distinto suma. Repetir la misma pinta rompe el reto.', dias: 30 },
  { tipo: 'rescatar_10', titulo: 'Rescata 10 prendas olvidadas', descripcion: 'Usa este mes 10 prendas que llevabas tiempo sin ponerte.', dias: 30 },
  { tipo: 'color_semana', titulo: 'Un color nuevo por semana', descripcion: 'Durante 4 semanas, ponte cada semana un color principal que no usabas.', dias: 28 },
  { tipo: 'capsula_15', titulo: 'Una semana con solo 15 prendas', descripcion: 'Te elijo 15 prendas que combinan entre sí. Registra 5 días solo con ellas.', dias: 7 },
]
export const tipoReto = (t) => TIPOS_RETO.find((x) => x.tipo === t)

/** Suma días a una fecha "AAAA-MM-DD". */
export function sumarDias(f, n) {
  const d = mediodia(f); d.setUTCDate(d.getUTCDate() + n)
  return d.toISOString().slice(0, 10)
}

/** Días seguidos registrando lo que te pones, terminando hoy (o ayer, si hoy aún no registras). */
export function racha(fechas, hoy) {
  let dia = fechas.has(hoy) ? hoy : sumarDias(hoy, -1)
  let n = 0
  while (fechas.has(dia)) { n++; dia = sumarDias(dia, -1) }
  return n
}

export function textoRacha(n) {
  if (n === 0) return 'Registra hoy lo que te pones y empieza una racha.'
  if (n === 1) return '🔥 1 día registrando lo que te pones'
  return `🔥 ${n} días seguidos registrando lo que te pones`
}

/** Progreso del reto: { actual, meta, roto, texto, cumplido, fraccion }. usos = [{ fecha, prendas: [ids], colores: [principal de cada prenda] }] */
export function progresoReto(r, usos, hoy) {
  const del = usos.filter((u) => u.fecha >= r.inicio && u.fecha <= r.fin)
  const lista = (clave) => (Array.isArray(r.datos?.[clave]) ? r.datos[clave].map(String) : [])
  let p
  if (r.tipo === 'sin_repetir_30') {
    const claves = del.map((u) => [...u.prendas].sort().join('+'))
    const roto = claves.length !== new Set(claves).size
    const dias = new Set(del.map((u) => u.fecha)).size
    p = { actual: dias, meta: 30, roto, texto: roto ? 'Repetiste una pinta: el reto se rompió. ¡Empecemos otra!' : `${dias} de 30 días sin repetir` }
  } else if (r.tipo === 'rescatar_10') {
    const olvidadas = new Set(lista('olvidadas'))
    const meta = Math.max(1, Math.min(10, olvidadas.size))
    const rescatadas = new Set(del.flatMap((u) => u.prendas).filter((id) => olvidadas.has(id))).size
    p = { actual: rescatadas, meta, roto: false, texto: `${rescatadas} de ${meta} prendas rescatadas` }
  } else if (r.tipo === 'color_semana') {
    const previos = new Set(lista('colores_previos'))
    let semanas = 0
    for (let i = 0; i < 4; i++) {
      const a = sumarDias(r.inicio, 7 * i), b = sumarDias(a, 6)
      if (del.some((u) => u.fecha >= a && u.fecha <= b && u.colores.some((c) => !previos.has(c)))) semanas++
    }
    p = { actual: semanas, meta: 4, roto: false, texto: `${semanas} de 4 semanas con un color nuevo` }
  } else if (r.tipo === 'capsula_15') {
    const capsula = new Set(lista('prendas'))
    const roto = del.some((u) => u.prendas.some((id) => !capsula.has(id)))
    const dias = new Set(del.map((u) => u.fecha)).size
    p = { actual: dias, meta: 5, roto, texto: roto ? 'Usaste una prenda fuera de tus 15: el reto se rompió.' : `${dias} de 5 días solo con tus 15 prendas` }
  } else p = { actual: 0, meta: 1, roto: false, texto: '' }
  const cumplido = (q) => !q.roto && q.actual >= q.meta
  if (!cumplido(p) && !p.roto && hoy > r.fin) p = { ...p, roto: true, texto: `Se acabó el tiempo: ${p.texto}.` }
  return { ...p, cumplido: cumplido(p), fraccion: p.meta ? Math.min(1, Math.max(0, p.actual / p.meta)) : 0 }
}

/** Cápsula de 15: por grupo, las más usadas primero (las que más combinan contigo). */
export function capsula(prendas) {
  const cupos = { superior: 5, inferior: 3, calzado: 2, abrigo: 2, completo: 1, accesorio: 2 }
  const disponibles = prendas.filter((p) => p.estado === 'disponible').sort((a, b) => (b.veces_usada ?? 0) - (a.veces_usada ?? 0))
  const elegidas = Object.entries(cupos).flatMap(([g, n]) => disponibles.filter((p) => p.grupo === g).slice(0, n))
  for (const p of disponibles) {
    if (elegidas.length >= 15) break
    if (!elegidas.includes(p) && p.grupo in cupos) elegidas.push(p)
  }
  return elegidas.slice(0, 15).map((p) => p.id)
}
