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
