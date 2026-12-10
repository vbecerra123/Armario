# Plan · Armario IA también para iPhone (Fases i1 a i6)

> Escrito el 2026-12-10. Sigue las reglas de `CLAUDE.md`: por fases, mostrar el resultado de cada una y esperar el "ok".
> Situación de partida: no hay Mac todavía; sí hay cuenta de Apple Developer.

## La decisión: una sola app con Kotlin Multiplatform + Compose Multiplatform

La app Android ya está hecha en Kotlin y Jetpack Compose. Con **Kotlin Multiplatform (KMP)** y **Compose Multiplatform (CMP)**
el mismo código Kotlin (datos, reglas y pantallas) corre en Android y en iPhone. Compose Multiplatform para iOS es estable
desde la versión 1.8.0 (mayo de 2025).

| Opción | Qué implica | Por qué sí / no |
|---|---|---|
| **KMP + Compose Multiplatform** (elegida) | Se mueve el código actual a un módulo compartido; cada plataforma pone solo lo suyo (cámara, quitar fondo, widget, avisos) | Es literalmente la misma app: una función nueva se escribe una vez. Se reutiliza ~80–90 % del código |
| App nativa en SwiftUI | Escribir todo otra vez en Swift | Dos apps que mantener por separado; cada fase se haría dos veces |
| Solo la web en el iPhone | Ya existe; se puede "Agregar a la pantalla de inicio" | Sirve como puente mientras tanto, pero no tiene widget, avisos ni cámara nativa |

**Recomendación:** hacer la migración **antes** de las Fases 12 a 19. Cada función que se agregue solo para Android
habría que portarla después.

## Lo que se comparte y lo que no

| Parte | Compartido (commonMain) | Propio de cada plataforma |
|---|---|---|
| Modelos, `Catalogos.kt`, reglas (`ReglasHoy`, `ReglasArmario`, `ReglasAviso`…), errores | ✅ | |
| Supabase (`supabase-kt` es multiplataforma), Ktor, kotlinx.serialization | ✅ | Motor HTTP: OkHttp (Android) / Darwin (iOS) |
| ViewModels y pantallas Compose, tema, fuente Plus Jakarta Sans, íconos | ✅ | |
| Imágenes con Coil 3 (multiplataforma) | ✅ | |
| Preferencias (DataStore es multiplataforma) | ✅ | Ruta del archivo |
| Fechas (`java.time` → `kotlinx-datetime`), UUID, Base64, quitar tildes | ✅ (cambiando librerías de Java por las de Kotlin) | |
| Elegir foto y cámara | interfaz común | Photo Picker / PHPicker y UIImagePickerController |
| Reducir foto y orientación EXIF | interfaz común | Bitmap + ExifInterface / UIImage |
| Quitar el fondo | interfaz común | ML Kit / Vision de Apple (iOS 17+) |
| Ubicación para el clima | interfaz común | FusedLocation / CoreLocation |
| Google Calendar (permiso) | llamadas a la API ✅ | Identity de Android / Google Sign-In para iOS |
| Avisos | textos ✅ | WorkManager / notificaciones locales de iOS |
| Widget de Hoy | datos ✅ | Glance (Android) / WidgetKit en Swift (iOS, no puede ser Compose) |
| Copiar, abrir enlaces, compartir | interfaz común | Intents / UIKit |

## Sin Mac: cómo se trabaja

- **Windows no puede compilar la parte de iPhone** (Kotlin/Native para iOS solo corre en macOS).
- La solución sin comprar Mac: **GitHub Actions con máquinas macOS** compila la app de iPhone en la nube con cada push,
  corre las pruebas en un simulador de iPhone y guarda capturas de pantalla. Si el repositorio es público, es gratis;
  si es privado, gasta minutos del plan de GitHub (los de macOS cuentan ×10). **Confirmar antes de activar.**
- Con tu cuenta de Apple Developer, la misma nube puede firmar la app y subirla a **TestFlight** (la app de Apple para
  probar versiones en iPhones reales), usando una llave de la API de App Store Connect. No hace falta Mac para eso.
- Una Mac (propia, prestada o alquilada por horas) sigue siendo lo más cómodo para el diseño fino en iOS; se puede
  conseguir más adelante.

## Tu cuenta de Apple, en corto

- **Bundle ID:** el "paquete" en iOS. Propuesta: `com.vbecerra.armarioia` (igual que en Android).
- **Certificados y perfiles:** las firmas de Apple. Los crea la nube con la llave de App Store Connect; no hay que hacerlos a mano.
- **App Store Connect:** donde se crea la ficha de la app y se invita a testers por TestFlight (hasta 10 000, con un enlace).
- **Llave de App Store Connect:** se genera en App Store Connect › Usuarios y acceso › Integraciones. Es un secreto:
  va solo en los secretos de GitHub, nunca en el código (igual que las llaves de IA en Supabase).
- Te guío paso a paso cuando lleguemos a la Fase i5.

---

## Fase i1 · Estructura multiplataforma (todo en Windows, Android sigue igual)

1. Reorganizar el proyecto `android/`:
   - `shared/` (módulo KMP con destinos `androidTarget`, `iosArm64`, `iosSimulatorArm64`) con `commonMain`, `androidMain`, `iosMain`.
   - `app/` queda como la app Android (solo `MainActivity`, el widget, los avisos y lo que es solo de Android).
2. Llevar a `commonMain` los datos y las reglas: modelos, `Catalogos.kt`, `Reglas*`, `Errores.kt`, repositorios de Supabase, `ClienteIA`.
   - `java.time` → `kotlinx-datetime`; `java.util.UUID` → `kotlin.uuid.Uuid`; `java.util.Base64` → `kotlin.io.encoding.Base64`;
     `Normalizer` y formatos de fecha en español → funciones `expect/actual`.
3. Las pruebas unitarias de reglas pasan a `commonTest` (corren en Android y, en la nube, en iOS).
4. Versiones estables de Compose Multiplatform, kotlinx-datetime y el motor Ktor Darwin, verificadas al empezar.

**Listo cuando:** la app Android hace exactamente lo mismo que hoy, `assembleDebug` y las pruebas pasan, y `shared` compila para Android.

## Fase i2 · Pantallas compartidas

1. Pasar a `commonMain` el tema, la fuente y los íconos (recursos de Compose Multiplatform), los componentes y todas las
   pantallas con sus ViewModels (`lifecycle-viewmodel` es multiplataforma).
2. Navegación: verificar si Navigation 3 ya tiene versión multiplataforma estable; si no, usar la navegación de Compose
   Multiplatform (estable) manteniendo los mismos destinos.
3. Interfaces `expect/actual` (o inyectadas) para: elegir foto, cámara, reducir foto, quitar fondo, ubicación, copiar,
   abrir enlaces, compartir y permisos. En Android se conectan a lo que ya existe.

**Listo cuando:** la app Android se ve y funciona igual, pero sus pantallas viven en `shared`.

## Fase i3 · La app de iPhone, compilada en la nube

1. Crear `iosApp/` (proyecto de Xcode mínimo en SwiftUI que muestra la app de Compose con `ComposeUIViewController`).
2. Implementar lo de iOS en `iosMain`: PHPicker, cámara, UIImage (reducir y orientación), Vision para quitar el fondo,
   CoreLocation, portapapeles, abrir enlaces y compartir.
3. Flujo de GitHub Actions en macOS: compila `shared` para iOS, corre las pruebas en el simulador, arma la app para
   simulador y guarda capturas de Hoy, Armario y Ajustes. **(Antes de subirlo te muestro el archivo y confirmamos el costo.)**

**Listo cuando:** la nube compila la app de iPhone sin errores y las capturas muestran Hoy con el clima y tu armario.

## Fase i4 · Lo que es propio de iPhone

1. Entrar con la sesión (misma Supabase), guardar la sesión en el Llavero de iOS.
2. Google Calendar en iOS: cliente OAuth de tipo **iOS** en Google Cloud (con el Bundle ID) y Google Sign-In para iOS.
3. Avisos: notificaciones locales de iOS (aviso de la mañana y de la noche). iOS limita el trabajo en segundo plano:
   el texto se arma con lo último que vio la app y se actualiza cuando iOS lo permita.
4. Widget de Hoy con WidgetKit (Swift), leyendo el mismo resumen del día a través de un "App Group".

**Listo cuando:** en el simulador (en la nube) funcionan login, armario con fotos, Hoy, Calendario y Ajustes.

## Fase i5 · TestFlight (en tu iPhone, sin Mac)

1. Te guío para: crear el Bundle ID, la ficha en App Store Connect y la llave de la API.
2. Guardar la llave como secreto de GitHub y agregar al flujo la firma y la subida a TestFlight.
3. Instalar TestFlight en tu iPhone y probar.

**Listo cuando:** la app está en tu iPhone por TestFlight y ves tu armario real.

## Fase i6 · Pulido y App Store

- Ícono y pantalla de inicio de iOS, textos de permisos en español (`Info.plist`), modo oscuro, tamaños de iPad si se quiere.
- Ficha de App Store: capturas, descripción, política de privacidad (la de la web), "App Privacy" de Apple.
- Revisión de Apple y publicación.

## Riesgos

| Riesgo | Plan |
|---|---|
| Sin Mac no se ve la app en vivo | Capturas automáticas en la nube y TestFlight en tu iPhone; Mac alquilada por horas si hace falta diseño fino |
| La migración puede romper algo de Android | Fases i1 e i2 no cambian nada visible; se prueban en el emulador como siempre antes de seguir |
| Quitar el fondo en iOS necesita iOS 17+ | En versiones anteriores se usa solo la corrección de color (como hoy cuando ML Kit no encuentra la prenda) |
| Minutos de GitHub Actions en macOS | Confirmar si el repositorio es público; si es privado, correr el flujo solo cuando se pida |
