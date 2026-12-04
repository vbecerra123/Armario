// Colores de Armario IA: los mismos de la web ("moderno y vibrante").
import { Platform, useColorScheme } from 'react-native'

export const Degradado = ['#7c3aed', '#ec4899', '#f97316'] as const

export const Colors = {
  light: {
    fondo: '#f6f4ff',
    fondo2: '#ede9fe',
    tarjeta: '#ffffff',
    texto: '#1c1530',
    suave: '#6b6585',
    borde: 'rgba(124, 58, 237, 0.16)',
    acento: '#7c3aed',
    ok: '#059669',
    error: '#e11d48',
  },
  dark: {
    fondo: '#0d0a1a',
    fondo2: '#181232',
    tarjeta: '#1c1634',
    texto: '#f4f1ff',
    suave: '#a8a1c7',
    borde: 'rgba(196, 181, 253, 0.16)',
    acento: '#a78bfa',
    ok: '#34d399',
    error: '#fb7185',
  },
} as const

export type Paleta = (typeof Colors)['light'] | (typeof Colors)['dark']

export function useTema(): Paleta {
  return Colors[useColorScheme() === 'dark' ? 'dark' : 'light']
}

export const Espacio = { uno: 4, dos: 8, tres: 12, cuatro: 16, cinco: 24, seis: 32 } as const
export const Radio = 20

/** Espacio para que el contenido no quede debajo de la barra de pestañas. */
export const BottomTabInset = Platform.select({ ios: 50, android: 80 }) ?? 0
/** En web las pestañas van arriba: espacio para que no tapen el título. */
export const TopTabInset = Platform.select({ web: 72 }) ?? 0
export const MaxContentWidth = 800
