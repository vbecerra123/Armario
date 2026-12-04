# Armario IA · app móvil (Expo)

App para Android (y web) hecha con Expo SDK 58, Expo Router y TypeScript. Usa la misma base de datos, el mismo motor de combinaciones y el mismo asistente que la web.

## Probarla en el celular (Expo Go)

```bash
cd movil
npm install          # solo la primera vez
npx expo start       # escanea el QR con Expo Go
```

El celular y el computador deben estar en la misma red WiFi. Si no se conectan: `npx expo start --tunnel`.

## Estructura

```
src/
├── app/
│   ├── _layout.tsx        sesión: muestra el login o la app
│   ├── login.tsx          entrar, crear cuenta, recuperar contraseña
│   └── (tabs)/            pestañas: Hoy, Armario, Asistente, Ajustes
├── components/            botones, tarjetas, chips, fotos de outfits
├── constants/theme.ts     colores (los mismos de la web)
└── lib/
    ├── supabase.ts        conexión, fotos firmadas, mensajes de error
    ├── sesion.tsx         sesión disponible en toda la app
    ├── motor.ts, clima.ts copias de supabase/functions/mcp/ (no editar aquí)
```

## Revisar antes de subir cambios

```bash
npx tsc --noEmit && npx expo lint && npx expo-doctor
```

Las llaves de `.env` son públicas (la seguridad la dan las políticas RLS de Supabase).
