import { Image } from 'expo-image'
import { Text, View } from 'react-native'

import { Espacio, useTema } from '@/constants/theme'

export type PrendaFoto = { id: string; nombre: string; categoria: string; foto_path?: string | null }

/** Fila de fotos de las prendas de un outfit (o su categoría si no tiene foto). */
export function FotosOutfit({ prendas, urls }: { prendas: PrendaFoto[]; urls: Record<string, string> }) {
  const t = useTema()
  return (
    <View style={{ flexDirection: 'row', flexWrap: 'wrap', gap: Espacio.dos }}>
      {prendas.map((p) => {
        const url = p.foto_path ? urls[p.foto_path] : undefined
        return (
          <View key={p.id} style={{ width: 76 }}>
            {url ? (
              <Image source={url} accessibilityLabel={p.nombre} contentFit="cover" transition={200}
                style={{ width: 76, aspectRatio: 3 / 4, borderRadius: 12, backgroundColor: t.fondo2 }} />
            ) : (
              <View style={{ width: 76, aspectRatio: 3 / 4, borderRadius: 12, backgroundColor: t.fondo2, alignItems: 'center', justifyContent: 'center' }}>
                <Text style={{ color: t.suave, fontSize: 11 }}>{p.categoria}</Text>
              </View>
            )}
            <Text numberOfLines={2} style={{ color: t.suave, fontSize: 11, marginTop: 4 }}>{p.nombre}</Text>
          </View>
        )
      })}
    </View>
  )
}
