import { Image } from 'expo-image'
import { useCallback, useMemo, useState } from 'react'
import { router, useFocusEffect } from 'expo-router'
import { LinearGradient } from 'expo-linear-gradient'
import { FlatList, Pressable, RefreshControl, ScrollView, StyleSheet, Text, useWindowDimensions, View } from 'react-native'
import { SafeAreaView } from 'react-native-safe-area-context'

import { Chip, estilos as ui, Mensaje, Titulo } from '@/components/ui'
import { BottomTabInset, Degradado, Espacio, MaxContentWidth, Radio, useTema } from '@/constants/theme'
import { firmarFotos, supabase, traducir } from '@/lib/supabase'

const GRUPOS: [string, string][] = [
  ['todo', 'Todo'], ['superior', 'Arriba'], ['inferior', 'Abajo'], ['completo', 'Vestidos y enterizos'],
  ['abrigo', 'Abrigos'], ['calzado', 'Calzado'], ['accesorio', 'Accesorios'], ['pijama', 'Pijamas'], ['deporte', 'Deporte'],
]
const ESTADOS: Record<string, string> = { lavanderia: 'En lavandería', prestada: 'Prestada' }

type PrendaLista = {
  id: string; nombre: string; categoria: string; grupo: string; colores: string[]; estado: string
  favorita: boolean; foto_path: string | null; veces_usada: number
}

export default function Armario() {
  const t = useTema()
  const { width } = useWindowDimensions()
  const [prendas, setPrendas] = useState<PrendaLista[]>([])
  const [urls, setUrls] = useState<Record<string, string>>({})
  const [filtro, setFiltro] = useState('todo')
  const [msg, setMsg] = useState('')
  const [cargando, setCargando] = useState(true)

  const cargar = useCallback(async () => {
    setCargando(true)
    const { data, error } = await supabase.from('v_prendas')
      .select('id, nombre, categoria, grupo, colores, estado, favorita, foto_path, veces_usada')
      .neq('estado', 'archivada').order('grupo').order('nombre')
    if (error) setMsg(traducir(error.message))
    else { setPrendas(data); setUrls(await firmarFotos(data.map((p) => p.foto_path))); setMsg('') }
    setCargando(false)
  }, [])

  // Recarga cada vez que se abre la pestaña (por ejemplo, después de cambiar algo en otra)
  useFocusEffect(useCallback(() => { cargar() }, [cargar]))

  const lista = useMemo(() => prendas.filter((p) => filtro === 'todo' || p.grupo === filtro), [prendas, filtro])
  const columnas = Math.max(2, Math.floor(Math.min(width, MaxContentWidth) / 180))

  return (
    <SafeAreaView edges={['top']} style={{ flex: 1, backgroundColor: t.fondo }}>
      <FlatList
        data={lista}
        key={columnas}
        numColumns={columnas}
        keyExtractor={(p) => p.id}
        contentContainerStyle={[ui.contenido, { paddingBottom: BottomTabInset + Espacio.seis }]}
        columnWrapperStyle={{ gap: Espacio.tres }}
        refreshControl={<RefreshControl refreshing={cargando} onRefresh={cargar} tintColor={t.acento} />}
        ListHeaderComponent={
          <View>
            <Titulo sub={`${prendas.length} prendas`}>Mi armario</Titulo>
            <ScrollView horizontal showsHorizontalScrollIndicator={false} contentContainerStyle={{ gap: Espacio.dos, paddingBottom: Espacio.cuatro }}>
              {GRUPOS.map(([g, nombre]) => <Chip key={g} texto={nombre} activo={filtro === g} alPresionar={() => setFiltro(g)} />)}
            </ScrollView>
            <Mensaje texto={msg} />
          </View>
        }
        ListEmptyComponent={cargando ? undefined : (
          <Text style={{ color: t.suave, textAlign: 'center', paddingVertical: Espacio.seis }}>
            {prendas.length ? 'No hay prendas en este grupo.' : 'Tu armario está vacío. Toca "+ Agregar" para registrar tu primera prenda con foto.'}
          </Text>
        )}
        renderItem={({ item: p }) => {
          const url = p.foto_path ? urls[p.foto_path] : undefined
          return (
            <Pressable onPress={() => router.push({ pathname: '/prenda', params: { id: p.id } })}
              accessibilityRole="button" accessibilityLabel={`Editar ${p.nombre}, ${p.categoria}${p.favorita ? ', favorita' : ''}`}
              style={({ pressed }) => [estilos.tarjeta, { backgroundColor: t.tarjeta, borderColor: t.borde, flex: 1 / columnas, opacity: pressed ? 0.85 : 1 }]}>
              <View style={[estilos.marco, { backgroundColor: t.fondo2 }]}>
                {url
                  ? <Image source={url} contentFit="cover" transition={200} style={StyleSheet.absoluteFill} />
                  : <Text style={estilos.sinFoto}>{p.categoria}</Text>}
                {ESTADOS[p.estado] ? <Text style={estilos.etiqueta}>{ESTADOS[p.estado]}</Text> : null}
                {p.favorita ? <Text style={estilos.fav}>★</Text> : null}
              </View>
              <Text numberOfLines={2} style={[estilos.nombre, { color: t.texto }]}>{p.nombre}</Text>
              <Text style={{ color: t.suave, fontSize: 12, paddingHorizontal: 10, paddingBottom: 10 }}>
                {p.categoria} · usada {p.veces_usada} {p.veces_usada === 1 ? 'vez' : 'veces'}
              </Text>
            </Pressable>
          )
        }}
      />
      <Pressable accessibilityRole="button" accessibilityLabel="Agregar prenda" onPress={() => router.push('/prenda')}
        style={({ pressed }) => [estilos.flotante, { transform: [{ scale: pressed ? 0.95 : 1 }] }]}>
        <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.flotanteFondo}>
          <Text style={{ color: '#fff', fontWeight: '800', fontSize: 16 }}>+ Agregar</Text>
        </LinearGradient>
      </Pressable>
    </SafeAreaView>
  )
}

const estilos = StyleSheet.create({
  tarjeta: { borderRadius: Radio, borderWidth: 1, overflow: 'hidden', marginBottom: Espacio.tres },
  marco: { aspectRatio: 3 / 4, alignItems: 'center', justifyContent: 'center' },
  sinFoto: { backgroundColor: 'rgba(255,255,255,0.9)', color: '#1c1530', paddingHorizontal: 10, paddingVertical: 3, borderRadius: 999, fontSize: 12, fontWeight: '600', overflow: 'hidden' },
  etiqueta: { position: 'absolute', left: 8, top: 8, backgroundColor: 'rgba(15,10,30,0.75)', color: '#fff', fontSize: 11, fontWeight: '600', paddingHorizontal: 8, paddingVertical: 2, borderRadius: 999, overflow: 'hidden' },
  fav: { position: 'absolute', right: 8, top: 4, color: '#fbbf24', fontSize: 20 },
  nombre: { fontSize: 15, fontWeight: '700', paddingHorizontal: 10, paddingTop: 8 },
  flotante: { position: 'absolute', right: Espacio.cuatro, bottom: BottomTabInset + Espacio.cuatro, borderRadius: 999, elevation: 6,
    shadowColor: '#7c3aed', shadowOpacity: 0.4, shadowRadius: 12, shadowOffset: { width: 0, height: 6 } },
  flotanteFondo: { borderRadius: 999, paddingVertical: 14, paddingHorizontal: 22 },
})
