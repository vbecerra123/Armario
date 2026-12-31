// Un viaje (Fase 16), como PantallaViaje en la app: "Empacar" (lista para marcar) y "Día a día"
// (la pinta de cada día con su clima). Se puede volver a armar, actualizar el clima y planear en el calendario.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, llamarFuncion, COLORES } from './app.js'
import { planearPinta } from './lib/calendario.js'
import { GRUPOS, rangoViaje, tituloDiaViaje, progresoMaleta } from './lib/reglas.js'

montarNav('mas')

const id = new URLSearchParams(location.search).get('id')
let usuario, viaje = null, prendasViaje = [], armario = [], urls = {}, ocupado = false, pestana = 'empacar'
const prenda = (pid) => armario.find((p) => p.id === pid)

if ((usuario = await exigirSesion())) {
  if (!id) location.replace('./viajes.html')
  else {
    document.querySelectorAll('#pestanas .tab').forEach((t) => t.addEventListener('click', () => elegirPestana(t.dataset.pestana)))
    $('#btn-agregar').addEventListener('click', abrirAgregar)
    $('#btn-regenerar').addEventListener('click', () => hacer('regenerar', $('#btn-regenerar'), 'Armando…', async () => {
      await accion('regenerar'); return 'Listo: la maleta se volvió a armar (lo que agregaste a mano se conserva).'
    }))
    $('#btn-clima').addEventListener('click', () => hacer('clima', $('#btn-clima'), 'Actualizando…', async () => { await accion('clima'); return 'Clima actualizado.' }))
    $('#btn-planear').addEventListener('click', () => hacer('planear', $('#btn-planear'), 'Guardando…', planear))
    $('#btn-eliminar').addEventListener('click', eliminar)
    cargar()
  }
}

async function cargar() {
  const [v, vp, a] = await Promise.all([
    supabase.from('viajes').select('id, ciudad, desde, hasta, opciones, plan, avisos').eq('id', id).single(),
    supabase.from('viaje_prendas').select('prenda_id, empacada, agregada_a_mano').eq('viaje_id', id),
    armario.length ? { data: armario } : supabase.from('v_prendas').select('id, nombre, categoria, grupo, colores, foto_path, estado').neq('estado', 'archivada'),
  ])
  $('#cargando').hidden = true
  const error = v.error ?? vp.error ?? a.error
  if (error) return mensaje($('#msg'), traducir(error.message))
  viaje = v.data; prendasViaje = vp.data ?? []; armario = a.data ?? []
  urls = { ...urls, ...(await firmar(prendasViaje.map((x) => prenda(x.prenda_id)?.foto_path))) }
  pintar()
}

function pintar() {
  const v = viaje
  document.title = `Armario IA · Viaje a ${v.ciudad.split(',')[0]}`
  $('#titulo').textContent = `Viaje a ${v.ciudad.split(',')[0]}`
  $('#sub').textContent = `${rangoViaje(v.desde, v.hasta)} · ${progresoMaleta(prendasViaje)}`
  const avisos = $('#avisos')
  avisos.hidden = !v.avisos?.length
  const ul = document.createElement('ul'); ul.className = 'razones-lista'
  ul.append(...(v.avisos ?? []).map((t) => Object.assign(document.createElement('li'), { textContent: t })))
  avisos.replaceChildren(ul)
  $('#pestanas').hidden = false; $('#btn-eliminar').hidden = false
  pintarEmpacar(); pintarDias()
  elegirPestana(pestana)
}

function elegirPestana(p) {
  pestana = p
  document.querySelectorAll('#pestanas .tab').forEach((t) => {
    const activa = t.dataset.pestana === p
    t.classList.toggle('activo', activa); t.setAttribute('aria-selected', String(activa))
  })
  $('#empacar').hidden = p !== 'empacar'
  $('#dias').hidden = p !== 'dias'
}

function mini(p) {
  const m = document.createElement('div'); m.className = 'mini'
  if (p?.foto_path && urls[p.foto_path]) m.append(Object.assign(document.createElement('img'), { src: urls[p.foto_path], alt: '' }))
  else if (p) m.style.background = COLORES[p.colores?.[0]] ?? ''
  return m
}

function pintarEmpacar() {
  const caja = $('#grupos')
  caja.replaceChildren()
  const porGrupo = Object.groupBy?.(prendasViaje, (x) => prenda(x.prenda_id)?.grupo ?? 'otro')
    ?? prendasViaje.reduce((a, x) => { const g = prenda(x.prenda_id)?.grupo ?? 'otro'; (a[g] ??= []).push(x); return a }, {})
  for (const [g, nombre] of GRUPOS.slice(1)) {
    const del = porGrupo[g] ?? []
    if (!del.length) continue
    const t = document.createElement('section'); t.className = 'tarjeta'
    t.append(Object.assign(document.createElement('h2'), { textContent: nombre }))
    for (const vp of del) {
      const p = prenda(vp.prenda_id)
      const fila = document.createElement('div'); fila.className = 'fila-empacar'
      const check = Object.assign(document.createElement('input'), { type: 'checkbox', checked: vp.empacada })
      check.setAttribute('aria-label', `Empacada: ${p?.nombre ?? 'prenda'}`)
      check.addEventListener('change', () => marcar(vp, check))
      const txt = document.createElement('div')
      txt.append(Object.assign(document.createElement('span'), { textContent: p?.nombre ?? 'Prenda' }))
      if (vp.agregada_a_mano) txt.append(Object.assign(document.createElement('small'), { textContent: 'Agregada a mano' }))
      const quitar = Object.assign(document.createElement('button'), { type: 'button', className: 'enlace', textContent: 'Quitar' })
      quitar.addEventListener('click', () => hacer('quitar', quitar, 'Quitar', async () => {
        const { error } = await supabase.from('viaje_prendas').delete().eq('viaje_id', id).eq('prenda_id', vp.prenda_id)
        if (error) throw error
      }))
      fila.append(check, mini(p), txt, quitar)
      t.append(fila)
    }
    caja.append(t)
  }
}

function pintarDias() {
  const caja = $('#lista-dias')
  caja.replaceChildren()
  for (const d of viaje.plan ?? []) {
    const t = document.createElement('section'); t.className = 'tarjeta'
    t.append(Object.assign(document.createElement('h3'), { className: 'titulo-reto', textContent: tituloDiaViaje(d) }))
    if (!d.prendas?.length) t.append(Object.assign(document.createElement('p'), { className: 'sub', textContent: 'Sin pinta completa para este día.' }))
    const fotos = document.createElement('div'); fotos.className = 'fotos-outfit'
    for (const pid of d.prendas ?? []) {
      const p = prenda(pid)
      const f = document.createElement('figure')
      if (p?.foto_path && urls[p.foto_path]) f.append(Object.assign(document.createElement('img'), { src: urls[p.foto_path], alt: p.nombre, loading: 'lazy' }))
      else {
        const s = Object.assign(document.createElement('div'), { className: 'sin-imagen-mini', textContent: [p?.categoria, p?.colores?.[0]].filter(Boolean).join(' · ') })
        s.style.background = COLORES[p?.colores?.[0]] ?? ''
        f.append(s)
      }
      f.append(Object.assign(document.createElement('figcaption'), { textContent: p?.nombre ?? '' }))
      fotos.append(f)
    }
    t.append(fotos)
    caja.append(t)
  }
}

/** Marcar "empacada": se ve al instante; si falla la red, vuelve a como estaba y avisa. */
async function marcar(vp, check) {
  const valor = check.checked
  vp.empacada = valor
  $('#sub').textContent = `${rangoViaje(viaje.desde, viaje.hasta)} · ${progresoMaleta(prendasViaje)}`
  const { error } = await supabase.from('viaje_prendas').update({ empacada: valor }).eq('viaje_id', id).eq('prenda_id', vp.prenda_id)
  if (error) {
    vp.empacada = !valor; check.checked = !valor
    $('#sub').textContent = `${rangoViaje(viaje.desde, viaje.hasta)} · ${progresoMaleta(prendasViaje)}`
    mensaje($('#msg'), `No pude guardar: ${traducir(error.message)}`)
  }
}

async function accion(nombre) {
  const r = await llamarFuncion('maleta', { accion: nombre, viaje_id: id }, { falla: 'No pude actualizar la maleta.' })
  if (!r.viaje) throw new Error('No pude actualizar la maleta.')
}

/** "Planear en el calendario": cada día con pinta queda como pinta planeada con el momento "Viaje a …". */
async function planear() {
  const momento = `Viaje a ${viaje.ciudad.split(',')[0]}`.slice(0, 140)
  const capa = (g) => (['abrigo', 'calzado', 'accesorio'].includes(g) ? g : 'base')
  let n = 0
  for (const d of (viaje.plan ?? []).filter((x) => x.prendas?.length)) {
    const outfit = crypto.randomUUID()
    let r = await supabase.from('outfits').insert({ id: outfit, origen: 'manual', nombre: momento.slice(0, 60) })
    if (r.error) throw r.error
    r = await supabase.from('outfit_prendas').insert(d.prendas.map((pid) => ({ outfit_id: outfit, prenda_id: pid, capa: capa(prenda(pid)?.grupo ?? '') })))
    if (r.error) throw r.error
    await planearPinta(supabase, usuario.id, { fecha: d.fecha, outfitId: outfit, momento })
    n++
  }
  return `Listo: ${n} ${n === 1 ? 'pinta quedó' : 'pintas quedaron'} en tu calendario.`
}

/** Hace una acción con el botón ocupado, recarga y muestra el resultado. */
async function hacer(etiqueta, boton, textoOcupado, trabajo) {
  if (ocupado) return
  ocupado = true
  const antes = boton.textContent
  boton.disabled = true; boton.textContent = textoOcupado
  mensaje($('#msg'), '')
  try {
    const m = await trabajo()
    await cargar()
    if (m) mensaje($('#msg'), m, 'ok')
  } catch (e) {
    mensaje($('#msg'), e?.message || traducir(''))
  } finally {
    ocupado = false
    boton.disabled = false; boton.textContent = antes
  }
}

function abrirAgregar() {
  const ya = new Set(prendasViaje.map((x) => x.prenda_id))
  const opciones = armario.filter((p) => p.estado === 'disponible' && !ya.has(p.id))
  const caja = $('#opciones-agregar')
  caja.replaceChildren()
  if (!opciones.length) caja.append(Object.assign(document.createElement('p'), { className: 'sub', textContent: 'Todas tus prendas disponibles ya van en la maleta.' }))
  for (const p of opciones) {
    const b = Object.assign(document.createElement('button'), { type: 'button', className: 'opcion-lista', textContent: p.nombre })
    b.addEventListener('click', () => {
      $('#dlg-agregar').close()
      hacer('agregar', $('#btn-agregar'), 'Agregando…', async () => {
        const { error } = await supabase.from('viaje_prendas').upsert(
          { viaje_id: id, prenda_id: p.id, agregada_a_mano: true }, { onConflict: 'viaje_id,prenda_id' },
        )
        if (error) throw error
        urls = { ...urls, ...(await firmar([p.foto_path])) }
      })
    })
    caja.append(b)
  }
  $('#dlg-agregar').showModal()
}

async function eliminar() {
  if (!confirm('¿Eliminar este viaje?\n\nSe borra la maleta. Tus prendas y las pintas que ya planeaste en el calendario no se tocan.')) return
  const { error } = await supabase.from('viajes').delete().eq('id', id)
  if (error) return mensaje($('#msg'), traducir(error.message))
  location.replace('./viajes.html')
}
