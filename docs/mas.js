// "Más" (PantallaMas en la app): junta en un solo lugar las herramientas del armario y tu actividad.
// Se abre desde el ícono de arriba, en cualquier pantalla.
import { $, montarNav, exigirSesion } from './app.js'

montarNav('mas')

const GRUPOS = [
  ['Tu armario', [
    ['📊', 'Tu armario en números', 'Lo que usas, lo que no, y cuánto te cuesta cada prenda.', './estadisticas.html'],
    ['🛍️', '¿Me lo compro?', 'Antes de comprar algo, revisa si combina con lo que ya tienes.', './comprar.html'],
    ['💭', 'Lista de deseos', 'Lo que quieres comprar, guardado en un solo lugar.', './deseos.html'],
    ['🧹', '¿Las sueltas?', 'Prendas que casi no usas: candidatas a donar o vender.', './soltar.html'],
  ]],
  ['Tu actividad', [
    ['🕓', 'Mi historial', 'Lo que te has puesto, día por día.', './historial.html'],
    ['✈️', 'Mis viajes y maletas', 'Arma la maleta para tu próximo viaje.', './viajes.html'],
    ['🔥', 'Mis retos y rachas', 'Retos para sacarle más partido a tu armario.', './retos.html'],
  ]],
]

if (await exigirSesion()) {
  const lista = $('#lista')
  for (const [titulo, items] of GRUPOS) {
    lista.append(Object.assign(document.createElement('h2'), { className: 'grupo-mas', textContent: titulo }))
    for (const [ico, nombre, sub, url] of items) {
      const a = document.createElement('a')
      a.className = 'fila-mas'; a.href = url
      a.innerHTML = '<span class="ico" aria-hidden="true"></span><span class="textos"><strong></strong><small></small></span><span class="flecha" aria-hidden="true">›</span>'
      a.querySelector('.ico').textContent = ico
      a.querySelector('strong').textContent = nombre
      a.querySelector('small').textContent = sub
      lista.append(a)
    }
  }
}
