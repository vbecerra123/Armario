// Motor de combinaciones: arma outfits candidatos y les da un puntaje.
// Es código puro (sin base de datos) para poder probarlo y reutilizarlo en la APK.

export type Grupo = 'superior' | 'inferior' | 'completo' | 'abrigo' | 'calzado' | 'accesorio' | 'pijama' | 'deporte'

export interface Prenda {
  id: string
  nombre: string
  categoria: string
  grupo: Grupo
  colores: string[]
  estampado: string
  formalidad: number
  calidez: number
  apta_lluvia: boolean
  estado: string
  favorita: boolean
  veces_usada: number
  ultimo_uso: string | null
  ocasiones: string[]
  foto_drive_id?: string | null
}

export interface Pedido {
  ocasion?: string
  formalidad?: number
  temperatura?: number // °C de referencia (p. ej. la mínima de la franja en que estará fuera)
  probLluvia?: number // 0-100
  incluirPrendaId?: string
  evitarIds?: string[]
  coloresEvitar?: string[]
  cantidad?: number
}

export interface Candidato {
  puntaje: number
  razones: string[]
  prendas: Pick<Prenda, 'id' | 'nombre' | 'categoria' | 'grupo' | 'colores' | 'foto_drive_id'>[]
}

export const NEUTROS = new Set([
  'negro', 'blanco', 'gris', 'beige', 'crema', 'camel', 'azul marino', 'denim', 'café', 'marrón', 'hueso', 'kaki',
])

const par = (a: string, b: string) => [a, b].sort().join('|')
export const ARMONIAS = new Set([
  ['azul', 'blanco'], ['azul', 'beige'], ['verde', 'beige'], ['verde oliva', 'blanco'], ['rojo', 'azul marino'],
  ['rosado', 'gris'], ['mostaza', 'azul marino'], ['vinotinto', 'beige'], ['lila', 'gris'], ['terracota', 'crema'],
  ['verde', 'azul marino'], ['rosado', 'azul'], ['verde oliva', 'mostaza'], ['azul', 'mostaza'], ['vinotinto', 'gris'],
].map(([a, b]) => par(a, b)))
export const CHOQUES = new Set([
  ['rojo', 'rosado'], ['rojo', 'naranja'], ['verde', 'rojo'], ['morado', 'naranja'], ['amarillo', 'rosado'],
  ['vinotinto', 'naranja'],
].map(([a, b]) => par(a, b)))

/** Compatibilidad de color entre dos prendas, aprox. de -2 a +2 */
export function armonia(a: string[], b: string[]): number {
  if (!a.length || !b.length) return 0.5
  let puntos = 0
  for (const x of a) {
    for (const y of b) {
      if (NEUTROS.has(x) || NEUTROS.has(y)) puntos += 1
      else if (x === y) puntos += 0.5
      else if (ARMONIAS.has(par(x, y))) puntos += 2
      else if (CHOQUES.has(par(x, y))) puntos -= 2
      else puntos -= 0.3
    }
  }
  return puntos / (a.length * b.length)
}

/** Cuánto abrigo pide la temperatura, en la misma escala que suma el outfit (base + abrigo) */
export function abrigoNecesario(temp?: number): number | undefined {
  if (temp === undefined || temp === null) return undefined
  if (temp < 10) return 7
  if (temp < 14) return 6
  if (temp < 18) return 5
  if (temp < 22) return 3.5
  return 2
}

function grupoEfectivo(p: Prenda, ocasion?: string): Grupo | null {
  // Para dormir solo cuentan pijamas (y pantuflas como calzado opcional)
  if (ocasion === 'dormir') {
    if (p.grupo === 'pijama') return 'completo'
    if (p.categoria === 'pantuflas') return 'calzado'
    return null
  }
  if (p.categoria === 'pantuflas' && ocasion !== 'casa') return null
  if (p.grupo === 'pijama') return ocasion === 'casa' ? 'completo' : null
  if (p.grupo === 'deporte') return ocasion === 'deporte' ? 'completo' : null
  return p.grupo
}

export function generarCombinaciones(armario: Prenda[], pedido: Pedido = {}): Candidato[] {
  const { ocasion, formalidad, temperatura, probLluvia = 0, incluirPrendaId, cantidad = 5 } = pedido
  const evitar = new Set(pedido.evitarIds ?? [])
  const coloresEvitar = new Set((pedido.coloresEvitar ?? []).map((c) => c.toLowerCase()))
  const necesario = abrigoNecesario(temperatura)

  const por: Record<string, Prenda[]> = { superior: [], inferior: [], completo: [], abrigo: [], calzado: [] }
  for (const p of armario) {
    if (p.estado !== 'disponible' || evitar.has(p.id)) continue
    // colores que la persona evita: fuera, salvo que pida combinar justo esa prenda
    if (p.id !== incluirPrendaId && p.colores.some((c) => coloresEvitar.has(c))) continue
    const g = grupoEfectivo(p, ocasion)
    if (g && por[g]) por[g].push(p)
  }

  const bases: Prenda[][] = []
  for (const s of por.superior) for (const i of por.inferior) bases.push([s, i])
  for (const c of por.completo) bases.push([c])
  const sinZapatoOk = ocasion === 'dormir' || ocasion === 'casa'
  const calzados: (Prenda | null)[] = por.calzado.length ? (sinZapatoOk ? [null, ...por.calzado] : por.calzado) : [null]
  const abrigos: (Prenda | null)[] = ocasion === 'dormir' ? [null] : [null, ...por.abrigo]

  const candidatos: Candidato[] = []
  for (const base of bases) {
    for (const zapato of calzados) {
      for (const abrigo of abrigos) {
        const piezas = [...base, abrigo, zapato].filter(Boolean) as Prenda[]
        if (incluirPrendaId && !piezas.some((p) => p.id === incluirPrendaId)) continue
        const razones: string[] = []

        // color
        let sumaColor = 0, pares = 0
        for (let i = 0; i < piezas.length; i++) {
          for (let j = i + 1; j < piezas.length; j++) {
            sumaColor += armonia(piezas[i].colores, piezas[j].colores); pares++
          }
        }
        const color = pares ? sumaColor / pares : 0
        if (color >= 1) razones.push('colores que combinan')

        // formalidad
        const forms = piezas.map((p) => p.formalidad)
        const media = forms.reduce((a, b) => a + b, 0) / forms.length
        const coherencia = -(Math.max(...forms) - Math.min(...forms)) * 0.6
        const objetivo = formalidad ? -Math.abs(media - formalidad) * 0.8 : 0

        // estampados: máximo uno protagonista
        const estampados = piezas.filter((p) => p.estampado && p.estampado !== 'liso').length
        if (estampados > 1) continue // regla dura: mejor menos opciones que dos estampados peleando
        const estampado = estampados === 1 ? 0.5 : 0
        if (estampados === 1) razones.push('un solo estampado protagonista')

        // temperatura (calidez de la base + 70% de la del abrigo)
        let clima = 0
        const baseCalidez = Math.max(...base.map((p) => p.calidez))
        const total = baseCalidez + (abrigo ? abrigo.calidez * 0.7 : 0)
        if (necesario !== undefined) {
          clima = -Math.abs(total - necesario) * 0.6
          if (Math.abs(total - necesario) <= 1) razones.push(`abrigo adecuado para ${temperatura}°C`)
        } else if (abrigo) {
          clima = -0.3 // sin dato de clima, no añadir capas de más
        }

        // lluvia
        let lluvia = 0
        if (probLluvia >= 50) {
          if (zapato?.apta_lluvia) { lluvia += 0.8; razones.push('calzado apto para lluvia') }
          else if (zapato && ['sandalias', 'tacones'].includes(zapato.categoria)) lluvia -= 1
          if (abrigo?.apta_lluvia) { lluvia += 0.8; razones.push('abrigo que aguanta lluvia') }
        }

        // ocasión
        let occ = 0
        if (ocasion) {
          for (const p of piezas) {
            if (p.ocasiones.includes(ocasion)) occ += 0.7
            else if (p.ocasiones.length) occ -= 0.3
          }
          if (occ > 0) razones.push(`apto para ${ocasion}`)
        }

        // gustos y rotación
        const gustos = 0.3 * piezas.filter((p) => p.favorita).length
        const rotacion = -0.05 * piezas.reduce((a, p) => a + p.veces_usada, 0)
        const sinZapato = zapato || sinZapatoOk ? 0 : -3

        const puntaje = color * 1.5 + coherencia + objetivo + estampado + clima + lluvia + occ + gustos + rotacion + sinZapato
        candidatos.push({
          puntaje: Math.round(puntaje * 100) / 100,
          razones,
          prendas: piezas.map(({ id, nombre, categoria, grupo, colores, foto_drive_id }) =>
            ({ id, nombre, categoria, grupo, colores, foto_drive_id })),
        })
      }
    }
  }

  candidatos.sort((a, b) => b.puntaje - a.puntaje)

  // diversidad: no repetir la misma base (superior+inferior o vestido) en el top
  const vistos = new Set<string>()
  const elegidos: Candidato[] = []
  for (const c of candidatos) {
    const clave = c.prendas.filter((p) => !['calzado', 'abrigo'].includes(p.grupo)).map((p) => p.id).sort().join('+')
    if (vistos.has(clave)) continue
    vistos.add(clave)
    elegidos.push(c)
    if (elegidos.length >= cantidad) break
  }
  return elegidos
}
