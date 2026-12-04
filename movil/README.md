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
│   ├── (tabs)/            pestañas: Hoy, Armario, Asistente, Ajustes
│   ├── prenda.tsx         agregar, editar o borrar una prenda (con foto)
│   └── historial.tsx      lo que te has puesto
├── components/            botones, tarjetas, chips, fotos de outfits
├── constants/theme.ts     colores (los mismos de la web)
├── constants/colores.ts   paleta, estampados, formalidad, calidez
└── lib/
    ├── supabase.ts        conexión, fotos firmadas, mensajes de error
    ├── sesion.tsx         sesión disponible en toda la app
    ├── fotos.ts           cámara/galería, comprimir y subir fotos
    ├── motor.ts, clima.ts copias de supabase/functions/mcp/ (no editar aquí)
```

## Revisar antes de subir cambios

```bash
npx tsc --noEmit && npx expo lint && npx expo-doctor
```

Las llaves de `.env` son públicas (la seguridad la dan las políticas RLS de Supabase).

## Generar el APK (EAS, gratis)

La primera vez (pide tu cuenta de expo.dev; créala gratis si no tienes):

```bash
cd movil
npx eas-cli@latest login
npx eas-cli@latest init     # conecta el proyecto con tu cuenta (agrega el projectId a app.json)
```

Cada vez que quieras un APK nuevo:

```bash
npx eas-cli@latest build -p android --profile preview
```

Tarda unos 10–20 min en la nube. Al terminar muestra un enlace y un QR: ábrelo en el Android, descarga el APK e instálalo (permite "instalar apps desconocidas"; si Play Protect avisa, toca "Instalar de todas formas"). Las llaves públicas de Supabase ya están en `eas.json`.

Para compartirla con testers, mándales ese mismo enlace (o el de la página del build en expo.dev).
