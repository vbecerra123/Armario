import { router, useFocusEffect } from 'expo-router'
import { useCallback, useState } from 'react'
import { Pressable, StyleSheet, Text, View } from 'react-native'

import { FotosOutfit, type PrendaFoto } from '@/components/fotos-outfit'
import { estilos as ui, Mensaje, Pantalla, Tarjeta, Texto } from '@/components/ui'
import { Espacio, useTema } from '@/constants/theme'
import { firmarFotos, supabase, traducir } from '@/lib/supabase'

type Uso = { id: string; fecha: string; nombre: string; prendas: PrendaFoto[] }

// Lo que devuelve la consulta anidada (usos → outfit → prendas → categoría)
type Fila = {
  id: string; fecha: string
  outfits: { nombre: string; outfit_prendas: { prendas: { id: string; nombre: string; foto_path: string | null; categorias: { nombre: string } | null } | null }[] } | null
}

export default function Historial() {
  const t = useTema()
  const [usos, setUsos] = useState<Uso[] | null>(null)
  const [urls, setUrls] = useState<Record<string, string>>({})
  const [msg, setMsg] = useState('')
  const [refrescando, setRefrescando] = useState(false)

  const cargar = useCallback(async () => {
    const { data, error } = await supabase.from('usos')
      .select('id, fecha, outfits(nombre, outfit_prendas(prendas(id, nombre, foto_path, categorias(nombre))))')
      .order('fecha', { ascending: false }).order('creado', { ascending: false }).limit(60)
    if (error) return setMsg(traducir(error.message))
    const lista = (data as unknown as Fila[]).map((u) => ({
      id: u.id, fecha: u.fecha, nombre: u.outfits?.nombre ?? '',
      prendas: (u.outfits?.outfit_prendas ?? []).flatMap((op) => op.prendas ? [{
        id: op.prendas.id, nombre: op.prendas.nombre, foto_path: op.prendas.foto_path, categoria: op.prendas.categorias?.nombre ?? '',
      }] : []),
    }))
    setUrls(await firmarFotos(lista.flatMap((u) => u.prendas.map((p) => p.foto_path))))
    setUsos(lista)
  }, [])

  useFocusEffect(useCallback(() => { cargar() }, [cargar]))

  const fecha = (f: string) => new Date(`${f}T12:00:00`).toLocaleDateString('es-CO', { weekday: 'long', day: 'numeric', month: 'long' })

  return (
    <Pantalla alRefrescar={async () => { setRefrescando(true); await cargar(); setRefrescando(false) }} refrescando={refrescando}>
      <View style={estilos.cabecera}>
        <Text style={[ui.titulo, { color: t.texto, fontSize: 26 }]}>Lo que te has puesto</Text>
        <Pressable accessibilityRole="button" accessibilityLabel="Cerrar" onPress={() => router.back()} hitSlop={12}>
          <Text style={{ color: t.suave, fontSize: 28 }}>×</Text>
        </Pressable>
      </View>
      <Mensaje texto={msg} />
      {usos === null ? <Texto suave>Cargando…</Texto> : usos.length === 0 ? (
        <Tarjeta><Texto>Todavía no hay nada aquí. Cuando elijas &quot;Me lo pongo&quot; en Hoy, aparecerá en tu historial.</Texto></Tarjeta>
      ) : usos.map((u) => (
        <Tarjeta key={u.id}>
          <Text style={{ color: t.texto, fontWeight: '700', marginBottom: 2, textTransform: 'capitalize' }}>{fecha(u.fecha)}</Text>
          {u.nombre ? <Text style={{ color: t.suave, marginBottom: Espacio.tres }}>{u.nombre}</Text> : <View style={{ height: Espacio.dos }} />}
          <FotosOutfit prendas={u.prendas} urls={urls} />
        </Tarjeta>
      ))}
    </Pantalla>
  )
}

const estilos = StyleSheet.create({
  cabecera: { flexDirection: 'row', justifyContent: 'space-between', alignItems: 'center', marginBottom: Espacio.cuatro },
})
