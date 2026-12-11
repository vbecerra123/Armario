// Lo que le falta al armario (Fase 13): reglas simples y explicables. Código puro, probado en huecos_test.ts.
import { NEUTROS, type Prenda } from './motor.ts'
import { aPrenda, combinaCon, type Candidata } from './compras.ts'

export interface Hueco {
  id: string
  titulo: string
  motivo: string
  /** Nombre sugerido para la lista de deseos. */
  sugerencia: string
  modelo: Candidata
  /** Con cuántas prendas tuyas combinaría la prenda modelo. */
  desbloquea: number
}

interface Regla {
  id: string
  titulo: string
  motivo: string
  sugerencia: string
  modelo: Candidata
  falta: (armario: Prenda[]) => boolean
}

const neutro = (p: Prenda) => NEUTROS.has(p.colores[0] ?? '')
const del = (armario: Prenda[], grupo: string) => armario.filter((p) => p.grupo === grupo)

export const REGLAS: Regla[] = [
  {
    id: 'calzado_neutro', titulo: 'Un zapato neutro', sugerencia: 'Tenis blancos',
    motivo: 'Unos zapatos blancos, negros o beige van con casi todo lo que tienes.',
    modelo: { categoria: 'tenis', grupo: 'calzado', colores: ['blanco'], formalidad: 2, calidez: 2 },
    falta: (a) => !del(a, 'calzado').some(neutro),
  },
  {
    id: 'calzado_lluvia', titulo: 'Calzado para la lluvia', sugerencia: 'Botas impermeables',
    motivo: 'No tienes calzado marcado como apto para lluvia.',
    modelo: { categoria: 'botas', grupo: 'calzado', colores: ['negro'], formalidad: 3, calidez: 3, apta_lluvia: true },
    falta: (a) => !del(a, 'calzado').some((p) => p.apta_lluvia),
  },
  {
    id: 'abrigo_frio', titulo: 'Un abrigo para el frío', sugerencia: 'Chaqueta abrigada',
    motivo: 'Ningún abrigo tuyo abriga mucho (4 o 5) para los días fríos.',
    modelo: { categoria: 'chaqueta', grupo: 'abrigo', colores: ['azul marino'], formalidad: 3, calidez: 4 },
    falta: (a) => !del(a, 'abrigo').some((p) => p.calidez >= 4),
  },
  {
    id: 'abrigo_lluvia', titulo: 'Una capa para la lluvia', sugerencia: 'Chaqueta impermeable',
    motivo: 'No tienes un abrigo que aguante agua.',
    modelo: { categoria: 'impermeable', grupo: 'abrigo', colores: ['negro'], formalidad: 2, calidez: 2, apta_lluvia: true },
    falta: (a) => !del(a, 'abrigo').some((p) => p.apta_lluvia),
  },
  {
    id: 'basico_superior', titulo: 'Un básico de arriba', sugerencia: 'Camiseta blanca lisa',
    motivo: 'Una prenda lisa de color neutro arriba te deja combinar casi todo lo de abajo.',
    modelo: { categoria: 'camiseta', grupo: 'superior', colores: ['blanco'], estampado: 'liso', formalidad: 2, calidez: 2 },
    falta: (a) => !del(a, 'superior').some((p) => neutro(p) && (p.estampado || 'liso') === 'liso'),
  },
  {
    id: 'basico_inferior', titulo: 'Un básico de abajo', sugerencia: 'Jean azul oscuro',
    motivo: 'Un pantalón neutro hace que tus prendas de arriba rindan más.',
    modelo: { categoria: 'jean', grupo: 'inferior', colores: ['denim'], estampado: 'liso', formalidad: 2, calidez: 3 },
    falta: (a) => !del(a, 'inferior').some(neutro),
  },
  {
    id: 'formal', titulo: 'Algo formal', sugerencia: 'Blazer azul marino',
    motivo: 'No tienes prendas de formalidad 4 o 5 para una reunión o una boda.',
    modelo: { categoria: 'blazer', grupo: 'abrigo', colores: ['azul marino'], formalidad: 4, calidez: 3 },
    falta: (a) => !a.some((p) => ['superior', 'inferior', 'completo', 'abrigo'].includes(p.grupo) && p.formalidad >= 4),
  },
]

/** Huecos del armario, del que más combinaciones desbloquea al que menos. Con menos de 3 prendas no se opina. */
export function huecos(armario: Prenda[]): Hueco[] {
  const vigentes = armario.filter((p) => p.estado !== 'archivada')
  if (vigentes.length < 3) return []
  return REGLAS
    .filter((r) => r.falta(vigentes))
    .map((r) => ({
      id: r.id, titulo: r.titulo, motivo: r.motivo, sugerencia: r.sugerencia, modelo: r.modelo,
      desbloquea: combinaCon(aPrenda(r.modelo), vigentes).combina.length,
    }))
    .sort((a, b) => b.desbloquea - a.desbloquea)
}