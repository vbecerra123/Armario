import { generarCombinaciones, type Prenda } from './motor.ts'

function assert(condicion: unknown, mensaje: string) {
  if (!condicion) throw new Error(mensaje)
}

let siguienteId = 0
const prenda = (
  nombre: string,
  grupo: Prenda['grupo'],
  calidez: number,
  extra: Partial<Prenda> = {},
): Prenda => ({
  id: `prenda-${++siguienteId}`,
  nombre,
  categoria: nombre.toLowerCase(),
  grupo,
  colores: ['negro'],
  estampado: 'liso',
  formalidad: 2,
  calidez,
  apta_lluvia: false,
  estado: 'disponible',
  favorita: false,
  veces_usada: 0,
  ultimo_uso: null,
  ocasiones: [],
  ...extra,
})

const armario = [
  prenda('Buzo abrigado', 'superior', 4),
  prenda('Camiseta', 'superior', 1),
  prenda('Pantalón', 'inferior', 2),
  prenda('Zapatos', 'calzado', 2),
  prenda('Chaqueta', 'abrigo', 5),
  prenda('Impermeable', 'abrigo', 3, { apta_lluvia: true }),
]

Deno.test('evita sumar una chaqueta a una prenda cálida en clima templado', () => {
  const candidatos = generarCombinaciones(armario, { temperatura: 14, probLluvia: 10, cantidad: 20 })
  assert(candidatos.some((c) => c.prendas.some((p) => p.nombre === 'Buzo abrigado')), 'conserva opciones con el buzo')
  assert(
    candidatos.every((c) => !(c.prendas.some((p) => p.nombre === 'Buzo abrigado') && c.prendas.some((p) => p.nombre === 'Chaqueta'))),
    'no combina buzo cálido y chaqueta en clima templado',
  )
})

Deno.test('permite una capa exterior cálida con frío o impermeable con lluvia', () => {
  const frio = generarCombinaciones(armario, { temperatura: 8, probLluvia: 10, cantidad: 20 })
  const lluvia = generarCombinaciones(armario, { temperatura: 14, probLluvia: 70, cantidad: 20 })
  assert(
    frio.some((c) => c.prendas.some((p) => p.nombre === 'Buzo abrigado') && c.prendas.some((p) => p.nombre === 'Chaqueta')),
    'permite capas cuando hace frío',
  )
  assert(
    lluvia.some((c) => c.prendas.some((p) => p.nombre === 'Buzo abrigado') && c.prendas.some((p) => p.nombre === 'Impermeable')),
    'permite impermeable con lluvia probable',
  )
})

Deno.test('reparte las propuestas entre más prendas del armario', () => {
  const tops = Array.from({ length: 4 }, (_, i) => prenda(`Top ${i}`, 'superior', 2))
  const bottoms = Array.from({ length: 4 }, (_, i) => prenda(`Pantalón ${i}`, 'inferior', 2))
  const candidatos = generarCombinaciones([...tops, ...bottoms], { cantidad: 8 })
  const repetidas = new Map<string, number>()
  for (const c of candidatos) for (const p of c.prendas) {
    repetidas.set(p.id, (repetidas.get(p.id) ?? 0) + 1)
  }
  assert(candidatos.length === 8, 'conserva el número de propuestas disponibles')
  assert(tops.every((p) => repetidas.has(p.id)), 'incluye los cuatro tops')
  assert(tops.every((p) => (repetidas.get(p.id) ?? 0) <= 3), 'no muestra siempre el mismo top')
})

Deno.test('da preferencia a prendas que no se usaron recientemente', () => {
  const usada = prenda('Top usado ayer', 'superior', 2, { ultimo_uso: '2026-12-09' })
  const descansada = prenda('Top descansado', 'superior', 2)
  const pantalon = prenda('Pantalón', 'inferior', 2)
  const candidato = generarCombinaciones([usada, descansada, pantalon], {
    fecha: '2026-12-10', cantidad: 1,
  })[0]
  assert(candidato.prendas.some((p) => p.id === descansada.id), 'elige la prenda menos reciente')
})
