// Worker que corre el modelo de quitar fondo fuera de la página. Así la página no se congela
// (Rellenar con IA y los botones siguen respondiendo) y, al cerrar el worker después de cada foto,
// el navegador recupera toda la memoria del modelo (la memoria de WebAssembly no se puede liberar de otra forma;
// si se queda ocupada, Android cierra la pestaña al abrir la cámara y la página vuelve al inicio).
//
// Entrada:  { url, lado, gpu: boolean, cache, entrada: Float32Array [1,3,lado,lado] }
// Mensajes: { tipo: 'progreso', porcentaje } | { tipo: 'fondo' } (modelo cargado, corriendo) | { tipo: 'listo', salida: Float32Array, proveedor } | { tipo: 'error', mensaje }
const ORT = 'https://cdn.jsdelivr.net/npm/onnxruntime-web@1.31.1/dist/'

self.onmessage = async ({ data }) => {
  try {
    const { url, lado, cache, entrada } = data
    const gpu = data.gpu && (await hayWebGPU())
    const [ort, bytes] = await Promise.all([motor(gpu), descargar(url, cache)])
    let sesion, proveedor = 'wasm', cpu = ort
    if (gpu) {
      try { sesion = await ort.InferenceSession.create(bytes, { executionProviders: ['webgpu'] }); proveedor = 'webgpu' } catch (e) { console.warn('WebGPU falló, uso el procesador', e) }
    }
    if (!sesion) {
      if (gpu) cpu = await motor(false)
      sesion = await cpu.InferenceSession.create(bytes, { executionProviders: ['wasm'] })
    }
    self.postMessage({ tipo: 'fondo' })
    const tensor = new cpu.Tensor('float32', entrada, [1, 3, lado, lado])
    const r = await sesion.run({ [sesion.inputNames[0]]: tensor })
    const t = r[sesion.outputNames[0]]
    const datos = typeof t.getData === 'function' ? await t.getData() : t.data
    const salida = datos instanceof Float32Array ? datos.slice() : Float32Array.from(datos)
    self.postMessage({ tipo: 'listo', salida, proveedor }, [salida.buffer])
  } catch (e) {
    self.postMessage({ tipo: 'error', mensaje: String(e?.message ?? e) })
  }
}

async function hayWebGPU() {
  try { return !!(self.navigator?.gpu && (await navigator.gpu.requestAdapter())) } catch { return false }
}

async function motor(gpu) {
  const m = await import(ORT + (gpu ? 'ort.webgpu.min.mjs' : 'ort.wasm.min.mjs'))
  const ort = m.default ?? m
  ort.env.wasm.wasmPaths = ORT
  ort.env.wasm.numThreads = self.crossOriginIsolated ? Math.min(4, navigator.hardwareConcurrency || 1) : 1
  return ort
}

/** Lee el modelo del caché del navegador o lo descarga con avance (y lo guarda para la próxima). */
async function descargar(url, nombreCache) {
  const cache = 'caches' in self ? await caches.open(nombreCache).catch(() => null) : null
  const guardada = await cache?.match(url)
  if (guardada) return new Uint8Array(await guardada.arrayBuffer())

  self.postMessage({ tipo: 'progreso', porcentaje: 0 })
  const r = await fetch(url)
  if (!r.ok || !r.body) throw new Error(`No se pudo descargar el modelo (${r.status})`)
  const total = Number(r.headers.get('content-length')) || 0
  const partes = []
  let recibido = 0, ultimo = -1
  const lector = r.body.getReader()
  while (true) {
    const { value, done } = await lector.read()
    if (done) break
    partes.push(value); recibido += value.length
    const porcentaje = total ? Math.floor((recibido / total) * 100) : 0
    if (porcentaje !== ultimo) { ultimo = porcentaje; self.postMessage({ tipo: 'progreso', porcentaje }) }
  }
  const bytes = new Uint8Array(recibido)
  let pos = 0
  for (const p of partes) { bytes.set(p, pos); pos += p.length }
  partes.length = 0
  await cache?.put(url, new Response(bytes, { headers: { 'Content-Type': 'application/octet-stream' } })).catch(() => {})
  return bytes
}
