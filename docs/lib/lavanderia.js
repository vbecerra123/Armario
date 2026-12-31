// Lavandería (Fase 14), como HojaLavanderia en la app: "¿Algo va para lavar?" después de "Me lo pongo",
// o "Ya lavé todo" en Armario. Las sugerencias ya dejan fuera lo que no está disponible.
import { supabase } from '../app.js'

/**
 * Abre el diálogo con una ficha por prenda. Devuelve los ids elegidos o null si la persona dice "Ahora no".
 * prendas = [{ id, nombre, grupo }], marcadas = ids que salen elegidas al abrir.
 */
export function elegirPrendas({ titulo, texto, boton, prendas, marcadas }) {
  return new Promise((resolver) => {
    const dlg = document.createElement('dialog')
    dlg.setAttribute('aria-labelledby', 'lav-titulo')
    dlg.innerHTML = `
      <h2 id="lav-titulo"></h2>
      <p class="sub"></p>
      <div class="chips"></div>
      <div class="fila">
        <button type="button" class="secundario" data-no>Ahora no</button>
        <button type="button" class="primario" data-si></button>
      </div>`
    dlg.querySelector('h2').textContent = titulo
    dlg.querySelector('.sub').textContent = texto
    const si = dlg.querySelector('[data-si]')
    si.textContent = boton
    const elegidas = new Set(marcadas)
    const actualizar = () => { si.disabled = !elegidas.size }
    for (const p of prendas) {
      const b = document.createElement('button')
      b.type = 'button'; b.className = 'chip'; b.textContent = p.nombre
      b.setAttribute('aria-pressed', String(elegidas.has(p.id)))
      b.addEventListener('click', () => {
        if (elegidas.has(p.id)) elegidas.delete(p.id); else elegidas.add(p.id)
        b.setAttribute('aria-pressed', String(elegidas.has(p.id)))
        actualizar()
      })
      dlg.querySelector('.chips').append(b)
    }
    actualizar()
    let respuesta = null
    dlg.querySelector('[data-no]').addEventListener('click', () => dlg.close())
    si.addEventListener('click', () => { respuesta = [...elegidas]; dlg.close() })
    dlg.addEventListener('close', () => { dlg.remove(); resolver(respuesta) })
    document.body.append(dlg)
    dlg.showModal()
  })
}

/** Cambia el estado de varias prendas de una vez ("Mandar a lavar" → lavanderia, "Ya lavé todo" → disponible). */
export async function cambiarEstado(ids, estado) {
  if (!ids.length) return
  const { error } = await supabase.from('prendas').update({ estado }).in('id', ids)
  if (error) throw error
}
