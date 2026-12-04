import { LinearGradient } from 'expo-linear-gradient'
import { useState } from 'react'
import { KeyboardAvoidingView, Platform, Pressable, StyleSheet, Text, TextInput, View } from 'react-native'

import { Boton, Mensaje, Pantalla, Tarjeta, Texto } from '@/components/ui'
import { Degradado, Espacio, useTema } from '@/constants/theme'
import { supabase, traducir, URL_WEB } from '@/lib/supabase'

type Modo = 'entrar' | 'registro' | 'recuperar'

export default function Login() {
  const t = useTema()
  const [modo, setModo] = useState<Modo>('entrar')
  const [apodo, setApodo] = useState('')
  const [email, setEmail] = useState('')
  const [clave, setClave] = useState('')
  const [msg, setMsg] = useState<{ texto: string; tipo: 'error' | 'ok' }>({ texto: '', tipo: 'error' })
  const [cargando, setCargando] = useState(false)

  const campo = [estilos.campo, { color: t.texto, backgroundColor: t.fondo, borderColor: t.borde }]

  async function enviar() {
    const correo = email.trim()
    if (!/^\S+@\S+\.\S+$/.test(correo)) return setMsg({ texto: 'Escribe un correo válido.', tipo: 'error' })
    if (modo !== 'recuperar' && clave.length < 8) return setMsg({ texto: 'La contraseña debe tener al menos 8 caracteres.', tipo: 'error' })
    setCargando(true); setMsg({ texto: '', tipo: 'error' })
    try {
      if (modo === 'entrar') {
        const { error } = await supabase.auth.signInWithPassword({ email: correo, password: clave })
        if (error) throw error
        // La sesión cambia y el navegador muestra la app solo.
      } else if (modo === 'registro') {
        const { data, error } = await supabase.auth.signUp({ email: correo, password: clave, options: { data: { apodo: apodo.trim() } } })
        if (error) throw error
        if (!data.session) setMsg({ texto: 'Te enviamos un correo para confirmar tu cuenta. Ábrelo y vuelve aquí.', tipo: 'ok' })
      } else {
        const { error } = await supabase.auth.resetPasswordForEmail(correo, { redirectTo: URL_WEB })
        if (error) throw error
        setMsg({ texto: 'Si el correo existe, te llegará un enlace para cambiar la contraseña.', tipo: 'ok' })
      }
    } catch (e) {
      setMsg({ texto: traducir((e as Error).message), tipo: 'error' })
    } finally {
      setCargando(false)
    }
  }

  return (
    <KeyboardAvoidingView style={{ flex: 1 }} behavior={Platform.OS === 'ios' ? 'padding' : undefined}>
      <Pantalla>
        <View style={estilos.hero}>
          <LinearGradient colors={Degradado} start={{ x: 0, y: 0 }} end={{ x: 1, y: 1 }} style={estilos.logo}>
            <Text style={estilos.logoLetra}>A</Text>
          </LinearGradient>
          <Text style={[estilos.marca, { color: t.texto }]}>Armario IA</Text>
          <Texto suave style={{ textAlign: 'center' }}>Tu ropa, el clima y tu día: outfits pensados para ti.</Texto>
        </View>

        <Tarjeta>
          {modo !== 'recuperar' && (
            <View style={[estilos.tabs, { backgroundColor: t.fondo }]}>
              {(['entrar', 'registro'] as const).map((m) => (
                <Pressable key={m} accessibilityRole="tab" accessibilityState={{ selected: modo === m }} onPress={() => { setModo(m); setMsg({ texto: '', tipo: 'error' }) }}
                  style={[estilos.tab, modo === m && { backgroundColor: t.tarjeta }]}>
                  <Text style={{ color: modo === m ? t.texto : t.suave, fontWeight: '700' }}>{m === 'entrar' ? 'Entrar' : 'Crear cuenta'}</Text>
                </Pressable>
              ))}
            </View>
          )}

          {modo === 'registro' && (
            <TextInput value={apodo} onChangeText={setApodo} placeholder="¿Cómo te llamamos?" placeholderTextColor={t.suave}
              autoComplete="nickname" style={campo} accessibilityLabel="Apodo" />
          )}
          <TextInput value={email} onChangeText={setEmail} placeholder="Correo" placeholderTextColor={t.suave}
            autoComplete="email" keyboardType="email-address" autoCapitalize="none" autoCorrect={false} textContentType="emailAddress"
            style={campo} accessibilityLabel="Correo" />
          {modo !== 'recuperar' && (
            <TextInput value={clave} onChangeText={setClave} placeholder="Contraseña" placeholderTextColor={t.suave} secureTextEntry
              autoComplete={modo === 'registro' ? 'new-password' : 'current-password'} style={campo} accessibilityLabel="Contraseña"
              onSubmitEditing={enviar} />
          )}

          <Mensaje texto={msg.texto} tipo={msg.tipo} />
          <Boton texto={{ entrar: 'Entrar', registro: 'Crear cuenta', recuperar: 'Enviar enlace' }[modo]} alPresionar={enviar} cargando={cargando} />

          <Pressable accessibilityRole="button" onPress={() => { setModo(modo === 'recuperar' ? 'entrar' : 'recuperar'); setMsg({ texto: '', tipo: 'error' }) }}
            style={{ paddingVertical: Espacio.tres }}>
            <Text style={{ color: t.acento, fontWeight: '600', textAlign: 'center' }}>
              {modo === 'recuperar' ? 'Volver a entrar' : 'Olvidé mi contraseña'}
            </Text>
          </Pressable>
        </Tarjeta>
      </Pantalla>
    </KeyboardAvoidingView>
  )
}

const estilos = StyleSheet.create({
  hero: { alignItems: 'center', marginTop: Espacio.seis, marginBottom: Espacio.cinco, gap: Espacio.dos },
  logo: { width: 72, height: 72, borderRadius: 24, alignItems: 'center', justifyContent: 'center', marginBottom: Espacio.dos },
  logoLetra: { color: '#fff', fontSize: 34, fontWeight: '800' },
  marca: { fontSize: 30, fontWeight: '800', letterSpacing: -0.5 },
  tabs: { flexDirection: 'row', borderRadius: 14, padding: 4, marginBottom: Espacio.cuatro },
  tab: { flex: 1, paddingVertical: 10, borderRadius: 11, alignItems: 'center' },
  campo: { borderWidth: 1.5, borderRadius: 14, paddingHorizontal: 14, paddingVertical: 12, fontSize: 16, marginBottom: Espacio.tres },
})
