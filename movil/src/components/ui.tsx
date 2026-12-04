import { LinearGradient } from 'expo-linear-gradient'
import type { ReactNode } from 'react'
import {
  ActivityIndicator,
  Pressable,
  RefreshControl,
  ScrollView,
  StyleSheet,
  Text,
  type StyleProp,
  type TextProps,
  type ViewStyle,
  View,
} from 'react-native'
import { SafeAreaView } from 'react-native-safe-area-context'

import { BottomTabInset, Degradado, Espacio, MaxContentWidth, Radio, TopTabInset, useTema } from '@/constants/theme'

/** Pantalla con fondo del tema, márgenes y espacio para la barra de pestañas. */
export function Pantalla({ children, alRefrescar, refrescando = false }: {
  children: ReactNode
  alRefrescar?: () => void
  refrescando?: boolean
}) {
  const t = useTema()
  return (
    <SafeAreaView edges={['top']} style={{ flex: 1, backgroundColor: t.fondo }}>
      <ScrollView
        contentInsetAdjustmentBehavior="automatic"
        keyboardShouldPersistTaps="handled"
        contentContainerStyle={estilos.contenido}
        refreshControl={alRefrescar ? <RefreshControl refreshing={refrescando} onRefresh={alRefrescar} tintColor={t.acento} /> : undefined}>
        {children}
      </ScrollView>
    </SafeAreaView>
  )
}

export function Titulo({ children, sub }: { children: ReactNode; sub?: string }) {
  const t = useTema()
  return (
    <View style={{ marginBottom: Espacio.cuatro }}>
      <Text style={[estilos.titulo, { color: t.texto }]}>{children}</Text>
      {sub ? <Text style={{ color: t.suave, fontSize: 15, marginTop: 2 }}>{sub}</Text> : null}
    </View>
  )
}

export function Texto({ suave, style, ...props }: TextProps & { suave?: boolean }) {
  const t = useTema()
  return <Text {...props} style={[{ color: suave ? t.suave : t.texto, fontSize: 15, lineHeight: 22 }, style]} />
}

export function Tarjeta({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  const t = useTema()
  return <View style={[estilos.tarjeta, { backgroundColor: t.tarjeta, borderColor: t.borde }, style]}>{children}</View>
}

/** Tarjeta con el degradado de la marca (clima, perfil). */
export function TarjetaDegradado({ children, style }: { children: ReactNode; style?: StyleProp<ViewStyle> }) {
  return (
    <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={[estilos.tarjeta, { borderWidth: 0 }, style]}>
      {children}
    </LinearGradient>
  )
}

export function Boton({ texto, alPresionar, variante = 'primario', cargando = false, deshabilitado = false, style }: {
  texto: string
  alPresionar: () => void
  variante?: 'primario' | 'secundario' | 'peligro'
  cargando?: boolean
  deshabilitado?: boolean
  style?: StyleProp<ViewStyle>
}) {
  const t = useTema()
  const inactivo = cargando || deshabilitado
  const contenido = cargando
    ? <ActivityIndicator color={variante === 'primario' ? '#fff' : t.acento} />
    : <Text style={[estilos.botonTexto, { color: variante === 'primario' ? '#fff' : variante === 'peligro' ? t.error : t.texto }]}>{texto}</Text>
  return (
    <Pressable
      accessibilityRole="button"
      accessibilityState={{ disabled: inactivo, busy: cargando }}
      disabled={inactivo}
      onPress={alPresionar}
      style={({ pressed }) => [{ opacity: inactivo ? 0.6 : 1, transform: [{ scale: pressed ? 0.97 : 1 }] }, style]}>
      {variante === 'primario' ? (
        <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.boton}>{contenido}</LinearGradient>
      ) : (
        <View style={[estilos.boton, { backgroundColor: t.tarjeta, borderWidth: 1.5, borderColor: variante === 'peligro' ? t.error : t.borde }]}>{contenido}</View>
      )}
    </Pressable>
  )
}

export function Chip({ texto, activo, alPresionar }: { texto: string; activo: boolean; alPresionar: () => void }) {
  const t = useTema()
  return (
    <Pressable accessibilityRole="button" accessibilityState={{ selected: activo }} onPress={alPresionar}>
      {activo ? (
        <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.chip}>
          <Text style={[estilos.chipTexto, { color: '#fff' }]}>{texto}</Text>
        </LinearGradient>
      ) : (
        <View style={[estilos.chip, { backgroundColor: t.tarjeta, borderWidth: 1.5, borderColor: t.borde }]}>
          <Text style={[estilos.chipTexto, { color: t.texto }]}>{texto}</Text>
        </View>
      )}
    </Pressable>
  )
}

export function Mensaje({ texto, tipo = 'error' }: { texto: string; tipo?: 'error' | 'ok' }) {
  const t = useTema()
  if (!texto) return null
  return <Text accessibilityLiveRegion="polite" style={{ color: tipo === 'error' ? t.error : t.ok, marginVertical: Espacio.dos, fontWeight: '500' }}>{texto}</Text>
}

export const estilos = StyleSheet.create({
  contenido: { padding: Espacio.cuatro, paddingTop: Espacio.cuatro + TopTabInset, paddingBottom: BottomTabInset + Espacio.seis, width: '100%', maxWidth: MaxContentWidth, alignSelf: 'center' },
  titulo: { fontSize: 32, fontWeight: '800', letterSpacing: -0.5 },
  tarjeta: { borderRadius: Radio, borderWidth: 1, padding: Espacio.cuatro, marginBottom: Espacio.cuatro, overflow: 'hidden' },
  boton: { borderRadius: 14, paddingVertical: 14, paddingHorizontal: 18, alignItems: 'center', justifyContent: 'center', minHeight: 50 },
  botonTexto: { fontSize: 16, fontWeight: '700' },
  chip: { borderRadius: 999, paddingVertical: 8, paddingHorizontal: 14 },
  chipTexto: { fontSize: 14, fontWeight: '600' },
  fila: { flexDirection: 'row', flexWrap: 'wrap', gap: Espacio.dos },
  subtitulo: { fontSize: 18, fontWeight: '700', marginBottom: Espacio.tres },
  etiqueta: { fontSize: 14, fontWeight: '600', marginBottom: 6, marginTop: Espacio.dos },
})
