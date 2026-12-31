// "¿Las sueltas?" (Fase 18), como PantallaSoltar en la app: prendas sin usar en más de 6 meses
// para donar, vender o regalar. "Me la quedo" no la vuelve a sugerir en 3 meses.
import { supabase, $, mensaje, traducir, montarNav, exigirSesion, firmar, hoyBogota, COLORES } from './app.js'
import { fechaCorta, sumarDias } from './lib/reglas.js'

montarNav('mas')

const MOTIVOS = [['donada', 'Donar'], ['vendida', 'Vender'], ['regalada', 'Regalar'], ['otro', 'Otro motivo']]
let lista = [], urls = {}, ocupado = false

if (await exigirSesion()) cargar()

async function cargar() {
  const { data, error } = await supabase.rpc('prendas_para_soltar', { limite: 20 })
  if (error) { $('#lista').replaceChildren(); return mensaje($('#msg'), traducir(error.message)) }
  lista = data ?? []
  urls = await firmar(lista.map((p) => p.foto_path))
  pintar()
}

function pintar() {
  const caja = $('#lista')
  caja.replaceChildren()
  if (!lista.length) {
    const t = document.createElement('section'); t.className = 'tarjeta'
    t.append(Object.assign(document.createElement('h2'), { textContent: '¡Todo al día!' }),
      Object.assign(document.createElement('p'), { className: 'sub', textContent: 'No tienes prendas olvidadas hace más de 6 meses. Tu armario está bien aprovechado.' }))
    caja.append(t)
    return
  }
  for (const p of lista) {
    const t = document.createElement('article'); t.className = 'tarjeta'
    const fila = document.createElement('div'); fila.className = 'fila-prenda'
    const m = document.createElement('div'); m.className = 'mini grande'
    if (p.foto_path && urls[p.foto_path]) m.append(Object.assign(document.createElement('img'), { src: urls[p.foto_path], alt: p.nombre }))
    else { m.textContent = [p.categoria, p.colores?.[0]].filter(Boolean).join(' · '); m.style.background = COLORES[p.colores?.[0]] ?? '' }
    const txt = document.createElement('div')
    txt.append(
      Object.assign(document.createElement('strong'), { textContent: p.nombre }),
      Object.assign(document.createElement('p'), { className: 'ayuda', textContent: `${p.categoria} · ${(p.colores ?? []).join(', ')}` }),
      Object.assign(document.createElement('p'), { className: 'destacado', textContent: p.ultimo_uso ? `Sin usar desde ${fechaCorta(p.ultimo_uso)}` : 'Sin uso registrado' }),
    )
    fila.append(m, txt)
    const botones = document.createElement('div'); botones.className = 'fila-botones'
    const soltar = Object.assign(document.createElement('button'), { type: 'button', className: 'secundario', textContent: 'Soltar' })
    soltar.addEventListener('click', () => elegirMotivo(p))
    const quedo = Object.assign(document.createElement('button'), { type: 'button', className: 'enlace', textContent: 'Me la quedo' })
    quedo.addEventListener('click', () => quedarse(p))
    botones.append(soltar, quedo)
    t.append(fila, botones)
    caja.append(t)
  }
}

/** ¿Qué harás con ella? Pasa a archivadas con el motivo (el trigger de la base pone archivada_en = hoy). */
function elegirMotivo(p) {
  if (ocupado) return
  const dlg = document.createElement('dialog')
  dlg.innerHTML = `<h2></h2><p class="sub">Pasa a prendas archivadas y se guarda el motivo para tus estadísticas.</p>
    <div class="chips"></div>
    <div class="fila"><button type="button" class="secundario" data-no>Cancelar</button><button type="button" class="primario" data-si>Confirmar</button></div>`
  dlg.querySelector('h2').textContent = `¿Qué harás con "${p.nombre}"?`
  let motivo = 'donada'
  for (const [valor, texto] of MOTIVOS) {
    const b = Object.assign(document.createElement('button'), { type: 'button', className: 'chip', textContent: texto })
    b.setAttribute('aria-pressed', String(valor === motivo))
    b.addEventListener('click', () => {
      motivo = valor
      dlg.querySelectorAll('.chip').forEach((c) => c.setAttribute('aria-pressed', String(c === b)))
    })
    dlg.querySelector('.chips').append(b)
  }
  dlg.querySelector('[data-no]').addEventListener('click', () => dlg.close())
  dlg.querySelector('[data-si]').addEventListener('click', () => { dlg.close(); hacer(p, { estado: 'archivada', motivo_archivo: motivo }, 'Prenda archivada.') })
  dlg.addEventListener('close', () => dlg.remove())
  document.body.append(dlg)
  dlg.showModal()
}

function quedarse(p) {
  hacer(p, { revisar_despues: sumarDias(hoyBogota(), 90) }, 'No te la volveremos a sugerir por 3 meses.')
}

async function hacer(p, cambios, listo) {
  if (ocupado) return
  ocupado = true
  document.querySelectorAll('#lista button').forEach((b) => (b.disabled = true))
  const { error } = await supabase.from('prendas').update(cambios).eq('id', p.id)
  ocupado = false
  if (error) {
    document.querySelectorAll('#lista button').forEach((b) => (b.disabled = false))
    return mensaje($('#msg'), traducir(error.message))
  }
  lista = lista.filter((x) => x.id !== p.id)
  mensaje($('#msg'), listo, 'ok')
  pintar()
}
