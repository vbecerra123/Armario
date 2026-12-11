// "¿Me lo compro?" (Fase 13): con cuántas prendas tuyas combina una prenda que viste en una tienda,
// si ya tienes algo parecido y un veredicto corto. Código puro (sin base de datos), probado en compras_test.ts.
import { armonia, generarCombinaciones, NEUTROS, type Candidato, type Grupo, type Prenda } from './motor.ts'

/** La prenda de la tienda, con los datos que devolvió analizar-prenda (o que escribió la persona). */
export interface Candidata {
  nombre?: string
  categoria: string
  grupo: Grupo
  colores: string[]
  estampado?: string
  formalidad?: number
  calidez?: number
  apta_lluvia?: boolean
}

export type Veredicto = 'buena' | 'piensalo' | 'ya_tienes'

export interface EvaluacionCompra {
  combina_con: number
  posibles: number
  mejores: Candidato[]
  parecidas: Pick<Prenda, 'id' | 'nombre' | 'categoria' | 'colores' | 'foto_path'>[]
  veredicto: Veredicto
  razones: string[]
}

export const ID_CANDIDATA = 'candidata'

/** Con qué grupos se arma una pinta para cada grupo. */
const COMPLEMENTOS: Record<string, Grupo[]> = {
  superior: ['inferior', 'calzado', 'abrigo'],
  inferior: ['superior', 'calzado', 'abrigo'],
  completo: ['calzado', 'abrigo'],
  abrigo: ['superior', 'inferior', 'completo'],
  calzado: ['superior', 'inferior', 'completo'],
  accesorio: ['superior', 'inferior', 'completo'],
  deporte: ['deporte', 'calzado'],
  pijama: ['pijama'],
}

export function aPrenda(c: Candidata): Prenda {
  return {
    id: ID_CANDIDATA,
    nombre: c.nombre?.trim() || c.categoria,
    categoria: c.categoria,
    grupo: c.grupo,
    colores: c.colores.map((x) => x.toLowerCase().trim()).filter(Boolean),
    estampado: c.estampado || 'liso',
    formalidad: Math.min(5, Math.max(1, Math.round(c.formalidad ?? 2))),
    calidez: Math.min(5, Math.max(1, Math.round(c.calidez ?? 3))),
    apta_lluvia: !!c.apta_lluvia,
    estado: 'disponible',
    favorita: false,
    veces_usada: 0,
    ultimo_uso: null,
    ocasiones: [],
    foto_path: null,
  }
}

/** Dos prendas se pueden llevar juntas: colores que no chocan, formalidad parecida y no dos estampados. */
export function compatibles(a: Prenda, b: Prenda): boolean {
  const estampadas = [a, b].filter((p) => p.estampado && p.estampado !== 'liso').length
  return armonia(a.colores, b.colores) >= 0 && Math.abs(a.formalidad - b.formalidad) <= 1 && estampadas < 2
}

/** Las prendas del armario (no archivadas) de los grupos que completan a [p] y que combinan con ella. */
export function combinaCon(p: Prenda, armario: Prenda[]): { combina: Prenda[]; posibles: number } {
  const grupos = new Set(COMPLEMENTOS[p.grupo] ?? [])
  const candidatas = armario.filter((q) => q.id !== p.id && q.estado !== 'archivada' && grupos.has(q.grupo))
  return { combina: candidatas.filter((q) => compatibles(p, q)), posibles: candidatas.length }
}

const principal = (p: Pick<Prenda, 'colores'>) => p.colores[0] ?? ''

/** Ya tienes algo así: misma categoría (o mismo grupo y formalidad parecida), mismo color principal y mismo estampado. */
export function parecidas(c: Prenda, armario: Prenda[]): Prenda[] {
  return armario
    .filter((q) => q.estado !== 'archivada' && q.grupo === c.grupo)
    .map((q) => {
      let s = 0
      if (q.categoria === c.categoria) s += 2
      else if (Math.abs(q.formalidad - c.formalidad) <= 1) s += 0.5
      if (principal(q) && principal(q) === principal(c)) s += 2
      else if (NEUTROS.has(principal(q)) && NEUTROS.has(principal(c))) s += 0.5
      if ((q.estampado || 'liso') === (c.estampado || 'liso')) s += 1
      return { q, s }
    })
    .filter(({ s }) => s >= 4.5)
    .sort((a, b) => b.s - a.s)
    .slice(0, 5)
    .map(({ q }) => q)
}

export function evaluarCompra(armario: Prenda[], candidata: Candidata, ctx: { coloresEvitar?: string[] } = {}): EvaluacionCompra {
  const c = aPrenda(candidata)
  const { combina, posibles } = combinaCon(c, armario)
  const parecidasLista = parecidas(c, armario)
  // Las 3 mejores pintas que la incluyen (las mismas reglas de Hoy). Accesorios: el motor no los arma.
  const mejores = c.grupo === 'accesorio' ? [] : generarCombinaciones([...armario, c], {
    incluirPrendaId: ID_CANDIDATA, cantidad: 3, coloresEvitar: ctx.coloresEvitar ?? [],
  })

  const razones: string[] = []
  let veredicto: Veredicto
  if (parecidasLista.length) {
    veredicto = 'ya_tienes'
    razones.push(parecidasLista.length === 1
      ? `Ya tienes "${parecidasLista[0].nombre}", muy parecida.`
      : `Ya tienes ${parecidasLista.length} prendas muy parecidas.`)
  } else if (combina.length >= 6 || (posibles > 0 && combina.length / posibles >= 0.5 && combina.length >= 3)) {
    veredicto = 'buena'
    razones.push(`Combina con ${combina.length} ${combina.length === 1 ? 'cosa tuya' : 'cosas tuyas'} y no tienes nada igual.`)
  } else {
    veredicto = 'piensalo'
    razones.push(posibles === 0
      ? 'Todavía no tienes con qué combinarla.'
      : `Solo combina con ${combina.length} de ${posibles} prendas que podrían acompañarla.`)
  }
  if (c.colores.some((x) => (ctx.coloresEvitar ?? []).includes(x))) razones.push('Tiene un color que dijiste que prefieres evitar.')
  if (NEUTROS.has(principal(c))) razones.push('Es de un color neutro: combina con casi todo.')

  return {
    combina_con: combina.length,
    posibles,
    mejores,
    parecidas: parecidasLista.map(({ id, nombre, categoria, colores, foto_path }) => ({ id, nombre, categoria, colores, foto_path })),
    veredicto,
    razones,
  }
}