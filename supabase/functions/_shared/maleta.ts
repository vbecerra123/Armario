// Maleta para viajes (Fase 16): la menor cantidad de prendas que da para todos los días del viaje,
// con las mismas reglas de Hoy (generarCombinaciones). Código puro, probado en maleta_test.ts.
import type { Clima } from './clima.ts'
import { generarCombinaciones, type Prenda } from './motor.ts'
import { condicionesDeClima, PLANES } from './planes.ts'

export interface DiaViaje { fecha: string; plan?: string | null; clima: Clima | null; aproximado?: boolean }
export interface OpcionesMaleta { lavadora?: boolean; mano?: boolean; coloresEvitar?: string[] }
export interface DiaMaleta { fecha: string; plan: string | null; prendas: string[]; temp_min?: number; temp_max?: number; lluvia?: number; aproximado?: boolean }
export interface ResultadoMaleta { prendas: string[]; dias: DiaMaleta[]; avisos: string[] }

/** Cuántas veces se puede repetir una prenda en el viaje (más si hay lavadora). Calzado y abrigo, sin tope de usos. */
export function maxUsos(grupo: string, lavadora: boolean): number {
  if (grupo === 'superior' || grupo === 'completo') return lavadora ? 3 : 2
  if (grupo === 'inferior') return lavadora ? 5 : 3
  if (grupo === 'deporte' || grupo === 'pijama') return lavadora ? 3 : 2
  return 99
}

/** Cuántos pares de zapatos y cuántos abrigos distintos caben (con equipaje de mano, menos). */
export function maxDistintos(grupo: string, mano: boolean): number {
  if (grupo === 'calzado') return mano ? 1 : 3
  if (grupo === 'abrigo') return mano ? 1 : 2
  return 99
}

const nombreDia = (f: string) =>
  new Date(`${f}T12:00:00Z`).toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', timeZone: 'UTC' })

export function capsulaMaleta(armario: Prenda[], dias: DiaViaje[], op: OpcionesMaleta = {}): ResultadoMaleta {
  const lavadora = !!op.lavadora, mano = !!op.mano
  const disponibles = armario.filter((p) => p.estado === 'disponible')
  const porId = new Map(disponibles.map((p) => [p.id, p]))
  const usos = new Map<string, number>()
  const elegidas = new Set<string>()
  const distintos = (grupo: string) => [...elegidas].filter((id) => porId.get(id)?.grupo === grupo).length
  const resultado: DiaMaleta[] = []
  const avisos: string[] = []

  for (const d of dias) {
    const [ocasion, formalidad] = (d.plan && PLANES[d.plan]) || PLANES['Día normal']
    const { temperatura, probLluvia } = condicionesDeClima(d.clima, false)
    // Fuera lo que ya llegó a su tope de usos, y los zapatos o abrigos nuevos si ya no caben.
    const permitido = disponibles.filter((p) => {
      if ((usos.get(p.id) ?? 0) >= maxUsos(p.grupo, lavadora)) return false
      if (!elegidas.has(p.id) && distintos(p.grupo) >= maxDistintos(p.grupo, mano)) return false
      return true
    })
    const candidatos = generarCombinaciones(permitido, {
      ocasion, formalidad, temperatura, probLluvia, cantidad: 25, coloresEvitar: op.coloresEvitar ?? [], fecha: d.fecha,
    })
    // Premia reutilizar lo que ya va en la maleta y castiga sumar prendas nuevas.
    let mejor = null as null | { ids: string[]; valor: number }
    for (const c of candidatos) {
      const ids = c.prendas.map((p) => p.id)
      const repetidas = ids.filter((id) => elegidas.has(id)).length
      const valor = c.puntaje + 1.2 * repetidas - 0.8 * (ids.length - repetidas)
      if (!mejor || valor > mejor.valor) mejor = { ids, valor }
    }
    const fila: DiaMaleta = {
      fecha: d.fecha, plan: d.plan ?? null, prendas: mejor?.ids ?? [], aproximado: d.aproximado,
      temp_min: d.clima?.temp_min, temp_max: d.clima?.temp_max, lluvia: d.clima?.lluvia_prob,
    }
    if (!mejor) avisos.push(`No encontré una pinta completa para el ${nombreDia(d.fecha)}: revisa que tengas arriba, abajo y calzado disponibles.`)
    for (const id of fila.prendas) { elegidas.add(id); usos.set(id, (usos.get(id) ?? 0) + 1) }
    resultado.push(fila)

    if (probLluvia >= 50) {
      const contraLluvia = fila.prendas.map((id) => porId.get(id)).find((p) => p?.apta_lluvia)
      avisos.push(contraLluvia
        ? `Llueve el ${nombreDia(d.fecha)}: va tu ${contraLluvia.nombre.toLowerCase()}.`
        : `Llueve el ${nombreDia(d.fecha)} y en la maleta no hay nada para la lluvia.`)
    }
    if (d.clima && d.clima.temp_min < 10) avisos.push(`El ${nombreDia(d.fecha)} baja a ${Math.round(d.clima.temp_min)}°: lleva una capa abrigada.`)
  }
  return { prendas: [...elegidas], dias: resultado, avisos: [...new Set(avisos)].slice(0, 30) }
}