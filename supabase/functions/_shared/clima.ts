// Clima con Open-Meteo (gratis, sin API key).

export interface Franja {
  franja: 'mañana' | 'tarde' | 'noche'
  temp_min: number
  temp_max: number
  lluvia_prob: number
}

export interface Clima {
  ciudad: string
  fecha: string
  temp_min: number
  temp_max: number
  lluvia_prob: number
  franjas: Franja[]
}

interface DatosPronostico {
  tiempos: string[]
  temps: number[]
  lluvias: number[]
  horaActual: string
}

const HORAS: Record<Franja['franja'], [number, number]> = { mañana: [6, 12], tarde: [12, 18], noche: [18, 24] }

/** Índices del día; para hoy excluye las horas que ya terminaron en la zona del pronóstico. */
export function indicesPronosticables(tiempos: string[], fecha: string, horaActual?: string): number[] {
  const horaLimite = horaActual?.slice(0, 10) === fecha ? horaActual : undefined
  return tiempos.map((t, i) => [t, i] as const)
    .filter(([t]) => t.startsWith(fecha) && (!horaLimite || t >= horaLimite))
    .map(([, i]) => i)
}

export async function geocodificar(ciudad: string): Promise<{ nombre: string; lat: number; lon: number } | null> {
  const url = `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(ciudad)}&count=1&language=es&format=json`
  const r = await fetch(url)
  if (!r.ok) return null
  const j = await r.json()
  const g = j.results?.[0]
  return g ? { nombre: `${g.name}${g.country ? ', ' + g.country : ''}`, lat: g.latitude, lon: g.longitude } : null
}

async function cargarDatosPronostico(lat: number, lon: number): Promise<DatosPronostico> {
  const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}` +
    `&current=temperature_2m&hourly=temperature_2m,precipitation_probability&timezone=auto&forecast_days=7`
  const r = await fetch(url)
  if (!r.ok) throw new Error(`No se pudo consultar el clima (${r.status})`)
  const j = await r.json()
  const horaActual: string | undefined = j.current?.time
  if (!horaActual) throw new Error('El pronóstico no incluyó la hora local actual')
  return {
    tiempos: j.hourly.time,
    temps: j.hourly.temperature_2m,
    lluvias: j.hourly.precipitation_probability,
    horaActual,
  }
}

function pronosticoDelDia(datos: DatosPronostico, ciudad: string, dia: string): Clima {
  const { tiempos, temps, lluvias, horaActual } = datos
  const idx = indicesPronosticables(tiempos, dia, horaActual)
  if (!idx.length) throw new Error(`No hay pronóstico disponible para ${dia}; Open-Meteo solo ofrece hasta 7 días desde hoy.`)

  const resumen = (ids: number[]) => ({
    temp_min: Math.round(Math.min(...ids.map((i) => temps[i]))),
    temp_max: Math.round(Math.max(...ids.map((i) => temps[i]))),
    lluvia_prob: Math.max(...ids.map((i) => lluvias[i] ?? 0)),
  })

  const franjas: Franja[] = (Object.keys(HORAS) as Franja['franja'][]).flatMap((f) => {
    const [desde, hasta] = HORAS[f]
    const ids = idx.filter((i) => { const h = Number(tiempos[i].slice(11, 13)); return h >= desde && h < hasta })
    return ids.length ? [{ franja: f, ...resumen(ids) }] : []
  })
  const todo = resumen(idx.filter((i) => Number(tiempos[i].slice(11, 13)) >= 6))
  return { ciudad, fecha: dia, ...todo, franjas }
}

/** Pronóstico de un día (fecha YYYY-MM-DD, por defecto hoy en la zona horaria del lugar). */
export async function pronostico(lat: number, lon: number, ciudad: string, fecha?: string): Promise<Clima> {
  const datos = await cargarDatosPronostico(lat, lon)
  return pronosticoDelDia(datos, ciudad, fecha ?? datos.horaActual.slice(0, 10))
}

/** Pronóstico diario de los próximos siete días, obtenido en una sola consulta a Open-Meteo. */
export async function pronosticoSieteDias(lat: number, lon: number, ciudad: string): Promise<Clima[]> {
  const datos = await cargarDatosPronostico(lat, lon)
  const hoy = datos.horaActual.slice(0, 10)
  const fechas = [...new Set(datos.tiempos.map((t) => t.slice(0, 10)))].filter((f) => f >= hoy).slice(0, 7)
  const pronosticos = fechas.map((fecha) => pronosticoDelDia(datos, ciudad, fecha))
  if (!pronosticos.length) throw new Error('Open-Meteo no devolvió pronósticos para los próximos siete días.')
  return pronosticos
}
