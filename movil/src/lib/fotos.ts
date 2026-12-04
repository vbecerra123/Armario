// Fotos de prendas: tomar o elegir, comprimir y subir al bucket privado (carpeta de la persona).
import { File } from 'expo-file-system'
import { ImageManipulator, SaveFormat } from 'expo-image-manipulator'
import * as ImagePicker from 'expo-image-picker'
import { Platform } from 'react-native'

import { BUCKET, supabase } from './supabase'

const LADO_MAX = 1280 // px del lado más largo (igual que la web)
const CALIDAD = 0.82

/** Abre la cámara o la galería y devuelve la foto ya comprimida (uri local), o null si se canceló. */
export async function elegirFoto(origen: 'camara' | 'galeria'): Promise<string | null> {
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
  return comprimir(r.assets[0])
}

async function comprimir(foto: ImagePicker.ImagePickerAsset): Promise<string> {
  const ctx = ImageManipulator.manipulate(foto.uri)
  if (Math.max(foto.width, foto.height) > LADO_MAX) {
    // con un solo lado, el otro se calcula para mantener la proporción
    ctx.resize(foto.width >= foto.height ? { width: LADO_MAX, height: null } : { width: null, height: LADO_MAX })
  }
  const imagen = await ctx.renderAsync()
  const guardada = await imagen.saveAsync({ format: SaveFormat.JPEG, compress: CALIDAD })
  return guardada.uri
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
