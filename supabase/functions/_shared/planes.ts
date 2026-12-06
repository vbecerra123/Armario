// Planes del día y cómo el ánimo y el clima cambian lo que se pide al motor.
// Copia fiel de docs/lib/calendario.js (PLANES) y de docs/hoy.js (sugerir): si cambias algo aquí, cámbialo allá.
// Solo imports relativos (regla de _shared).
import type { Clima } from './clima.ts'

/** plan → [ocasión del catálogo, formalidad sugerida]. Igual que PLANES en docs/lib/calendario.js. */
export const PLANES: Record<string, [string, number]> = {
  'Universidad': ['universidad', 2], 'Oficina': ['oficina', 4], 'Reunión formal': ['reunión formal', 4],
  'Día normal': ['diario', 2], 'Cita': ['cita', 3], 'Fiesta': ['fiesta', 4], 'Casa': ['casa', 1], 'Deporte': ['deporte', 1],
}

/** Ánimos de la pantalla Hoy (ANIMOS en docs/hoy.js). */
export const ANIMOS = ['Con energía', 'Tranqui', 'Cansado/a', 'Quiero verme elegante', 'Quiero ir cómodo/a', 'Con frío']

/** El ánimo ajusta la formalidad (docs/hoy.js): elegante +1; cómodo/a o cansado/a −1; siempre entre 1 y 5. */
export function formalidadSegunAnimo(formalidad: number, animo?: string | null): number {
  if (animo === 'Quiero verme elegante') return Math.min(5, formalidad + 1)
  if (animo === 'Quiero ir cómodo/a' || animo === 'Cansado/a') return Math.max(1, formalidad - 1)
  return formalidad
}

/**
 * Temperatura y lluvia de referencia: la más fría y la lluvia máxima de las franjas en que estará fuera
 * (la noche cuenta solo si sale de noche). "Con frío" resta 3 °C, como en docs/hoy.js.
 */
export function condicionesDeClima(clima: Clima | null, saleDeNoche: boolean, animo?: string | null) {
  const franjas = (clima?.franjas ?? []).filter((f) => saleDeNoche || f.franja !== 'noche')
  let temperatura = franjas.length ? Math.min(...franjas.map((f) => f.temp_min)) : undefined
  if (animo === 'Con frío' && temperatura !== undefined) temperatura -= 3
  const probLluvia = franjas.length ? Math.max(...franjas.map((f) => f.lluvia_prob)) : 0
  return { temperatura, probLluvia }
}
