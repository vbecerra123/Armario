// Retos y rachas (Fase 17), como PantallaRetos en la app: opcionales, sin regaños si se rompen.
import { $, montarNav, exigirSesion, traducir } from './app.js'
import { TIPOS_RETO, tipoReto, textoRacha } from './lib/reglas.js'
import { resumenRetos, empezarReto, abandonarReto } from './lib/retos.js'

montarNav('mas')

let ocupado = false, error = ''

if (await exigirSesion()) cargar()

async function cargar() {
  try { pintar(await resumenRetos()) } catch (e) {
    $('#contenido').replaceChildren(Object.assign(document.createElement('p'), { className: 'msg error', textContent: traducir(e.message) }))
  }
}

const el = (tag, props = {}) => Object.assign(document.createElement(tag), props)
const tarjeta = (...hijos) => { const t = el('section', { className: 'tarjeta' }); t.append(...hijos); return t }
const boton = (texto, clase, fn) => { const b = el('button', { type: 'button', className: clase, textContent: texto, disabled: ocupado }); b.addEventListener('click', fn); return b }

function pintar(r) {
  const caja = $('#contenido')
  caja.replaceChildren()
  caja.append(tarjeta(
    el('h2', { textContent: 'Tu racha' }),
    el('p', { className: 'destacado', textContent: textoRacha(r.racha) }),
    el('p', { className: 'ayuda', textContent: 'Cuenta los días seguidos en que tocas "Me lo pongo".' }),
  ))

  const { activo, progreso } = r
  if (activo && progreso) {
    const barra = el('div', { className: 'barra-progreso' })
    barra.setAttribute('role', 'progressbar'); barra.setAttribute('aria-valuenow', String(Math.round(progreso.fraccion * 100)))
    barra.setAttribute('aria-valuemin', '0'); barra.setAttribute('aria-valuemax', '100')
    barra.append(Object.assign(el('span'), { style: `width: ${Math.round(progreso.fraccion * 100)}%` }))
    const t = tarjeta(el('h2', { textContent: tipoReto(activo.tipo)?.titulo ?? '' }), barra,
      el('p', { className: progreso.roto ? 'msg error' : '', textContent: progreso.texto }))
    if (progreso.cumplido) t.append(el('p', { className: 'destacado', textContent: '🎉 ¡Lo lograste! Quedó en tus insignias.' }))
    else if (progreso.roto) t.append(boton('Empezar otra vez', 'secundario', () => hacer(() => empezarReto(activo.tipo))))
    else t.append(el('p', { className: 'ayuda', textContent: `Termina el ${activo.fin}.` }), boton('Dejar este reto', 'enlace', () => hacer(() => abandonarReto(activo.id))))
    caja.append(t)
  }

  const enCurso = activo?.estado === 'activo'
  caja.append(el('h2', { className: 'titulo-seccion', textContent: enCurso ? 'Otros retos' : 'Elige un reto' }))
  for (const t of TIPOS_RETO.filter((x) => x.tipo !== activo?.tipo || !enCurso)) {
    caja.append(tarjeta(
      el('h3', { className: 'titulo-reto', textContent: t.titulo }),
      el('p', { className: 'sub', textContent: t.descripcion }),
      boton(enCurso ? 'Cambiar a este reto' : 'Empezar', 'secundario', () => hacer(() => empezarReto(t.tipo))),
    ))
  }
  if (error) caja.append(el('p', { className: 'msg error', textContent: error }))

  if (r.cumplidos.length) {
    const t = tarjeta(el('h2', { textContent: 'Tus insignias' }))
    for (const c of r.cumplidos) t.append(el('p', { textContent: `🏅 ${tipoReto(c.tipo)?.titulo ?? ''} · ${c.fin}` }))
    caja.append(t)
  }
}

async function hacer(trabajo) {
  if (ocupado) return
  ocupado = true; error = ''
  document.querySelectorAll('#contenido button').forEach((b) => (b.disabled = true))
  try { await trabajo() } catch (e) { error = e?.message || traducir('') }
  ocupado = false
  await cargar()
}
