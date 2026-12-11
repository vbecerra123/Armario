import { assert, assertEquals } from 'jsr:@std/assert@1.0.13'
import type { Prenda } from './motor.ts'
import { evaluarCompra, parecidas, aPrenda } from './compras.ts'
import { huecos } from './huecos.ts'

const prenda = (id: string, extra: Partial<Prenda>): Prenda => ({
  id, nombre: id, categoria: 'camiseta', grupo: 'superior', colores: ['blanco'], estampado: 'liso', formalidad: 2, calidez: 2,
  apta_lluvia: false, estado: 'disponible', favorita: false, veces_usada: 0, ultimo_uso: null, ocasiones: [], foto_path: null, ...extra,
})

const armario: Prenda[] = [
  prenda('camisa-blanca', { categoria: 'camisa', colores: ['blanco'] }),
  prenda('camiseta-negra', { colores: ['negro'] }),
  prenda('jean', { categoria: 'jean', grupo: 'inferior', colores: ['denim'] }),
  prenda('pantalon-beige', { categoria: 'pantalón', grupo: 'inferior', colores: ['beige'] }),
  prenda('tenis', { categoria: 'tenis', grupo: 'calzado', colores: ['blanco'] }),
  prenda('botas', { categoria: 'botas', grupo: 'calzado', colores: ['café'], apta_lluvia: true }),
]

Deno.test('una prenda casi igual a una que ya tienes: "ya tienes algo así"', () => {
  const r = evaluarCompra(armario, { categoria: 'camiseta', grupo: 'superior', colores: ['negro'] })
  assertEquals(r.veredicto, 'ya_tienes')
  assertEquals(r.parecidas[0].id, 'camiseta-negra')
})

Deno.test('un color nuevo que combina con lo de abajo y los zapatos: buena compra', () => {
  const r = evaluarCompra(armario, { categoria: 'camisa', grupo: 'superior', colores: ['azul'] })
  assertEquals(r.veredicto, 'buena')
  assert(r.combina_con >= 3)
  assert(r.mejores.length > 0, 'arma pintas con la prenda nueva')
  assert(r.mejores.every((c) => c.prendas.some((p) => p.id === 'candidata')))
})

Deno.test('una prenda muy formal en un armario casual: piénsalo', () => {
  const r = evaluarCompra(armario, { categoria: 'blazer', grupo: 'abrigo', colores: ['naranja'], formalidad: 5, estampado: 'cuadros' })
  assertEquals(r.veredicto, 'piensalo')
})

Deno.test('parecidas no mezcla grupos', () => {
  assertEquals(parecidas(aPrenda({ categoria: 'tenis', grupo: 'calzado', colores: ['blanco'] }), armario).map((p) => p.id), ['tenis'])
})

Deno.test('huecos: sin abrigos ni nada formal, aparecen; con calzado de lluvia, no', () => {
  const ids = huecos(armario).map((h) => h.id)
  assert(ids.includes('abrigo_frio'))
  assert(ids.includes('formal'))
  assert(!ids.includes('calzado_lluvia'))
  assert(!ids.includes('calzado_neutro'))
})

Deno.test('huecos: con menos de 3 prendas no opina', () => {
  assertEquals(huecos(armario.slice(0, 2)), [])
})