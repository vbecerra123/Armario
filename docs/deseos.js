// Lista de deseos (Fase 13), como PantallaDeseos en la app: lo que quieres comprar, de "¿Me lo compro?",
// de un hueco del armario o a mano.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, BUCKET, COLORES } from './app.js'
import { limpiarPrecio, leerPrecio, pesos } from './lib/reglas.js'

montarNav('mas')

const ORIGEN = { compra: 'De ¿Me lo compro?', hueco: 'Le falta a tu armario' }
const form = $('#form')
let ocupado = false

if (await exigirSesion()) {
  form.nombre.addEventListener('input', habilitar)
  form.precio.addEventListener('input', () => {
    const limpio = limpiarPrecio(form.precio.value)
    if (form.precio.value !== limpio) form.precio.value = limpio
  })
  form.addEventListener('submit', agregar)
  cargar()
}

function habilitar() { $('#btn-agregar').disabled = !form.nombre.value.trim() || ocupado }

async function cargar() {
  const { data, error } = await supabase.from('deseos')
    .select('id, nombre, categoria_id, colores, estampado, precio_esperado, nota, foto_path, origen, creado')
    .order('creado', { ascending: false })
  if (error) { $('#lista').replaceChildren(); return mensaje($('#msg'), traducir(error.message)) }
  const urls = await firmar(data.map((d) => d.foto_path))
  pintar(data, urls)
}

function pintar(lista, urls) {
  const caja = $('#lista')
  caja.replaceChildren()
  if (!lista.length) {
    caja.append(Object.assign(document.createElement('p'), { className: 'sub vacio-lista', textContent: 'Tu lista está vacía. Agrega algo abajo, desde "¿Me lo compro?" o desde lo que le falta a tu armario.' }))
    return
  }
  for (const d of lista) {
    const t = document.createElement('article'); t.className = 'tarjeta'
    const fila = document.createElement('div'); fila.className = 'fila-prenda'
    if (d.foto_path) {
      const m = document.createElement('div'); m.className = 'mini grande'
      if (urls[d.foto_path]) m.append(Object.assign(document.createElement('img'), { src: urls[d.foto_path], alt: d.nombre }))
      else m.style.background = COLORES[d.colores?.[0]] ?? ''
      fila.append(m)
    }
    const txt = document.createElement('div')
    txt.append(Object.assign(document.createElement('strong'), { textContent: d.nombre }))
    const meta = [ORIGEN[d.origen], d.precio_esperado != null && `Hasta ${pesos(d.precio_esperado)}`].filter(Boolean).join(' · ')
    if (meta) txt.append(Object.assign(document.createElement('p'), { className: 'destacado', textContent: meta }))
    if (d.nota) txt.append(Object.assign(document.createElement('p'), { className: 'ayuda', textContent: d.nota }))
    fila.append(txt)
    const botones = document.createElement('div'); botones.className = 'fila-botones'
    const compre = Object.assign(document.createElement('a'), { className: 'enlace', href: './armario.html?agregar=1', textContent: 'Ya la compré: agregarla' })
    const quitar = document.createElement('button'); quitar.type = 'button'; quitar.className = 'enlace peligro-texto'; quitar.textContent = 'Quitar'
    quitar.addEventListener('click', () => eliminar(d, quitar))
    botones.append(compre, quitar)
    t.append(fila, botones)
    caja.append(t)
  }
}

async function agregar(e) {
  e.preventDefault()
  const nombre = form.nombre.value.trim()
  if (!nombre || ocupado) return
  ocupado = true; habilitar()
  const { error } = await supabase.from('deseos').insert({
    nombre: nombre.slice(0, 120), origen: 'manual', colores: [],
    nota: form.nota.value.trim().slice(0, 300) || null, precio_esperado: leerPrecio(form.precio.value),
  })
  ocupado = false
  if (error) { habilitar(); return mensaje($('#msg-form'), traducir(error.message)) }
  form.reset(); habilitar(); mensaje($('#msg-form'), '')
  cargar()
}

async function eliminar(d, b) {
  if (!confirm(`¿Quitar "${d.nombre}" de tu lista?`)) return
  b.disabled = true
  const { error } = await supabase.from('deseos').delete().eq('id', d.id)
  if (error) { b.disabled = false; return mensaje($('#msg'), traducir(error.message)) }
  if (d.foto_path) await supabase.storage.from(BUCKET).remove([d.foto_path])
  cargar()
}
