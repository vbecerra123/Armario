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
