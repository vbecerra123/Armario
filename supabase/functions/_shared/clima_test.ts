import { indicesPronosticables } from './clima.ts'

function igual(real: unknown, esperado: unknown, mensaje: string) {
  if (JSON.stringify(real) !== JSON.stringify(esperado)) {
    throw new Error(`${mensaje}: esperaba ${JSON.stringify(esperado)}, llegó ${JSON.stringify(real)}`)
  }
}

Deno.test('para hoy solo usa horas actuales y futuras', () => {
  const tiempos = [
    '2026-12-08T12:00', '2026-12-08T13:00', '2026-12-08T14:00',
    '2026-12-08T15:00', '2026-12-09T00:00',
  ]
  igual(indicesPronosticables(tiempos, '2026-12-08', '2026-12-08T14:00'), [2, 3], 'horas de hoy')
})

Deno.test('para otros días conserva todas las horas del día', () => {
  const tiempos = ['2026-12-08T23:00', '2026-12-09T00:00', '2026-12-09T01:00']
  igual(indicesPronosticables(tiempos, '2026-12-09', '2026-12-08T22:00'), [1, 2], 'horas del día futuro')
  igual(indicesPronosticables(tiempos, '2026-12-08', '2026-12-09T01:00'), [0], 'horas del día pasado')
})
