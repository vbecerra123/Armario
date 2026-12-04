import { LinearGradient } from 'expo-linear-gradient'
import { useRef, useState } from 'react'
import { ActivityIndicator, FlatList, KeyboardAvoidingView, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native'
import { SafeAreaView } from 'react-native-safe-area-context'

import { FotosOutfit, type PrendaFoto } from '@/components/fotos-outfit'
import { BottomTabInset, Degradado, Espacio, MaxContentWidth, TopTabInset, useTema, type Paleta } from '@/constants/theme'
import { firmarFotos, supabase } from '@/lib/supabase'

type Outfit = { titulo: string; prendas: PrendaFoto[] }
type Msg = { role: 'user' | 'assistant'; content: string; error?: boolean; outfits?: Outfit[] }

const RAPIDAS = [
  ['👗 ¿Qué me pongo hoy?', '¿Qué me pongo hoy? Revisa el clima y propónme 2 o 3 outfits con mi ropa.'],
  ['🌧️ ¿Va a llover hoy?', '¿Cómo está el clima hoy en mi ciudad? ¿Necesito algo para la lluvia?'],
  ['🧺 Resumen de mi armario', 'Dame un resumen de mi armario y dime qué prendas me harían falta.'],
  ['🔁 Lo que no he usado', '¿Qué prendas no he usado últimamente? Propónme cómo combinarlas.'],
]

export default function Asistente() {
  const t = useTema()
  const [mensajes, setMensajes] = useState<Msg[]>([])
  const [texto, setTexto] = useState('')
  const [ocupado, setOcupado] = useState(false)
  const [urls, setUrls] = useState<Record<string, string>>({})
  const lista = useRef<FlatList<Msg>>(null)

  async function enviar(pregunta: string) {
    pregunta = pregunta.trim()
    if (!pregunta || ocupado) return
    const historial = [...mensajes.filter((m) => !m.error), { role: 'user' as const, content: pregunta }]
    setMensajes(historial); setTexto(''); setOcupado(true)
    try {
      const { data, error } = await supabase.functions.invoke('asistente', {
        body: { mensajes: historial.map(({ role, content }) => ({ role, content })), detalle: 'breve' },
      })
      if (error) {
        let cuerpo: { error?: string } | null = null
        try { cuerpo = await error.context?.json?.() } catch { /* sin cuerpo */ }
        throw new Error(cuerpo?.error || 'No pude conectarme con el asistente. Revisa tu internet e intenta de nuevo.')
      }
      const outfits = await cargarOutfits(data.outfits ?? [])
      setMensajes([...historial, { role: 'assistant', content: data.respuesta, outfits }])
    } catch (e) {
      setMensajes([...historial, { role: 'assistant', content: (e as Error).message, error: true }])
      setTexto(pregunta)
    } finally {
      setOcupado(false)
    }
  }

  /** Busca nombres y fotos de las prendas que el asistente quiere mostrar (RLS: solo las tuyas). */
  async function cargarOutfits(crudos: { titulo: string; prenda_ids: string[] }[]): Promise<Outfit[]> {
    const ids = [...new Set(crudos.flatMap((o) => o.prenda_ids))]
    if (!ids.length) return []
    const { data } = await supabase.from('v_prendas').select('id, nombre, categoria, foto_path').in('id', ids)
    const porId = new Map((data ?? []).map((p) => [p.id, p as PrendaFoto]))
    const nuevas = await firmarFotos((data ?? []).map((p) => p.foto_path))
    setUrls((u) => ({ ...u, ...nuevas }))
    return crudos
      .map((o) => ({ titulo: o.titulo, prendas: o.prenda_ids.map((id) => porId.get(id)).filter((p): p is PrendaFoto => !!p) }))
      .filter((o) => o.prendas.length)
  }

  return (
    <SafeAreaView edges={['top']} style={{ flex: 1, backgroundColor: t.fondo }}>
      <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
        <FlatList
          ref={lista}
          data={mensajes}
          keyExtractor={(_, i) => String(i)}
          contentContainerStyle={estilos.lista}
          onContentSizeChange={() => lista.current?.scrollToEnd({ animated: true })}
          ListEmptyComponent={
            <View style={estilos.vacio}>
              <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.orbe}>
                <Text style={{ fontSize: 40 }}>✨</Text>
              </LinearGradient>
              <Text style={[estilos.vacioTitulo, { color: t.texto }]}>¿En qué te ayudo?</Text>
              <Text style={{ color: t.suave, textAlign: 'center', marginBottom: Espacio.cuatro }}>
                Pregúntame por tu ropa, el clima o qué ponerte. Consulto tu armario al instante.
              </Text>
              {RAPIDAS.map(([titulo, pregunta]) => (
                <Pressable key={titulo} accessibilityRole="button" onPress={() => enviar(pregunta)}
                  style={({ pressed }) => [estilos.rapida, { backgroundColor: t.tarjeta, borderColor: t.borde, opacity: pressed ? 0.7 : 1 }]}>
                  <Text style={{ color: t.texto, fontWeight: '600' }}>{titulo}</Text>
                </Pressable>
              ))}
            </View>
          }
          ListFooterComponent={ocupado ? (
            <View style={[estilos.burbuja, estilos.ia, { backgroundColor: t.tarjeta, borderColor: t.borde, flexDirection: 'row', gap: 8 }]}>
              <ActivityIndicator color={t.acento} /><Text style={{ color: t.suave, fontWeight: '600' }}>Pensando…</Text>
            </View>
          ) : undefined}
          renderItem={({ item: m }) => m.role === 'user' ? (
            <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={[estilos.burbuja, estilos.yo]}>
              <Text style={{ color: '#fff', fontSize: 15, lineHeight: 22 }}>{m.content}</Text>
            </LinearGradient>
          ) : (
            <View>
              <View style={[estilos.burbuja, estilos.ia, { backgroundColor: t.tarjeta, borderColor: m.error ? t.error : t.borde }]}>
                {m.error ? <Text style={{ color: t.error }}>{m.content}</Text> : <Markdown texto={m.content} t={t} />}
              </View>
              {m.outfits?.map((o, i) => (
                <View key={i} style={[estilos.outfit, { backgroundColor: t.tarjeta, borderColor: t.borde }]}>
                  <Text style={{ color: t.texto, fontWeight: '700', marginBottom: Espacio.dos }}>{o.titulo}</Text>
                  <FotosOutfit prendas={o.prendas} urls={urls} />
                </View>
              ))}
            </View>
          )}
        />
        <View style={[estilos.entrada, { backgroundColor: t.tarjeta, borderColor: t.borde }]}>
          <TextInput value={texto} onChangeText={setTexto} placeholder="Escribe tu pregunta…" placeholderTextColor={t.suave}
            multiline maxLength={2000} accessibilityLabel="Tu pregunta" style={[estilos.campo, { color: t.texto }]} />
          <Pressable accessibilityRole="button" accessibilityLabel="Enviar" disabled={ocupado || !texto.trim()} onPress={() => enviar(texto)}
            style={{ opacity: ocupado || !texto.trim() ? 0.5 : 1 }}>
            <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.enviar}>
              <Text style={{ color: '#fff', fontSize: 20, fontWeight: '700' }}>→</Text>
            </LinearGradient>
          </Pressable>
        </View>
      </KeyboardAvoidingView>
    </SafeAreaView>
  )
}

/** Markdown mínimo: párrafos, viñetas y **negritas**. */
function Markdown({ texto, t }: { texto: string; t: Paleta }) {
  const enLinea = (s: string) => s.split(/(\*\*[^*]+\*\*)/g).map((parte, i) =>
    parte.startsWith('**') && parte.endsWith('**') ? <Text key={i} style={{ fontWeight: '800' }}>{parte.slice(2, -2)}</Text> : parte)
  return (
    <View style={{ gap: 6 }}>
      {texto.split('\n').filter((l) => l.trim()).map((linea, i) => {
        const vineta = linea.match(/^\s*(?:[-*•]|\d+[.)])\s+(.*)/)
        return (
          <View key={i} style={{ flexDirection: 'row', gap: 6, paddingLeft: vineta ? 4 : 0 }}>
            {vineta ? <Text style={{ color: t.acento, fontSize: 15, lineHeight: 22 }}>•</Text> : null}
            <Text style={{ color: t.texto, fontSize: 15, lineHeight: 22, flex: 1 }}>{enLinea(vineta ? vineta[1] : linea.replace(/^#+\s*/, ''))}</Text>
          </View>
        )
      })}
    </View>
  )
}

const estilos = StyleSheet.create({
  lista: { padding: Espacio.cuatro, paddingTop: Espacio.cuatro + TopTabInset, gap: Espacio.tres, flexGrow: 1, width: '100%', maxWidth: MaxContentWidth, alignSelf: 'center' },
  vacio: { flex: 1, alignItems: 'stretch', justifyContent: 'center', paddingVertical: Espacio.cinco },
  orbe: { width: 88, height: 88, borderRadius: 44, alignItems: 'center', justifyContent: 'center', alignSelf: 'center', marginBottom: Espacio.cuatro },
  vacioTitulo: { fontSize: 26, fontWeight: '800', textAlign: 'center', marginBottom: 6 },
  rapida: { borderWidth: 1, borderRadius: 16, padding: Espacio.cuatro, marginBottom: Espacio.dos },
  burbuja: { maxWidth: '88%', borderRadius: 22, paddingVertical: 12, paddingHorizontal: 16 },
  yo: { alignSelf: 'flex-end', borderBottomRightRadius: 6 },
  ia: { alignSelf: 'flex-start', borderWidth: 1, borderBottomLeftRadius: 6 },
  outfit: { borderWidth: 1, borderRadius: 18, padding: Espacio.tres, marginTop: Espacio.dos },
  entrada: { flexDirection: 'row', alignItems: 'flex-end', gap: 8, margin: Espacio.tres, marginBottom: BottomTabInset + Espacio.dos, padding: 6, borderRadius: 24, borderWidth: 1.5 },
  campo: { flex: 1, fontSize: 16, maxHeight: 140, paddingHorizontal: 10, paddingVertical: 10 },
  enviar: { width: 46, height: 46, borderRadius: 18, alignItems: 'center', justifyContent: 'center' },
})
