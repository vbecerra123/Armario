// Foto de catálogo en el navegador: quita el fondo, centra la prenda sobre un fondo crema con sombra suave
// y corrige un poco la luz y el color. Gratis y sin mandar la foto a ningún servidor.
//
// Modelos (se descargan una sola vez y quedan guardados en el navegador):
//   calidad  studioludens/birefnet-lite-512 (MIT, fp16, ~98 MB). WebGPU si hay; si no, en el procesador (más lento).
//   liviano  BritishWerewolf/U-2-Netp (Apache-2.0, ~4,6 MB). Rápido, pero falla con prendas claras sobre fondo claro.
// Motor: ONNX Runtime Web desde jsDelivr, dentro de un worker (fondo-worker.js) que se cierra después de cada foto
// para devolver la memoria. Se lee el nombre de la entrada y de la salida del propio modelo,
// porque no coinciden con la documentación (U-2-Netp: "input.1" → "1959"; BiRefNet: "input_image" → "output_image").
import { prepararEntrada, salidaAMascara, refinarMascara, cobertura, caja } from './mascara.js'
import { calcularMatriz } from './ajuste-foto.js'

const MODELOS = {
  calidad: { nombre: 'birefnet', lado: 512, url: 'https://huggingface.co/studioludens/birefnet-lite-512/resolve/main/onnx/model_fp16.onnx' },
  liviano: { nombre: 'u2netp', lado: 320, url: 'https://huggingface.co/BritishWerewolf/U-2-Netp/resolve/main/onnx/model.onnx' },
}
const CACHE = 'armario-modelos-v1'
const LADO_MAX = 1280
const FINAL = { ancho: 1080, alto: 1440, fondo: '#F4F1EC', ocupa: 0.84 }
const CONTRASTE = 1.05

let trabajo = null // { worker, cancelar } del modelo que está corriendo

/**
 * @param {Blob} blob foto original
 * @param {{ modo?: 'auto'|'calidad'|'liviano', onProgreso?: (p: { etapa: string, porcentaje?: number }) => void }} [opciones]
 * @returns {Promise<{ mejorada: Blob, recorte: Blob|null, metodo: string, ms: number, aviso?: string }>}
 */
export async function mejorarFoto(blob, { modo = 'auto', onProgreso = () => {} } = {}) {
  const inicio = performance.now()
  const fuente = await decodificar(blob)
  const { width: w, height: h } = fuente

  let mascara = null, metodo = 'solo-color', aviso
  try {
    const r = await calcularMascara(fuente, modo === 'liviano' ? 'liviano' : 'calidad', onProgreso)
    const cubre = cobertura(r.mascara)
    if (cubre >= 0.05 && cubre <= 0.95) { mascara = r.mascara; metodo = r.metodo }
    else aviso = 'No distinguí bien la prenda del fondo; solo mejoré la luz y el color.'
  } catch (e) {
    if (e?.name === 'AbortError') throw e
    console.warn('No se pudo quitar el fondo', e)
    aviso = 'No pude quitar el fondo en este dispositivo; solo mejoré la luz y el color.'
  }

  onProgreso({ etapa: 'color' })
  const ctx = fuente.getContext('2d', { willReadFrequently: true })
  const datos = ctx.getImageData(0, 0, w, h)
  corregirColor(datos.data, mascara)

  if (!mascara) {
    ctx.putImageData(datos, 0, 0)
    return { mejorada: await aBlob(fuente, 'image/jpeg', 0.85), recorte: null, metodo, ms: Math.round(performance.now() - inicio), aviso }
  }

  // prenda recortada (con transparencia)
  for (let i = 0; i < mascara.length; i++) datos.data[i * 4 + 3] = mascara[i]
  ctx.putImageData(datos, 0, 0)
  const c = caja(mascara, w, h)
  const recorte = lienzo(c.ancho, c.alto)
  recorte.getContext('2d').drawImage(fuente, c.x, c.y, c.ancho, c.alto, 0, 0, c.ancho, c.alto)

  // foto final 3:4: fondo crema, sombra suave y la prenda centrada
  const final = lienzo(FINAL.ancho, FINAL.alto)
  const fctx = final.getContext('2d')
  fctx.fillStyle = FINAL.fondo
  fctx.fillRect(0, 0, FINAL.ancho, FINAL.alto)
  const escala = Math.min((FINAL.ancho * FINAL.ocupa) / c.ancho, (FINAL.alto * FINAL.ocupa) / c.alto)
  const dw = c.ancho * escala, dh = c.alto * escala
  const dx = (FINAL.ancho - dw) / 2, dy = (FINAL.alto - dh) / 2
  sombra(fctx, FINAL.ancho / 2, dy + dh * 0.97, dw * 0.42, Math.max(10, dh * 0.035))
  fctx.imageSmoothingQuality = 'high'
  fctx.drawImage(recorte, dx, dy, dw, dh)

  const [mejorada, recorteWebp] = await Promise.all([aBlob(final, 'image/jpeg', 0.85), aBlob(recorte, 'image/webp', 0.9)])
  onProgreso({ etapa: 'listo' })
  return { mejorada, recorte: recorteWebp, metodo, ms: Math.round(performance.now() - inicio), aviso }
}

/** Detiene la mejora en curso y libera la memoria del modelo (antes de abrir la cámara, al cerrar el formulario). */
export function cancelarMejora() {
  trabajo?.cancelar()
}

/** ¿El modelo ya está descargado? Para avisar "mejor con WiFi la primera vez". */
export async function modeloDescargado(modo = 'auto') {
  if (!('caches' in window)) return false
  const cache = await caches.open(CACHE)
  return !!(await cache.match(MODELOS[modo === 'liviano' ? 'liviano' : 'calidad'].url))
}

// ------------------------------------------------------------------ máscara
async function calcularMascara(fuente, tipo, onProgreso) {
  const modelo = MODELOS[tipo]
  const { lado } = modelo
  const peq = lienzo(lado, lado)
  const pctx = peq.getContext('2d', { willReadFrequently: true })
  pctx.drawImage(fuente, 0, 0, lado, lado)
  const entrada = prepararEntrada(pctx.getImageData(0, 0, lado, lado).data, lado)
  const { salida, proveedor } = await inferir({ url: modelo.url, lado, gpu: tipo === 'calidad', cache: CACHE, entrada }, onProgreso)
  const pequena = salidaAMascara(salida)

  // de lado×lado al tamaño de la foto (bilineal)
  const gris = pctx.createImageData(lado, lado)
  for (let i = 0; i < pequena.length; i++) {
    gris.data[i * 4] = gris.data[i * 4 + 1] = gris.data[i * 4 + 2] = pequena[i]
    gris.data[i * 4 + 3] = 255
  }
  pctx.putImageData(gris, 0, 0)
  const { width: w, height: h } = fuente
  const grande = lienzo(w, h)
  const gctx = grande.getContext('2d', { willReadFrequently: true })
  gctx.imageSmoothingQuality = 'high'
  gctx.drawImage(peq, 0, 0, w, h)
  const rgba = gctx.getImageData(0, 0, w, h).data
  const mascara = new Uint8ClampedArray(w * h)
  for (let i = 0; i < mascara.length; i++) mascara[i] = rgba[i * 4]
  refinarMascara(mascara, w, h)
  return { mascara, metodo: `${modelo.nombre}-${proveedor}` }
}

/** Corre el modelo en un worker nuevo y lo cierra al terminar (o al cancelar). */
function inferir(mensaje, onProgreso) {
  trabajo?.cancelar()
  return new Promise((ok, falla) => {
    const worker = new Worker(new URL('./fondo-worker.js', import.meta.url), { type: 'module' })
    const yo = {
      worker,
      cancelar() { terminar(); falla(new DOMException('Mejora cancelada', 'AbortError')) },
    }
    const terminar = () => { worker.terminate(); if (trabajo === yo) trabajo = null }
    trabajo = yo
    worker.onmessage = ({ data }) => {
      if (data.tipo === 'progreso') return onProgreso({ etapa: 'descarga', porcentaje: data.porcentaje })
      if (data.tipo === 'fondo') return onProgreso({ etapa: 'fondo' })
      terminar()
      if (data.tipo === 'listo') ok(data)
      else falla(new Error(data.mensaje))
    }
    worker.onerror = (e) => { e.preventDefault?.(); terminar(); falla(new Error(e.message || 'El worker del modelo falló')) }
    worker.postMessage(mensaje, [mensaje.entrada.buffer])
  })
}

// ------------------------------------------------------------------ imagen
/** Decodifica respetando la orientación del celular y reduce a máx. 1280 px. */
async function decodificar(blob) {
  let img
  try {
    img = await createImageBitmap(blob, { imageOrientation: 'from-image' })
  } catch {
    img = await new Promise((ok, falla) => {
      const i = new Image()
      i.onload = () => ok(i)
      i.onerror = () => falla(new Error('No pude leer esa imagen. Usa una foto JPG o PNG.'))
      i.src = URL.createObjectURL(blob)
    })
  }
  const escala = Math.min(1, LADO_MAX / Math.max(img.width, img.height))
  const c = lienzo(Math.round(img.width * escala), Math.round(img.height * escala))
  const ctx = c.getContext('2d', { willReadFrequently: true })
  ctx.imageSmoothingQuality = 'high'
  ctx.drawImage(img, 0, 0, c.width, c.height)
  return c
}

/**
 * Luz y color leves, medidos solo sobre la prenda (si hay máscara): balance de blancos limitado,
 * niveles por luminancia (no por canal, para no cambiar el color real) y un contraste suave.
 */
function corregirColor(d, mascara) {
  const muestra = []
  const paso = Math.max(1, Math.floor(d.length / 4 / 60000))
  for (let i = 0; i < d.length / 4; i += paso) {
    if (mascara && mascara[i] < 200) continue
    muestra.push(d[i * 4], d[i * 4 + 1], d[i * 4 + 2], 255)
  }
  if (muestra.length < 400) return
  const m = calcularMatriz(muestra)
  const o0 = m[4] * 255, o1 = m[9] * 255, o2 = m[14] * 255
  const k = CONTRASTE, b = 128 * (1 - CONTRASTE)
  for (let i = 0; i < d.length; i += 4) {
    const r = d[i], g = d[i + 1], bl = d[i + 2]
    d[i] = (m[0] * r + m[1] * g + m[2] * bl + o0) * k + b
    d[i + 1] = (m[5] * r + m[6] * g + m[7] * bl + o1) * k + b
    d[i + 2] = (m[10] * r + m[11] * g + m[12] * bl + o2) * k + b
  }
}

/** Sombra elíptica difuminada (degradado radial: no depende de ctx.filter, que Safari no siempre tiene). */
function sombra(ctx, cx, cy, rx, ry) {
  ctx.save()
  ctx.translate(cx, cy)
  ctx.scale(rx, ry)
  const g = ctx.createRadialGradient(0, 0, 0, 0, 0, 1)
  g.addColorStop(0, 'rgba(0,0,0,0.12)')
  g.addColorStop(1, 'rgba(0,0,0,0)')
  ctx.fillStyle = g
  ctx.fillRect(-1, -1, 2, 2)
  ctx.restore()
}

function lienzo(w, h) {
  const c = document.createElement('canvas')
  c.width = w; c.height = h
  return c
}

function aBlob(c, tipo, calidad) {
  return new Promise((ok, falla) => c.toBlob((b) => (b ? ok(b) : falla(new Error('No pude exportar la imagen'))), tipo, calidad))
}
