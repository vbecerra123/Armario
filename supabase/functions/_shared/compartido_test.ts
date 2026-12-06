// Pruebas de planes.ts y estilo.ts. Ejecutar: deno test supabase/functions/_shared/compartido_test.ts
import { condicionesDeClima, formalidadSegunAnimo, PLANES } from './planes.ts'
import { pesoPinta } from './estilo.ts'
import type { Clima } from './clima.ts'

function igual(real: unknown, esperado: unknown, msg: string) {
  if (JSON.stringify(real) !== JSON.stringify(esperado)) throw new Error(`${msg}: esperaba ${JSON.stringify(esperado)}, llegó ${JSON.stringify(real)}`)
}

Deno.test('PLANES igual que docs/lib/calendario.js', () => {
  igual(PLANES['Oficina'], ['oficina', 4], 'Oficina')
  igual(PLANES['Día normal'], ['diario', 2], 'Día normal')
  igual(Object.keys(PLANES), ['Universidad', 'Oficina', 'Reunión formal', 'Día normal', 'Cita', 'Fiesta', 'Casa', 'Deporte'], 'claves')
})

Deno.test('el ánimo ajusta la formalidad entre 1 y 5 (docs/hoy.js)', () => {
  igual(formalidadSegunAnimo(4, 'Quiero verme elegante'), 5, 'elegante sube')
  igual(formalidadSegunAnimo(5, 'Quiero verme elegante'), 5, 'tope 5')
  igual(formalidadSegunAnimo(2, 'Quiero ir cómodo/a'), 1, 'cómodo baja')
  igual(formalidadSegunAnimo(1, 'Cansado/a'), 1, 'tope 1')
  igual(formalidadSegunAnimo(3, 'Tranqui'), 3, 'otros no cambian')
  igual(formalidadSegunAnimo(3, null), 3, 'sin ánimo')
})

const clima: Clima = {
  ciudad: 'Bogotá', fecha: '2026-12-05', temp_min: 8, temp_max: 19, lluvia_prob: 70,
  franjas: [
    { franja: 'mañana', temp_min: 9, temp_max: 15, lluvia_prob: 20 },
    { franja: 'tarde', temp_min: 14, temp_max: 19, lluvia_prob: 40 },
    { franja: 'noche', temp_min: 8, temp_max: 12, lluvia_prob: 70 },
  ],
}

Deno.test('la noche solo cuenta si sale de noche', () => {
  igual(condicionesDeClima(clima, false, null), { temperatura: 9, probLluvia: 40 }, 'sin noche')
  igual(condicionesDeClima(clima, true, null), { temperatura: 8, probLluvia: 70 }, 'con noche')
})

Deno.test('"Con frío" resta 3 °C y sin clima no hay temperatura', () => {
  igual(condicionesDeClima(clima, false, 'Con frío'), { temperatura: 6, probLluvia: 40 }, 'con frío')
  igual(condicionesDeClima(null, true, 'Con frío'), { temperatura: undefined, probLluvia: 0 }, 'sin clima')
})

Deno.test('pesoPinta igual que docs/lib/estilo.js', () => {
  igual(pesoPinta({ usos: [1, 2, 3, 4, 5] }), 3, 'usos con tope 3')
  igual(pesoPinta({ favorito: true, origen: 'manual', usos: [1] }), 3, 'favorita + manual + 1 uso')
  igual(pesoPinta({ origen: 'ia', sugerencias: [{ estado: 'rechazada' }, { estado: 'aceptada' }] }), -1.5, 'un rechazo')
})
