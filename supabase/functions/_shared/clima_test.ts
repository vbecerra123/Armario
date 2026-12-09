import { indicesPronosticables, pronosticoSieteDias } from './clima.ts'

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

Deno.test('pronóstico semanal devuelve cada día con una sola consulta y descarta horas pasadas de hoy', async () => {
  const time: string[] = []
  const temperature_2m: number[] = []
  const precipitation_probability: number[] = []
  for (const dia of ['2026-12-08', '2026-12-09', '2026-12-10']) {
    for (let h = 0; h < 24; h++) {
      time.push(`${dia}T${String(h).padStart(2, '0')}:00`)
      temperature_2m.push(dia === '2026-12-08' && h < 10 ? 5 : h + 10)
      precipitation_probability.push(h === 15 ? 70 : 10)
    }
  }
  const original = globalThis.fetch
  let llamadas = 0
  globalThis.fetch = () => {
    llamadas++
    return Promise.resolve(new Response(JSON.stringify({
      current: { time: '2026-12-08T10:00' },
      hourly: { time, temperature_2m, precipitation_probability },
    })))
  }
  try {
    const semana = await pronosticoSieteDias(4.71, -74.07, 'Bogotá')
    igual(llamadas, 1, 'llamadas a Open-Meteo')
    igual(semana.map((c) => c.fecha), ['2026-12-08', '2026-12-09', '2026-12-10'], 'días')
    igual(semana[0].temp_min, 20, 'mínima de hoy desde la hora actual')
    igual(semana[0].lluvia_prob, 70, 'probabilidad diaria de lluvia')
  } finally {
    globalThis.fetch = original
  }
})
