// Estilo aprendido de las pintas de la persona, del lado del servidor.
// Mismo cálculo que docs/lib/estilo.js (pesoPinta y cargarEstilo): si cambias los pesos aquí, cámbialos allá.
// Solo imports relativos (regla de _shared).
import { aprenderEstilo, type Estilo } from './motor.ts'

export interface PintaHistorial {
  favorito?: boolean
  origen?: string
  usos?: unknown[] | null
  sugerencias?: { estado: string }[] | null
}

/** Peso de una pinta según su historial: puesta (+1 por vez, hasta 3), favorita (+1,5), armada por ella (+0,5), cada rechazo −1,5. */
export function pesoPinta(o: PintaHistorial): number {
  const usos = o.usos?.length ?? 0
  const rechazos = (o.sugerencias ?? []).filter((s) => s.estado === 'rechazada').length
  return Math.min(usos, 3) + (o.favorito ? 1.5 : 0) + (o.origen === 'manual' ? 0.5 : 0) - rechazos * 1.5
}

/** describirEstilo() de docs/lib/estilo.js: "Sueles combinar negro con camel…". Vacío si no hay historial. */
export function describirEstilo(estilo: Estilo | null | undefined): string {
  if (!estilo?.pintas) return ''
  const pares = Object.entries(estilo.colores).sort((a, b) => b[1] - a[1])
  const gusta = pares.filter(([, v]) => v >= 1).slice(0, 4).map(([k]) => k.replace('|', ' con '))
  const no = pares.filter(([, v]) => v <= -1).slice(-3).map(([k]) => k.replace('|', ' con '))
  const partes: string[] = []
  if (gusta.length) partes.push(`Sueles combinar ${gusta.join(', ')}.`)
  if (no.length) partes.push(`No te ha gustado ${no.join(', ')}.`)
  if (estilo.formalidad !== null) {
    const nivel = ['', 'muy casual', 'casual', 'smart casual', 'formal', 'de gala'][Math.round(estilo.formalidad)]
    partes.push(`Tu nivel habitual es ${nivel}.`)
  }
  return partes.join(' ')
}

type PrendaEstilo = { id: string; colores: string[]; formalidad: number }
type Fila = PintaHistorial & { outfit_prendas?: { prendas: PrendaEstilo | null }[] | null }

// deno-lint-ignore no-explicit-any
type ClienteSupabase = any

/**
 * Lee las últimas 300 pintas (con sus prendas) y aprende el estilo. Usa el cliente con la sesión de la persona,
 * así RLS limita a sus propias pintas. Si falla, devuelve null (el motor usa solo reglas).
 */
export async function cargarEstilo(supabase: ClienteSupabase): Promise<Estilo | null> {
  const { data, error } = await supabase.from('outfits')
    .select('id, favorito, origen, outfit_prendas(prendas(id, colores, formalidad)), usos(id), sugerencias(estado)')
    .order('creado', { ascending: false }).limit(300)
  if (error || !data) {
    console.warn('No pude cargar el estilo', error)
    return null
  }
  return aprenderEstilo((data as Fila[]).map((o) => ({
    prendas: (o.outfit_prendas ?? []).map((op) => op.prendas).filter((p): p is PrendaEstilo => !!p),
    peso: pesoPinta(o),
  })))
}
