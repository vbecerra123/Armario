import { assert, assertEquals } from 'jsr:@std/assert@1.0.13'
import type { Clima } from './clima.ts'
import type { Prenda } from './motor.ts'
import { capsulaMaleta, maxDistintos } from './maleta.ts'

const p = (id: string, extra: Partial<Prenda>): Prenda => ({
  id, nombre: id, categoria: 'camiseta', grupo: 'superior', colores: ['blanco'], estampado: 'liso', formalidad: 2, calidez: 2,
  apta_lluvia: false, estado: 'disponible', favorita: false, veces_usada: 0, ultimo_uso: null, ocasiones: [], foto_path: null, ...extra,
})
const clima = (fecha: string, min: number, lluvia: number): Clima => ({
  ciudad: 'Cartagena', fecha, temp_min: min, temp_max: min + 8, lluvia_prob: lluvia,
  franjas: [{ franja: 'mañana', temp_min: min, temp_max: min + 6, lluvia_prob: lluvia }, { franja: 'tarde', temp_min: min + 4, temp_max: min + 8, lluvia_prob: lluvia }],
})

const armario: Prenda[] = [
  p('camiseta-blanca', {}), p('camiseta-negra', { colores: ['negro'] }), p('camisa-azul', { categoria: 'camisa', colores: ['azul'] }),
  p('camiseta-gris', { colores: ['gris'] }),
  p('jean', { categoria: 'jean', grupo: 'inferior', colores: ['denim'] }),
  p('bermuda', { categoria: 'bermuda', grupo: 'inferior', colores: ['beige'] }),
  p('tenis', { categoria: 'tenis', grupo: 'calzado', colores: ['blanco'] }),
  p('sandalias', { categoria: 'sandalias', grupo: 'calzado', colores: ['café'] }),
  p('botas', { categoria: 'botas', grupo: 'calzado', colores: ['negro'], apta_lluvia: true }),
  p('mocasines', { categoria: 'mocasines', grupo: 'calzado', colores: ['café'], formalidad: 3 }),
  p('impermeable', { categoria: 'impermeable', grupo: 'abrigo', colores: ['negro'], apta_lluvia: true }),
]
const cinco = ['2026-12-20', '2026-12-21', '2026-12-22', '2026-12-23', '2026-12-24']

Deno.test('5 días templados: menos prendas que 5 pintas completas y máximo 3 pares de zapatos', () => {
  const r = capsulaMaleta(armario, cinco.map((f) => ({ fecha: f, plan: 'Día normal', clima: clima(f, 20, 10) })))
  assertEquals(r.dias.length, 5)
  assert(r.dias.every((d) => d.prendas.length > 0), 'todos los días tienen pinta')
  assert(r.prendas.length < 15, `menos de 15 prendas (fueron ${r.prendas.length})`)
  const zapatos = r.prendas.filter((id) => armario.find((x) => x.id === id)?.grupo === 'calzado').length
  assert(zapatos <= maxDistintos('calzado', false))
})

Deno.test('un día con lluvia lleva algo apto para lluvia y lo avisa', () => {
  const dias = cinco.slice(0, 2).map((f, i) => ({ fecha: f, plan: 'Día normal', clima: clima(f, 16, i === 1 ? 90 : 5) }))
  const r = capsulaMaleta(armario, dias)
  const ids = new Set(r.dias[1].prendas)
  assert(armario.some((x) => ids.has(x.id) && x.apta_lluvia), 'el día de lluvia tiene algo apto para lluvia')
  assert(r.avisos.some((a) => a.startsWith('Llueve')))
})

Deno.test('con equipaje de mano, un solo par de zapatos', () => {
  const r = capsulaMaleta(armario, cinco.map((f) => ({ fecha: f, plan: 'Día normal', clima: clima(f, 22, 0) })), { mano: true })
  const zapatos = r.prendas.filter((id) => armario.find((x) => x.id === id)?.grupo === 'calzado').length
  assertEquals(zapatos, 1)
})

Deno.test('sin ropa suficiente no falla: avisa', () => {
  const r = capsulaMaleta([armario[0]], [{ fecha: cinco[0], plan: 'Día normal', clima: null }])
  assertEquals(r.dias[0].prendas, [])
  assert(r.avisos.length > 0)
})