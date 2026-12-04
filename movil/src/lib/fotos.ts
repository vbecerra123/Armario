// Fotos de prendas: tomar o elegir, comprimir, mejorar y subir al bucket privado (carpeta de la persona).
import { File, Paths } from 'expo-file-system'
import { ImageManipulator, SaveFormat } from 'expo-image-manipulator'
import * as ImagePicker from 'expo-image-picker'
import { Platform } from 'react-native'

import { mejorarLocal } from './mejora'
import { BUCKET, supabase } from './supabase'

const LADO_MAX = 1280 // px del lado más largo (igual que la web)
const CALIDAD = 0.82
const LADO_IA = 768 // px de la foto que se manda a "Rellenar con IA"

export type FotoElegida = { original: string; mejorada: string }

/**
 * Abre la cámara o la galería y devuelve la foto comprimida tal cual (`original`) y con el
 * ajuste automático de luz y color (`mejorada`), o null si se canceló.
 */
export async function elegirFoto(origen: 'camara' | 'galeria'): Promise<FotoElegida | null> {
  if (origen === 'camara') {
    const permiso = await ImagePicker.requestCameraPermissionsAsync()
    if (!permiso.granted) throw new Error('Necesito permiso para usar la cámara. Actívalo en los ajustes del celular.')
  } else if (Platform.OS !== 'web') {
    const permiso = await ImagePicker.requestMediaLibraryPermissionsAsync()
    if (!permiso.granted) throw new Error('Necesito permiso para ver tus fotos. Actívalo en los ajustes del celular.')
  }
  const opciones: ImagePicker.ImagePickerOptions = { mediaTypes: ['images'], quality: 1 }
  const r = origen === 'camara' ? await ImagePicker.launchCameraAsync(opciones) : await ImagePicker.launchImageLibraryAsync(opciones)
  if (r.canceled || !r.assets?.length) return null
  const original = await comprimir(r.assets[0])
  return { original, mejorada: await mejorarLocal(original) }
}

async function comprimir(foto: { uri: string; width?: number; height?: number }, ladoMax = LADO_MAX): Promise<string> {
  const ctx = ImageManipulator.manipulate(foto.uri)
  if (!foto.width || !foto.height) {
    const medida = await ctx.renderAsync()
    foto = { uri: foto.uri, width: medida.width, height: medida.height }
  }
  if (Math.max(foto.width!, foto.height!) > ladoMax) {
    // con un solo lado, el otro se calcula para mantener la proporción
    ctx.resize(foto.width! >= foto.height! ? { width: ladoMax, height: null } : { width: null, height: ladoMax })
  }
  const imagen = await ctx.renderAsync()
  const guardada = await imagen.saveAsync({ format: SaveFormat.JPEG, compress: CALIDAD })
  return guardada.uri
}

/**
 * Manda la foto a la IA (función "mejorar-foto"): quita el fondo y la deja como foto de tienda.
 * Acepta una uri local o una URL firmada de una foto ya guardada. Devuelve la uri local del resultado.
 */
export async function mejorarConIA(uri: string): Promise<string> {
  const imagen = await aBase64(uri)
  const { data, error } = await supabase.functions.invoke('mejorar-foto', { body: { imagen, mime: 'image/jpeg' } })
  if (error) {
    // el cuerpo trae el mensaje en español de la función
    const cuerpo = await (error as { context?: Response }).context?.json?.().catch(() => null)
    throw new Error(cuerpo?.error ?? 'No pude mejorar la foto con IA. Revisa tu internet e intenta de nuevo.')
  }
  const tipo: string = data?.mime ?? 'image/png'
  let resultado: string
  if (Platform.OS === 'web') {
    resultado = `data:${tipo};base64,${data.imagen}`
  } else {
    const archivo = new File(Paths.cache, `ia-${Date.now()}.${tipo.split('/')[1] ?? 'png'}`)
    await archivo.write(data.imagen, { encoding: 'base64' })
    resultado = archivo.uri
  }
  return comprimir({ uri: resultado })
}

export type Sugerencia = {
  categoria_id: number
  categoria: string
  colores: string[]
  estampado: string
  formalidad: number
  calidez: number
  apta_lluvia: boolean
  ocasiones: { id: number; nombre: string }[]
  nombre_sugerido: string
  confianza: number
}

/** "Rellenar con IA": la función analizar-prenda mira la foto y sugiere los datos. No guarda nada. */
export async function analizarPrenda(uri: string): Promise<Sugerencia> {
  const local = /^https?:/.test(uri) && Platform.OS !== 'web'
    ? (await File.downloadFileAsync(uri, new File(Paths.cache, `para-ia-${Date.now()}.jpg`))).uri
    : uri
  const pequena = await comprimir({ uri: local }, LADO_IA)
  const imagen = await aBase64(pequena)
  const { data, error } = await supabase.functions.invoke('analizar-prenda', { body: { imagen_base64: imagen } })
  if (error || !data?.sugerencia) {
    const cuerpo = await (error as { context?: Response } | null)?.context?.json?.().catch(() => null)
    throw new Error(cuerpo?.error ?? 'La IA no pudo analizar la foto. Llena los datos a mano.')
  }
  return data.sugerencia
}

async function aBase64(uri: string): Promise<string> {
  if (Platform.OS === 'web') {
    const blob = await (await fetch(uri)).blob()
    return new Promise((ok, falla) => {
      const lector = new FileReader()
      lector.onload = () => ok(String(lector.result).split(',')[1])
      lector.onerror = falla
      lector.readAsDataURL(blob)
    })
  }
  if (/^https?:/.test(uri)) {
    // una foto ya guardada (URL firmada): bajarla primero
    const local = await File.downloadFileAsync(uri, new File(Paths.cache, `para-ia-${Date.now()}.jpg`))
    return local.base64()
  }
  return new File(uri).base64()
}

/** Sube la foto a `${usuario}/${prenda}-${fecha}.jpg` y devuelve la ruta. */
export async function subirFoto(uri: string, usuarioId: string, prendaId: string): Promise<string> {
  const bytes = Platform.OS === 'web' ? await (await fetch(uri)).arrayBuffer() : await new File(uri).arrayBuffer()
  const ruta = `${usuarioId}/${prendaId}-${Date.now()}.jpg`
  const { error } = await supabase.storage.from(BUCKET).upload(ruta, bytes, { contentType: 'image/jpeg' })
  if (error) throw new Error(`No se pudo subir la foto: ${error.message}`)
  return ruta
}

export async function borrarFotos(rutas: (string | null | undefined)[]) {
  const validas = rutas.filter((r): r is string => !!r)
  if (validas.length) await supabase.storage.from(BUCKET).remove(validas)
}
