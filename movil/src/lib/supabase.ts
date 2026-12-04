// Conexión con Supabase. La sesión se guarda en el celular (expo-sqlite/localStorage)
// y se renueva sola, así que la persona no vuelve a iniciar sesión.
import 'expo-sqlite/localStorage/install'
import { createClient } from '@supabase/supabase-js'
import { AppState, Platform } from 'react-native'

export const SUPABASE_URL = process.env.EXPO_PUBLIC_SUPABASE_URL!
export const SUPABASE_PUBLISHABLE_KEY = process.env.EXPO_PUBLIC_SUPABASE_PUBLISHABLE_KEY!
export const URL_MCP = `${SUPABASE_URL}/functions/v1/mcp`
export const URL_WEB = 'https://vbecerra123.github.io/Armario/'
export const BUCKET = 'prendas'

export const supabase = createClient(SUPABASE_URL, SUPABASE_PUBLISHABLE_KEY, {
  auth: { storage: localStorage, autoRefreshToken: true, persistSession: true, detectSessionInUrl: false },
})

// Renueva la sesión mientras la app está abierta
if (Platform.OS !== 'web') {
  AppState.addEventListener('change', (estado) => {
    if (estado === 'active') supabase.auth.startAutoRefresh()
    else supabase.auth.stopAutoRefresh()
  })
}

/** Firma las fotos privadas del bucket (válidas 1 hora). Devuelve ruta → URL. */
export async function firmarFotos(rutas: (string | null | undefined)[]): Promise<Record<string, string>> {
  const unicas = [...new Set(rutas.filter((r): r is string => !!r))]
  if (!unicas.length) return {}
  const { data } = await supabase.storage.from(BUCKET).createSignedUrls(unicas, 3600)
  const urls: Record<string, string> = {}
  for (const f of data ?? []) if (f.signedUrl && f.path) urls[f.path] = f.signedUrl
  return urls
}

/** Mensajes de error en español. */
export function traducir(m = ''): string {
  if (/invalid login credentials/i.test(m)) return 'Correo o contraseña incorrectos.'
  if (/email not confirmed/i.test(m)) return 'Primero confirma tu correo con el enlace que te enviamos.'
  if (/already registered/i.test(m)) return 'Ese correo ya tiene cuenta. Usa "Entrar".'
  if (/rate limit/i.test(m)) return 'Demasiados intentos. Espera un momento y vuelve a intentar.'
  if (/network|fetch/i.test(m)) return 'Sin conexión. Revisa tu internet e intenta de nuevo.'
  return m || 'Algo salió mal. Intenta de nuevo.'
}

/** Fecha de hoy en Bogotá, AAAA-MM-DD. */
export const hoyBogota = () => new Date().toLocaleDateString('en-CA', { timeZone: 'America/Bogota' })
