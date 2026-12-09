// GENERADO desde supabase/functions/_shared/motor.ts — no editar aquí (ver README).
const NEUTROS = /* @__PURE__ */ new Set([
  "negro",
  "blanco",
  "gris",
  "beige",
  "crema",
  "camel",
  "azul marino",
  "denim",
  "caf\xE9",
  "marr\xF3n",
  "hueso",
  "kaki"
]);
const par = (a, b) => [a, b].sort().join("|");
const ARMONIAS = new Set([
  ["azul", "blanco"],
  ["azul", "beige"],
  ["verde", "beige"],
  ["verde oliva", "blanco"],
  ["rojo", "azul marino"],
  ["rosado", "gris"],
  ["mostaza", "azul marino"],
  ["vinotinto", "beige"],
  ["lila", "gris"],
  ["terracota", "crema"],
  ["verde", "azul marino"],
  ["rosado", "azul"],
  ["verde oliva", "mostaza"],
  ["azul", "mostaza"],
  ["vinotinto", "gris"]
].map(([a, b]) => par(a, b)));
const CHOQUES = new Set([
  ["rojo", "rosado"],
  ["rojo", "naranja"],
  ["verde", "rojo"],
  ["morado", "naranja"],
  ["amarillo", "rosado"],
  ["vinotinto", "naranja"]
].map(([a, b]) => par(a, b)));
function armonia(a, b) {
  if (!a.length || !b.length) return 0.5;
  let puntos = 0;
  for (const x of a) {
    for (const y of b) {
      if (NEUTROS.has(x) || NEUTROS.has(y)) puntos += 1;
      else if (x === y) puntos += 0.5;
      else if (ARMONIAS.has(par(x, y))) puntos += 2;
      else if (CHOQUES.has(par(x, y))) puntos -= 2;
      else puntos -= 0.3;
    }
  }
  return puntos / (a.length * b.length);
}
function abrigoNecesario(temp) {
  if (temp === void 0 || temp === null) return void 0;
  if (temp < 10) return 7;
  if (temp < 14) return 6;
  if (temp < 18) return 5;
  if (temp < 22) return 3.5;
  return 2;
}
const llave = (a, b) => a < b ? `${a}|${b}` : `${b}|${a}`;
const suave = (x, escala) => Math.tanh(x / escala);
function aprenderEstilo(pintas) {
  const e = { pintas: 0, colores: {}, juntas: {}, prendas: {}, formalidad: null };
  let sumaF = 0, pesoF = 0;
  for (const { prendas, peso } of pintas) {
    if (!peso || prendas.length < 2) continue;
    e.pintas++;
    for (const p of prendas) e.prendas[p.id] = (e.prendas[p.id] ?? 0) + peso;
    for (let i = 0; i < prendas.length; i++) {
      for (let j = i + 1; j < prendas.length; j++) {
        const a = prendas[i], b = prendas[j];
        e.juntas[llave(a.id, b.id)] = (e.juntas[llave(a.id, b.id)] ?? 0) + peso;
        const n = a.colores.length * b.colores.length || 1;
        for (const x of a.colores) for (const y of b.colores) {
          if (x === y) continue;
          e.colores[llave(x, y)] = (e.colores[llave(x, y)] ?? 0) + peso / n;
        }
      }
    }
    if (peso > 0) {
      sumaF += peso * prendas.reduce((s, p) => s + p.formalidad, 0) / prendas.length;
      pesoF += peso;
    }
  }
  if (pesoF) e.formalidad = Math.round(sumaF / pesoF * 10) / 10;
  return e;
}
function gustoPinta(estilo, piezas) {
  if (!estilo || !estilo.pintas || piezas.length < 1) return { valor: 0, parecida: false };
  let colores = 0, juntas = 0, pares = 0;
  for (let i = 0; i < piezas.length; i++) {
    for (let j = i + 1; j < piezas.length; j++) {
      const a = piezas[i], b = piezas[j];
      juntas += suave(estilo.juntas[llave(a.id, b.id)] ?? 0, 2);
      let c = 0, n = 0;
      for (const x of a.colores) for (const y of b.colores) if (x !== y) {
        c += suave(estilo.colores[llave(x, y)] ?? 0, 3);
        n++;
      }
      colores += n ? c / n : 0;
      pares++;
    }
  }
  const afinidad = piezas.reduce((s, p) => s + suave(estilo.prendas[p.id] ?? 0, 3), 0) / piezas.length;
  const media = piezas.reduce((s, p) => s + p.formalidad, 0) / piezas.length;
  const formal = estilo.formalidad !== null && estilo.pintas >= 3 ? -Math.abs(media - estilo.formalidad) * 0.25 : 0;
  const valor = (pares ? colores / pares * 0.8 + juntas / pares * 0.8 : 0) + afinidad * 0.4 + formal;
  return { valor: Math.round(valor * 100) / 100, parecida: valor >= 0.35 };
}
function grupoEfectivo(p, ocasion) {
  if (ocasion === "dormir") {
    if (p.grupo === "pijama") return "completo";
    if (p.categoria === "pantuflas") return "calzado";
    return null;
  }
  if (p.categoria === "pantuflas" && ocasion !== "casa") return null;
  if (p.grupo === "pijama") return ocasion === "casa" ? "completo" : null;
  if (p.grupo === "deporte") return ocasion === "deporte" ? "completo" : null;
  return p.grupo;
}
function penalizacionUso(p, fecha) {
  const veces = Math.max(0, Math.min(20, p.veces_usada ?? 0));
  let reciente = 0;
  if (fecha && p.ultimo_uso) {
    const objetivo = Date.parse(`${fecha.slice(0, 10)}T12:00:00Z`);
    const ultimo = Date.parse(`${p.ultimo_uso.slice(0, 10)}T12:00:00Z`);
    const dias = (objetivo - ultimo) / 864e5;
    if (Number.isFinite(dias) && dias >= 0 && dias < 7) reciente = 0.6 * (1 - dias / 7);
  }
  return veces * 0.02 + reciente;
}
function generarCombinaciones(armario, pedido = {}) {
  const { ocasion, formalidad, temperatura, probLluvia = 0, incluirPrendaId, cantidad = 5 } = pedido;
  const evitar = new Set(pedido.evitarIds ?? []);
  const coloresEvitar = new Set((pedido.coloresEvitar ?? []).map((c) => c.toLowerCase()));
  const necesario = abrigoNecesario(temperatura);
  const por = { superior: [], inferior: [], completo: [], abrigo: [], calzado: [] };
  for (const p of armario) {
    if (p.estado !== "disponible" || evitar.has(p.id)) continue;
    if (p.id !== incluirPrendaId && p.colores.some((c) => coloresEvitar.has(c))) continue;
    const g = grupoEfectivo(p, ocasion);
    if (g && por[g]) por[g].push(p);
  }
  const bases = [];
  for (const s of por.superior) for (const i of por.inferior) bases.push([s, i]);
  for (const c of por.completo) bases.push([c]);
  const sinZapatoOk = ocasion === "dormir" || ocasion === "casa";
  const calzados = por.calzado.length ? sinZapatoOk ? [null, ...por.calzado] : por.calzado : [null];
  const abrigos = ocasion === "dormir" ? [null] : [null, ...por.abrigo];
  const candidatos = [];
  for (const base of bases) {
    for (const zapato of calzados) {
      for (const abrigo of abrigos) {
        const piezas = [...base, abrigo, zapato].filter(Boolean);
        if (incluirPrendaId && !piezas.some((p) => p.id === incluirPrendaId)) continue;
        const razones = [];
        const baseCalidez = Math.max(...base.map((p) => p.calidez));
        const capaImpermeableNecesaria = probLluvia >= 50 && !!abrigo?.apta_lluvia;
        const dobleCapaExcesiva = !!abrigo && baseCalidez >= 4 && (temperatura === void 0 || temperatura >= 10) && !capaImpermeableNecesaria;
        if (dobleCapaExcesiva) continue;
        let sumaColor = 0, pares = 0;
        for (let i = 0; i < piezas.length; i++) {
          for (let j = i + 1; j < piezas.length; j++) {
            sumaColor += armonia(piezas[i].colores, piezas[j].colores);
            pares++;
          }
        }
        const color = pares ? sumaColor / pares : 0;
        if (color >= 1) razones.push("colores que combinan");
        const forms = piezas.map((p) => p.formalidad);
        const media = forms.reduce((a, b) => a + b, 0) / forms.length;
        const coherencia = -(Math.max(...forms) - Math.min(...forms)) * 0.6;
        const objetivo = formalidad ? -Math.abs(media - formalidad) * 0.8 : 0;
        const estampados = piezas.filter((p) => p.estampado && p.estampado !== "liso").length;
        if (estampados > 1) continue;
        const estampado = estampados === 1 ? 0.5 : 0;
        if (estampados === 1) razones.push("un solo estampado protagonista");
        let clima = 0;
        const total = baseCalidez + (abrigo ? abrigo.calidez * 0.7 : 0);
        if (necesario !== void 0) {
          clima = -Math.abs(total - necesario) * 0.6;
          if (Math.abs(total - necesario) <= 1) razones.push(`abrigo adecuado para ${temperatura}\xB0C`);
        } else if (abrigo) {
          clima = -0.3;
        }
        let lluvia = 0;
        if (probLluvia >= 50) {
          if (zapato?.apta_lluvia) {
            lluvia += 0.8;
            razones.push("calzado apto para lluvia");
          } else if (zapato && ["sandalias", "tacones"].includes(zapato.categoria)) lluvia -= 1;
          if (abrigo?.apta_lluvia) {
            lluvia += 0.8;
            razones.push("abrigo que aguanta lluvia");
          }
        }
        let occ = 0;
        if (ocasion) {
          for (const p of piezas) {
            if (p.ocasiones.includes(ocasion)) occ += 0.7;
            else if (p.ocasiones.length) occ -= 0.3;
          }
          if (occ > 0) razones.push(`apto para ${ocasion}`);
        }
        const gustos = 0.3 * piezas.filter((p) => p.favorita).length;
        const estilo = gustoPinta(pedido.estilo, piezas);
        if (estilo.parecida) razones.push("va con tu estilo (se parece a pintas que te gustan)");
        const rotacion = -piezas.reduce((s, p) => s + penalizacionUso(p, pedido.fecha), 0);
        const sinZapato = zapato || sinZapatoOk ? 0 : -3;
        const puntaje = color * 1.5 + coherencia + objetivo + estampado + clima + lluvia + occ + gustos + estilo.valor * 1.15 + rotacion + sinZapato;
        candidatos.push({
          puntaje: Math.round(puntaje * 100) / 100,
          razones,
          prendas: piezas.map(({ id, nombre, categoria, grupo, colores, foto_path }) => ({ id, nombre, categoria, grupo, colores, foto_path }))
        });
      }
    }
  }
  candidatos.sort((a, b) => b.puntaje - a.puntaje);
  const vistos = /* @__PURE__ */ new Set();
  const usos = /* @__PURE__ */ new Map();
  const elegidos = [];
  while (elegidos.length < cantidad) {
    let mejor;
    let mejorClave = "";
    let mejorPuntaje = -Infinity;
    for (const candidato of candidatos) {
      const clave = candidato.prendas.filter((p) => !["calzado", "abrigo"].includes(p.grupo)).map((p) => p.id).sort().join("+");
      if (vistos.has(clave)) continue;
      const repeticion = candidato.prendas.reduce((s, p) => {
        const peso = ["calzado", "abrigo"].includes(p.grupo) ? 0.2 : 1;
        return s + (usos.get(p.id) ?? 0) * peso;
      }, 0);
      const ajustado = candidato.puntaje - repeticion * 0.8;
      if (ajustado > mejorPuntaje) {
        mejor = candidato;
        mejorClave = clave;
        mejorPuntaje = ajustado;
      }
    }
    if (!mejor) break;
    vistos.add(mejorClave);
    elegidos.push(mejor);
    for (const p of mejor.prendas) usos.set(p.id, (usos.get(p.id) ?? 0) + 1);
  }
  return elegidos;
}
export {
  ARMONIAS,
  CHOQUES,
  NEUTROS,
  abrigoNecesario,
  aprenderEstilo,
  armonia,
  generarCombinaciones,
  gustoPinta
};
