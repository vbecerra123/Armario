import { DarkTheme, DefaultTheme, Stack, ThemeProvider } from 'expo-router'
import * as SplashScreen from 'expo-splash-screen'
import { StatusBar } from 'expo-status-bar'
import { useEffect } from 'react'
import { useColorScheme } from 'react-native'

import { Colors } from '@/constants/theme'
import { SesionProvider, useSesion } from '@/lib/sesion'

SplashScreen.preventAutoHideAsync()

export default function RootLayout() {
  return (
    <SesionProvider>
      <Navegador />
    </SesionProvider>
  )
}

function Navegador() {
  const { session, cargando } = useSesion()
  const oscuro = useColorScheme() === 'dark'
  const c = Colors[oscuro ? 'dark' : 'light']
  const base = oscuro ? DarkTheme : DefaultTheme

  useEffect(() => {
    if (!cargando) SplashScreen.hideAsync()
  }, [cargando])

  if (cargando) return null

  return (
    <ThemeProvider value={{ ...base, colors: { ...base.colors, background: c.fondo, card: c.tarjeta, text: c.texto, primary: c.acento, border: c.borde } }}>
      <StatusBar style={oscuro ? 'light' : 'dark'} />
      <Stack screenOptions={{ headerShown: false }}>
        {/* Con sesión: la app. Sin sesión: solo el login. */}
        <Stack.Protected guard={!!session}>
          <Stack.Screen name="(tabs)" />
          <Stack.Screen name="prenda" options={{ presentation: 'modal' }} />
          <Stack.Screen name="historial" options={{ presentation: 'modal' }} />
        </Stack.Protected>
        <Stack.Protected guard={!session}>
          <Stack.Screen name="login" />
        </Stack.Protected>
      </Stack>
    </ThemeProvider>
  )
}
