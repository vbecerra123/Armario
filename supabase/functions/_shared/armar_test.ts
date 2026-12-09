// Pruebas de armar.ts (copia de ordenar() y analizar() de docs/armar.js).
// Ejecutar: npx -y deno@2.9.6 test supabase/functions/_shared/armar_test.ts
import { analizar, ordenar, preguntaOpinion } from './armar.ts'
import type { Prenda } from './motor.ts'
import type { Clima } from './clima.ts'

function assert(cond: unknown, msg: string) {
  if (!cond) throw new Error(msg)
}

let n = 0
const p = (nombre: string, grupo: Prenda['grupo'], colores: string[], extra: Partial<Prenda> = {}): Prenda => ({
  id: `p${++n}`, nombre, categoria: grupo, grupo, colores, estampado: 'liso', formalidad: 2, calidez: 3, apta_lluvia: false,
  estado: 'disponible', favorita: false, veces_usada: 0, ultimo_uso: null, ocasiones: [], foto_path: null, ...extra,
})

const camisaAzul = p('Camisa azul', 'superior', ['azul'])
const jeanAzul = p('Jean', 'inferior', ['denim'])
const faldaRoja = p('Falda roja', 'inferior', ['rojo'])
const pantalonBeige = p('Pantalón beige', 'inferior', ['beige'])
const tenis = p('Tenis', 'calzado', ['blanco'], { apta_lluvia: false })
const botas = p('Botas', 'calzado', ['negro'], { apta_lluvia: true })

Deno.test('sin nada elegido no marca "Combina" y prioriza favoritas', () => {
  const fav = p('Fav', 'inferior', ['gris'], { favorita: true })
  const r = ordenar([jeanAzul, fav], [], {})
  assert(r[0].prenda.id === fav.id, 'la favorita va primero')
  assert(r.every((o) => !o.combina), 'sin elección no hay "Combina"')
})

Deno.test('con algo elegido, lo que combina va primero y se marca', () => {
  const r = ordenar([faldaRoja, pantalonBeige, jeanAzul], [camisaAzul], {})
  assert(r[0].prenda.id !== faldaRoja.id, 'rojo con azul no va primero')
  assert(r.some((o) => o.combina), 'algo combina')
  assert(r.find((o) => o.prenda.id === faldaRoja.id)!.combina === false, 'la falda roja no combina')
})

Deno.test('el plan castiga lo que se aleja de su formalidad', () => {
  const formal = p('Formal', 'inferior', ['negro'], { formalidad: 4 })
  const casual = p('Casual', 'inferior', ['negro'], { formalidad: 1 })
  assert(ordenar([casual, formal], [], { objetivo: 4 })[0].prenda.id === formal.id, 'oficina: el formal primero')
})

const clima: Clima = {
  ciudad: 'Bogotá', fecha: '2026-12-08', temp_min: 9, temp_max: 19, lluvia_prob: 80,
  franjas: [
    { franja: 'mañana', temp_min: 9, temp_max: 15, lluvia_prob: 20 },
    { franja: 'tarde', temp_min: 14, temp_max: 19, lluvia_prob: 80 },
    { franja: 'noche', temp_min: 8, temp_max: 12, lluvia_prob: 90 },
  ],
}

Deno.test('analisis: frío, lluvia y sin zapatos', () => {
  const notas = analizar([camisaAzul, jeanAzul], { nombreDia: 'hoy', clima })
  assert(notas.some((t) => t.startsWith('🥶 Podría darte frío: hoy la mínima es 9°C. Agrega un abrigo')), 'avisa frío')
  assert(notas.some((t) => t === '☔ Hay 80% de probabilidad de lluvia y nada de esto es para lluvia.'), 'avisa lluvia')
  assert(notas.includes('👟 No elegiste zapatos.'), 'avisa zapatos')
})

Deno.test('analisis: choque de colores, color a evitar y calzado de lluvia', () => {
  const rosada = p('Blusa rosada', 'superior', ['rosado'])
  const notas = analizar([rosada, faldaRoja, botas], { nombreDia: 'hoy', clima, coloresEvitar: ['rojo'] })
  assert(notas[0] === '⚠️ Ojo con los colores: rosado con rojo suelen chocar.', `choque: ${notas[0]}`)
  assert(notas.includes('🙅 Incluye rojo, que marcaste como color a evitar.'), 'color a evitar')
  assert(notas.includes('☔ Hay 80% de lluvia y llevas algo que la aguanta.'), 'botas para lluvia')
})

Deno.test('analisis: plan y nivel', () => {
  const notas = analizar([camisaAzul, jeanAzul, tenis], { nombreDia: 'hoy', objetivo: 4, textoPlan: 'oficina' })
  assert(notas.includes('👔 Nivel: casual.'), 'nivel')
  assert(notas.includes('📌 Para oficina quizá convenga algo un poco más formal.'), 'plan')
})

Deno.test('pregunta para la IA incluye las prendas y el clima', () => {
  const t = preguntaOpinion([camisaAzul, jeanAzul], { nombreDia: 'hoy', clima })
  assert(t.includes('- Arriba: Camisa azul (superior; colores: azul;'), 'describe la prenda')
  assert(t.includes('Clima de hoy en Bogotá: 9–19°C, lluvia hasta 80%.'), 'incluye el clima')
})
