// Máscara de la prenda: funciones puras (sin DOM), las usa mejorar-foto.js y se prueban en Node.
// Una máscara es un Uint8ClampedArray de w×h con valores 0 (fondo) … 255 (prenda).

const MEDIA = [0.485, 0.456, 0.406], DESVIACION = [0.229, 0.224, 0.225] // normalización ImageNet

/** RGBA de lado×lado → tensor NCHW float32 normalizado (entrada de U-2-Netp y BiRefNet). */
export function prepararEntrada(rgba, lado) {
  const n = lado * lado, datos = new Float32Array(3 * n)
  for (let i = 0; i < n; i++) {
    for (let c = 0; c < 3; c++) datos[c * n + i] = (rgba[i * 4 + c] / 255 - MEDIA[c]) / DESVIACION[c]
  }
  return datos
}

/**
 * Primera salida del modelo → máscara 0–255, sin importar el modelo:
 * logits (valores fuera de [0, 1]) → sigmoide; probabilidades [0, 1] → ×255; uint8 tal cual.
 * Después se estira al rango completo, porque U-2-Netp suele dar máximos menores que 1.
 */
export function salidaAMascara(datos) {
  const m = new Uint8ClampedArray(datos.length)
  if (datos instanceof Uint8Array || datos instanceof Uint8ClampedArray) { m.set(datos); return estirar(m) }
  let min = Infinity, max = -Infinity
  for (const v of datos) { if (v < min) min = v; if (v > max) max = v }
  const logits = min < -0.01 || max > 1.01
  for (let i = 0; i < datos.length; i++) {
    const v = logits ? 1 / (1 + Math.exp(-datos[i])) : datos[i]
    m[i] = v * 255
  }
  return estirar(m)
}

function estirar(m) {
  let min = 255, max = 0
  for (const v of m) { if (v < min) min = v; if (v > max) max = v }
  if (max - min < 10 || (min === 0 && max === 255)) return m
  for (let i = 0; i < m.length; i++) m[i] = ((m[i] - min) * 255) / (max - min)
  return m
}

/**
 * Limpia la máscara: umbral suave (<8 % → 0, >92 % → 255), quita islas pequeñas
 * (menos del 1 % del área) y difumina el borde ~1–2 px para que no se vea recortado.
 */
export function refinarMascara(m, w, h) {
  const bajo = 0.08 * 255, alto = 0.92 * 255
  for (let i = 0; i < m.length; i++) {
    const v = m[i]
    m[i] = v <= bajo ? 0 : v >= alto ? 255 : ((v - bajo) * 255) / (alto - bajo)
  }
  quitarIslas(m, w, h, 0.01)
  difuminar(m, w, h)
  difuminar(m, w, h)
  return m
}

/** Borra los grupos de píxeles de prenda (≥128) que ocupan menos de `fraccion` del área. */
function quitarIslas(m, w, h, fraccion) {
  const etiqueta = new Int32Array(w * h).fill(-1)
  const pila = new Int32Array(w * h)
  const minimo = fraccion * w * h
  for (let inicio = 0; inicio < m.length; inicio++) {
    if (m[inicio] < 128 || etiqueta[inicio] !== -1) continue
    // inundación iterativa (4 vecinos); guarda los índices del grupo en `pila`
    let tope = 0, leido = 0
    pila[tope++] = inicio; etiqueta[inicio] = inicio
    while (leido < tope) {
      const i = pila[leido++], x = i % w
      const vecinos = [x > 0 ? i - 1 : -1, x < w - 1 ? i + 1 : -1, i - w, i + w]
      for (const j of vecinos) {
        if (j < 0 || j >= m.length || etiqueta[j] !== -1 || m[j] < 128) continue
        etiqueta[j] = inicio; pila[tope++] = j
      }
    }
    if (tope < minimo) {
      for (let k = 0; k < tope; k++) {
        const i = pila[k]; m[i] = 0
        // también el borde suave alrededor de la isla
        const x = i % w
        if (x > 0 && m[i - 1] < 128) m[i - 1] = 0
        if (x < w - 1 && m[i + 1] < 128) m[i + 1] = 0
        if (i >= w && m[i - w] < 128) m[i - w] = 0
        if (i + w < m.length && m[i + w] < 128) m[i + w] = 0
      }
    }
  }
}

/** Desenfoque de caja 3×3 (separable). */
function difuminar(m, w, h) {
  const tmp = new Float32Array(m.length)
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x
      tmp[i] = (m[x > 0 ? i - 1 : i] + m[i] + m[x < w - 1 ? i + 1 : i]) / 3
    }
  }
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      const i = y * w + x
      m[i] = (tmp[y > 0 ? i - w : i] + tmp[i] + tmp[y < h - 1 ? i + w : i]) / 3
    }
  }
}

/** Fracción de la imagen que es prenda (≥128). */
export function cobertura(m) {
  let n = 0
  for (const v of m) if (v >= 128) n++
  return n / m.length
}

/** Rectángulo que contiene la prenda (≥128), con un margen relativo. null si no hay prenda. */
export function caja(m, w, h, margen = 0.08) {
  let x0 = w, y0 = h, x1 = -1, y1 = -1
  for (let y = 0; y < h; y++) {
    for (let x = 0; x < w; x++) {
      if (m[y * w + x] < 128) continue
      if (x < x0) x0 = x; if (x > x1) x1 = x
      if (y < y0) y0 = y; if (y > y1) y1 = y
    }
  }
  if (x1 < 0) return null
  const mx = Math.round((x1 - x0 + 1) * margen), my = Math.round((y1 - y0 + 1) * margen)
  x0 = Math.max(0, x0 - mx); y0 = Math.max(0, y0 - my)
  x1 = Math.min(w - 1, x1 + mx); y1 = Math.min(h - 1, y1 + my)
  return { x: x0, y: y0, ancho: x1 - x0 + 1, alto: y1 - y0 + 1 }
}
