// GENERADO desde supabase/functions/_shared/clima.ts — no editar aquí (ver README).
const HORAS = { ma\u00F1ana: [6, 12], tarde: [12, 18], noche: [18, 24] };
function indicesPronosticables(tiempos, fecha, horaActual) {
  const horaLimite = horaActual?.slice(0, 10) === fecha ? horaActual : void 0;
  return tiempos.map((t, i) => [t, i]).filter(([t]) => t.startsWith(fecha) && (!horaLimite || t >= horaLimite)).map(([, i]) => i);
}
async function geocodificar(ciudad) {
  const url = `https://geocoding-api.open-meteo.com/v1/search?name=${encodeURIComponent(ciudad)}&count=1&language=es&format=json`;
  const r = await fetch(url);
  if (!r.ok) return null;
  const j = await r.json();
  const g = j.results?.[0];
  return g ? { nombre: `${g.name}${g.country ? ", " + g.country : ""}`, lat: g.latitude, lon: g.longitude } : null;
}
async function pronostico(lat, lon, ciudad, fecha) {
  const url = `https://api.open-meteo.com/v1/forecast?latitude=${lat}&longitude=${lon}&current=temperature_2m&hourly=temperature_2m,precipitation_probability&timezone=auto&forecast_days=7`;
  const r = await fetch(url);
  if (!r.ok) throw new Error(`No se pudo consultar el clima (${r.status})`);
  const j = await r.json();
  const tiempos = j.hourly.time;
  const temps = j.hourly.temperature_2m;
  const lluvias = j.hourly.precipitation_probability;
  const horaActual = j.current?.time;
  if (!horaActual) throw new Error("El pron\xF3stico no incluy\xF3 la hora local actual");
  const dia = fecha ?? horaActual.slice(0, 10);
  const idx = indicesPronosticables(tiempos, dia, horaActual);
  if (!idx.length) throw new Error(`No hay pron\xF3stico para ${dia} (solo 7 d\xEDas hacia adelante)`);
  const resumen = (ids) => ({
    temp_min: Math.round(Math.min(...ids.map((i) => temps[i]))),
    temp_max: Math.round(Math.max(...ids.map((i) => temps[i]))),
    lluvia_prob: Math.max(...ids.map((i) => lluvias[i] ?? 0))
  });
  const franjas = Object.keys(HORAS).flatMap((f) => {
    const [desde, hasta] = HORAS[f];
    const ids = idx.filter((i) => {
      const h = Number(tiempos[i].slice(11, 13));
      return h >= desde && h < hasta;
    });
    return ids.length ? [{ franja: f, ...resumen(ids) }] : [];
  });
  const todo = resumen(idx.filter((i) => Number(tiempos[i].slice(11, 13)) >= 6));
  return { ciudad, fecha: dia, ...todo, franjas };
}
export {
  geocodificar,
  indicesPronosticables,
  pronostico
};
