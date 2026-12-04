// Ajuste automático de fotos de prendas (gratis, en el mismo celular).
// Analiza una muestra pequeña de la foto y arma una matriz de color 4×5 que:
//  1. corrige un poco el balance de blancos usando las zonas claras y casi grises (pared, sábana, fondo),
//  2. estira los niveles para usar todo el rango (negros más negros, blancos más blancos),
//  3. aclara un poco si la foto quedó oscura,
//  4. sube levemente la saturación.
// Todo con topes bajos: la prenda debe seguir viéndose de su color real (el motor de outfits usa los colores).
// Igual que docs/lib/ajuste-foto.js: si cambias uno, cambia el otro.

const LR = 0.2126, LG = 0.7152, LB = 0.0722 // luminancia (sRGB)
const SATURACION = 1.06

const limitar = (v: number, min: number, max: number) => Math.min(max, Math.max(min, v))

/**
 * @param px píxeles RGBA (8 bits) de una versión pequeña de la foto (~256 px)
 * @returns matriz 4×5 por filas; la última columna (desplazamiento) va de 0 a 1
 */
export function calcularMatriz(px: ArrayLike<number>): number[] {
  const total = px.length / 4
  // 1. balance de blancos con los píxeles claros y casi neutros
  let sr = 0, sg = 0, sb = 0, n = 0
  for (let i = 0; i < px.length; i += 4) {
    const r = px[i], g = px[i + 1], b = px[i + 2]
    const max = Math.max(r, g, b), min = Math.min(r, g, b)
    if (max > 150 && max - min < 40) { sr += r; sg += g; sb += b; n++ }
  }
  let gr = 1, gg = 1, gb = 1
  if (n > total * 0.03) {
    const media = (sr + sg + sb) / (3 * n)
    gr = limitar(media / (sr / n), 0.92, 1.08)
    gg = limitar(media / (sg / n), 0.92, 1.08)
    gb = limitar(media / (sb / n), 0.92, 1.08)
  }

  // 2. niveles: punto negro con el canal más bajo, punto blanco con la luminancia (percentiles 0,5 % y 99,5 %)
  const hist = new Array<number>(256).fill(0)
  const histMax = new Array<number>(256).fill(0) // canal más alto de cada píxel, para no quemar colores vivos
  const histMin = new Array<number>(256).fill(0) // canal más bajo, para no llevar ningún color a cero
  for (let i = 0; i < px.length; i += 4) {
    const y = LR * px[i] * gr + LG * px[i + 1] * gg + LB * px[i + 2] * gb
    hist[limitar(Math.round(y), 0, 255)]++
    histMax[limitar(Math.round(Math.max(px[i] * gr, px[i + 1] * gg, px[i + 2] * gb)), 0, 255)]++
    histMin[limitar(Math.round(Math.min(px[i] * gr, px[i + 1] * gg, px[i + 2] * gb)), 0, 255)]++
  }
  const percentil = (p: number, h = hist) => {
    let acumulado = 0
    for (let v = 0; v < 256; v++) { acumulado += h[v]; if (acumulado >= total * p) return v }
    return 255
  }
  const bajo = Math.min(percentil(0.005, histMin), 25)
  const alto = Math.max(percentil(0.995), 200)
  const k = Math.min(255 / Math.max(alto - bajo, 1), 1.25)

  // 3. brillo: si el promedio queda oscuro, aclarar un poco (máx. +8 %)
  let suma = 0
  for (let v = 0; v < 256; v++) suma += hist[v] * limitar((v - bajo) * k, 0, 255)
  const promedio = suma / total
  const brillo = promedio < 115 ? limitar(115 / Math.max(promedio, 1), 1, 1.08) : 1
  // sin que el canal más alto (percentil 99,5 %) pase de 255
  const a = Math.min(k * brillo, 255 / Math.max(percentil(0.995, histMax) - bajo, 1))

  // 4. saturación que conserva la luminancia, aplicada sobre la corrección anterior
  const s = SATURACION
  const sat = [
    [(1 - s) * LR + s, (1 - s) * LG, (1 - s) * LB],
    [(1 - s) * LR, (1 - s) * LG + s, (1 - s) * LB],
    [(1 - s) * LR, (1 - s) * LG, (1 - s) * LB + s],
  ]
  const ganancia = [a * gr, a * gg, a * gb]
  const desplazamiento = (-bajo * a) / 255 // las filas de `sat` suman 1
  const m: number[] = []
  for (let f = 0; f < 3; f++) m.push(sat[f][0] * ganancia[0], sat[f][1] * ganancia[1], sat[f][2] * ganancia[2], 0, desplazamiento)
  m.push(0, 0, 0, 1, 0)
  return m
}

/** Núcleo 3×3 de enfoque suave (realza bordes y textura de la tela sin crear halos). */
export const ENFOQUE = [0, -0.12, 0, -0.12, 1.48, -0.12, 0, -0.12, 0]
