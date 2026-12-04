// Ajuste automático local (Android/iOS) con Skia: color + enfoque suave. Ver ajuste-foto.ts.
// En la web se usa mejora.web.ts (canvas), así Skia no se carga en el navegador.
import { AlphaType, ColorType, ImageFormat, Skia, TileMode } from '@shopify/react-native-skia'
import { File, Paths } from 'expo-file-system'

import { calcularMatriz, ENFOQUE } from './ajuste-foto'

const LADO_MUESTRA = 256
const CALIDAD = 82

/** Devuelve la uri de una copia mejorada de la foto (JPEG). Si algo falla, devuelve la misma uri. */
export async function mejorarLocal(uri: string): Promise<string> {
  try {
    const bytes = new Uint8Array(await new File(uri).arrayBuffer())
    const imagen = Skia.Image.MakeImageFromEncoded(Skia.Data.fromBytes(bytes))
    if (!imagen) return uri
    const w = imagen.width(), h = imagen.height()

    // muestra pequeña para analizar la foto
    const escala = Math.min(1, LADO_MUESTRA / Math.max(w, h))
    const mw = Math.max(1, Math.round(w * escala)), mh = Math.max(1, Math.round(h * escala))
    const muestra = Skia.Surface.Make(mw, mh)
    if (!muestra) return uri
    muestra.getCanvas().drawImageRect(imagen, Skia.XYWHRect(0, 0, w, h), Skia.XYWHRect(0, 0, mw, mh), Skia.Paint())
    muestra.flush()
    const px = muestra.makeImageSnapshot().readPixels(0, 0, {
      width: mw, height: mh, colorType: ColorType.RGBA_8888, alphaType: AlphaType.Unpremul,
    })
    if (!px) return uri

    // foto completa con la corrección
    const lienzo = Skia.Surface.Make(w, h)
    if (!lienzo) return uri
    const pintura = Skia.Paint()
    pintura.setColorFilter(Skia.ColorFilter.MakeMatrix(calcularMatriz(px)))
    pintura.setImageFilter(Skia.ImageFilter.MakeMatrixConvolution(3, 3, ENFOQUE, 1, 0, 1, 1, TileMode.Clamp, false))
    lienzo.getCanvas().drawImage(imagen, 0, 0, pintura)
    lienzo.flush()
    const jpeg = lienzo.makeImageSnapshot().encodeToBytes(ImageFormat.JPEG, CALIDAD)

    const salida = new File(Paths.cache, `mejorada-${Date.now()}.jpg`)
    await salida.write(jpeg)
    return salida.uri
  } catch (e) {
    console.warn('No se pudo mejorar la foto', e)
    return uri
  }
}
