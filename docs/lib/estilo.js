// Estilo aprendido de las pintas de la persona (lo usan Hoy, Armar y Mis pintas).
// Cada pinta pesa según lo que hizo con ella: puesta (+1 por vez, hasta 3), favorita (+1,5),
// armada por ella (+0,5); cada vez que la rechazó como sugerencia, −1,5.
import { aprenderEstilo } from './motor.js'

/** Peso de una pinta según su historial. */
export function pesoPinta(o) {
  const usos = o.usos?.length ?? 0
  const rechazos = (o.sugerencias ?? []).filter((s) => s.estado === 'rechazada').length
  return Math.min(usos, 3) + (o.favorito ? 1.5 : 0) + (o.origen === 'manual' ? 0.5 : 0) - rechazos * 1.5
}

/** Lee las últimas 300 pintas (con sus prendas) y aprende el estilo. Si falla, devuelve null (solo reglas). */
export async function cargarEstilo(supabase) {
  const { data, error } = await supabase.from('outfits')
    .select('id, favorito, origen, outfit_prendas(prendas(id, colores, formalidad)), usos(id), sugerencias(estado)')
    .order('creado', { ascending: false }).limit(300)
  if (error) { console.warn('No pude cargar el estilo', error); return null }
  return aprenderEstilo(data.map((o) => ({
    prendas: (o.outfit_prendas ?? []).map((op) => op.prendas).filter(Boolean),
    peso: pesoPinta(o),
  })))
}

/** Resumen en palabras para la IA y la pantalla, p. ej. "Sueles combinar negro con camel…". */
export function describirEstilo(estilo) {
  if (!estilo?.pintas) return ''
  const pares = Object.entries(estilo.colores).sort((a, b) => b[1] - a[1])
  const gusta = pares.filter(([, v]) => v >= 1).slice(0, 4).map(([k]) => k.replace('|', ' con '))
  const no = pares.filter(([, v]) => v <= -1).slice(-3).map(([k]) => k.replace('|', ' con '))
  const partes = []
  if (gusta.length) partes.push(`Sueles combinar ${gusta.join(', ')}.`)
  if (no.length) partes.push(`No te ha gustado ${no.join(', ')}.`)
  if (estilo.formalidad !== null) {
    const nivel = ['', 'muy casual', 'casual', 'smart casual', 'formal', 'de gala'][Math.round(estilo.formalidad)]
    partes.push(`Tu nivel habitual es ${nivel}.`)
  }
  return partes.join(' ')
}
