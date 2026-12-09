// Pruebas del motor y del clima. Ejecutar: deno test supabase/functions/mcp/pruebas_test.ts
import { generarCombinaciones, type Prenda } from '../_shared/motor.ts'
import { pronostico } from '../_shared/clima.ts'

function assert(cond: unknown, msg: string) {
  if (!cond) throw new Error(msg)
}

let n = 0
const p = (nombre: string, categoria: string, grupo: Prenda['grupo'], colores: string[], extra: Partial<Prenda> = {}): Prenda => ({
  id: `p${++n}`, nombre, categoria, grupo, colores, estampado: 'liso', formalidad: 2, calidez: 3, apta_lluvia: false,
  estado: 'disponible', favorita: false, veces_usada: 0, ultimo_uso: null, ocasiones: [], foto_path: null, ...extra,
})

const armario: Prenda[] = [
  p('Camiseta blanca', 'camiseta', 'superior', ['blanco'], { formalidad: 1, calidez: 1, ocasiones: ['diario'] }),
  p('Camisa oxford azul', 'camisa', 'superior', ['azul'], { formalidad: 3, calidez: 2, ocasiones: ['oficina', 'universidad'] }),
  p('Suéter vinotinto', 'suéter', 'superior', ['vinotinto'], { formalidad: 3, calidez: 4 }),
  p('Camisa de flores', 'camisa', 'superior', ['rojo', 'verde'], { estampado: 'flores', calidez: 1 }),
  p('Jean clásico', 'jean', 'inferior', ['denim'], { calidez: 3, ocasiones: ['diario', 'universidad'] }),
  p('Pantalón beige', 'pantalón', 'inferior', ['beige'], { formalidad: 3, ocasiones: ['oficina'] }),
  p('Pantalón cuadros rosado', 'pantalón', 'inferior', ['rosado'], { estampado: 'cuadros' }),
  p('Vestido negro', 'vestido', 'completo', ['negro'], { formalidad: 4, calidez: 2, ocasiones: ['fiesta', 'cita'] }),
  p('Pijama gris', 'pijama', 'pijama', ['gris'], { formalidad: 1 }),
  p('Tenis blancos', 'tenis', 'calzado', ['blanco'], { formalidad: 1 }),
  p('Botines café', 'botines', 'calzado', ['café'], { formalidad: 3, apta_lluvia: true }),
  p('Sandalias', 'sandalias', 'calzado', ['beige'], { formalidad: 2 }),
  p('Impermeable verde oliva', 'impermeable', 'abrigo', ['verde oliva'], { calidez: 3, apta_lluvia: true }),
  p('Abrigo camel', 'abrigo', 'abrigo', ['camel'], { formalidad: 4, calidez: 5, ocasiones: ['oficina'] }),
  p('Blazer azul marino', 'blazer', 'abrigo', ['azul marino'], { formalidad: 4, calidez: 2, estado: 'lavanderia' }),
]
const nombres = (c: { prendas: { nombre: string }[] }) => c.prendas.map((x) => x.nombre).join(' + ')

Deno.test('frío y lluvioso en Bogotá: lleva abrigo y calzado para lluvia', () => {
  const r = generarCombinaciones(armario, { temperatura: 9, probLluvia: 80, cantidad: 3 })
  console.log('\n9°C, 80% lluvia:'); r.forEach((c) => console.log(`  ${c.puntaje}  ${nombres(c)}  [${c.razones.join('; ')}]`))
  assert(r.every((c) => c.prendas.some((x) => x.grupo === 'abrigo')), 'todas deberían tener abrigo')
  assert(r[0].prendas.some((x) => x.nombre === 'Botines café'), 'la mejor debería usar los botines aptos para lluvia')
  assert(r.every((c) => !c.prendas.some((x) => x.nombre === 'Sandalias')), 'nada de sandalias con lluvia')
})

Deno.test('calor: no agrega abrigo', () => {
  const r = generarCombinaciones(armario, { temperatura: 24, probLluvia: 0, cantidad: 3 })
  console.log('\n24°C:'); r.forEach((c) => console.log(`  ${c.puntaje}  ${nombres(c)}`))
  assert(r[0].prendas.every((x) => x.grupo !== 'abrigo'), 'con calor la mejor no lleva abrigo')
})

Deno.test('oficina: prioriza prendas formales y de oficina', () => {
  const r = generarCombinaciones(armario, { ocasion: 'oficina', formalidad: 3, temperatura: 14, cantidad: 3 })
  console.log('\noficina 14°C:'); r.forEach((c) => console.log(`  ${c.puntaje}  ${nombres(c)}`))
  assert(r[0].prendas.some((x) => x.nombre === 'Pantalón beige' || x.nombre === 'Camisa oxford azul'), 'debería usar prendas de oficina')
  assert(r[0].prendas.every((x) => x.nombre !== 'Tenis blancos'), 'tenis no van a la oficina formal')
})

Deno.test('no usa prendas en lavandería ni pijamas fuera de casa', () => {
  const r = generarCombinaciones(armario, { temperatura: 12, cantidad: 10 })
  const todas = r.flatMap((c) => c.prendas.map((x) => x.nombre))
  assert(!todas.includes('Blazer azul marino'), 'el blazer está en lavandería')
  assert(!todas.includes('Pijama gris'), 'pijama no sale a la calle')
})

Deno.test('dormir: propone la pijama', () => {
  const r = generarCombinaciones(armario, { ocasion: 'dormir', cantidad: 1 })
  assert(r[0].prendas.some((x) => x.nombre === 'Pijama gris'), 'debería proponer la pijama')
})

Deno.test('colores que evita y "¿con qué combino esto?"', () => {
  const r = generarCombinaciones(armario, { incluirPrendaId: 'p7', coloresEvitar: ['vinotinto'], cantidad: 3 })
  console.log('\ncon pantalón rosado:'); r.forEach((c) => console.log(`  ${c.puntaje}  ${nombres(c)}`))
  assert(r.every((c) => c.prendas.some((x) => x.id === 'p7')), 'todas incluyen el pantalón pedido')
  assert(r.every((c) => !c.prendas.some((x) => x.nombre === 'Camisa de flores')), 'no mezcla dos estampados')
  assert(!r.some((c) => c.prendas.some((x) => x.nombre === 'Suéter vinotinto')), 'evita el vinotinto')
})

Deno.test('clima: resume las franjas del pronóstico de Open-Meteo', async () => {
  const time: string[] = [], temperature_2m: number[] = [], precipitation_probability: number[] = []
  for (const dia of ['2026-12-04', '2026-12-05']) {
    for (let h = 0; h < 24; h++) {
      time.push(`${dia}T${String(h).padStart(2, '0')}:00`)
      temperature_2m.push(h < 6 ? 7 : h < 12 ? 12 + (h - 6) : h < 18 ? 19 : 11)
      precipitation_probability.push(h >= 14 && h < 18 ? 70 : 10)
    }
  }
  const original = globalThis.fetch
  globalThis.fetch = () => Promise.resolve(new Response(JSON.stringify({
    current: { time: '2026-12-04T00:00' },
    hourly: { time, temperature_2m, precipitation_probability },
  })))
  try {
    const c = await pronostico(4.71, -74.07, 'Bogotá', '2026-12-04')
    console.log('\nclima:', JSON.stringify(c))
    const [m, t, n] = c.franjas
    assert(m.temp_min === 12 && m.temp_max === 17, 'mañana 12-17')
    assert(t.lluvia_prob === 70, 'lluvia en la tarde')
    assert(n.temp_min === 11, 'noche fría')
    assert(c.temp_min === 11 && c.temp_max === 19, 'el resumen del día no incluye la madrugada')
  } finally {
    globalThis.fetch = original
  }
})
