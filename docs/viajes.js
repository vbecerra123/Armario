// Viajes (Fase 16), como PantallaViajes en la app: planear un viaje y ver los que ya tienes.
// Armar la maleta lo hace la función `maleta` (reglas en _shared/maleta.ts) con el clima del destino.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, llamarFuncion, hoyBogota } from './app.js'
import { PLANES } from './lib/calendario.js'
import { validarViaje, rangoViaje, MAX_DIAS_VIAJE, sumarDias } from './lib/reglas.js'

montarNav('mas')

const form = $('#form')
let plan = 'Día normal'

if (await exigirSesion()) {
  const hoy = hoyBogota()
  form.desde.min = hoy; form.hasta.min = hoy
  for (const p of Object.keys(PLANES)) {
    const b = Object.assign(document.createElement('button'), { type: 'button', className: 'chip', textContent: p })
    b.setAttribute('aria-pressed', String(p === plan))
    b.addEventListener('click', () => {
      plan = p
      $('#chips-plan').querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(c === b)))
    })
    $('#chips-plan').append(b)
  }
  const fechas = () => {
    if (form.desde.value) {
      form.hasta.min = form.desde.value
      form.hasta.max = sumarDias(form.desde.value, MAX_DIAS_VIAJE - 1)
      if (!form.hasta.value || form.hasta.value < form.desde.value) form.hasta.value = form.desde.value
    }
    $('#rango').textContent = form.desde.value && form.hasta.value && form.hasta.value >= form.desde.value ? rangoViaje(form.desde.value, form.hasta.value) : ''
    mensaje($('#msg'), '')
  }
  form.desde.addEventListener('input', fechas); form.hasta.addEventListener('input', fechas)
  form.addEventListener('submit', crear)
  cargar()
}

async function cargar() {
  const { data, error } = await supabase.from('viajes').select('id, ciudad, desde, hasta').order('desde', { ascending: false })
  if (error) return mensaje($('#msg'), traducir(error.message))
  $('#titulo-lista').hidden = !data.length
  $('#lista').replaceChildren(...data.map((v) => {
    const a = Object.assign(document.createElement('a'), { className: 'tarjeta tarjeta-enlace', href: `./viaje.html?id=${encodeURIComponent(v.id)}` })
    a.append(Object.assign(document.createElement('h3'), { className: 'titulo-reto', textContent: `Viaje a ${v.ciudad.split(',')[0]}` }),
      Object.assign(document.createElement('p'), { className: 'sub', textContent: rangoViaje(v.desde, v.hasta) }))
    return a
  }))
}

async function crear(e) {
  e.preventDefault()
  const ciudad = form.ciudad.value.trim()
  const desde = form.desde.value || null, hasta = form.hasta.value || null
  const error = validarViaje(ciudad, desde, hasta, hoyBogota())
  if (error) return mensaje($('#msg'), error)
  const b = $('#btn-crear'); b.disabled = true; b.textContent = 'Armando la maleta…'
  try {
    const r = await llamarFuncion('maleta', {
      accion: 'crear', ciudad, desde, hasta, planes: plan, lavadora: form.lavadora.checked, mano: form.mano.checked,
    }, { falla: 'No pude armar la maleta. Intenta de nuevo.' })
    if (!r.viaje?.id) throw new Error('No pude armar la maleta.')
    location.href = `./viaje.html?id=${encodeURIComponent(r.viaje.id)}`
  } catch (err) {
    b.disabled = false; b.textContent = 'Armar mi maleta'
    mensaje($('#msg'), err.message || traducir(''))
  }
}
