# Instrucciones para Claude en Android Studio · Armario IA (app nativa en Kotlin)

> **Decisiones tomadas en la Fase 0 (2026-12-05). Mandan sobre lo que diga el resto de este archivo:**
> - **Un solo repositorio.** La app Kotlin vive en `Armario/android/`, dentro del repositorio Armario (no en un repositorio aparte). Todo se sube a `vbecerra123/Armario`.
> - **Paquete:** `com.vbecerra.armarioia` (nuevo). Quien tenga la app de Expo debe desinstalarla una vez.
> - **Navegación:** Navigation 3 (`androidx.navigation3`, estable), la que trae la plantilla oficial de Android Studio, en lugar de Navigation Compose.
> - **compileSdk 37.2** (Compose 2026.12 pide 37.1 o más); `targetSdk 37`, `minSdk 26`.
> - **Fuente:** Plus Jakarta Sans incluida en `res/font` (licencia OFL en `assets/licencias`).
> - Hablar siempre en español, también en los avisos cortos.

Lee todo este archivo antes de hacer nada. Trabaja por fases y en orden. Al terminar cada fase, muéstrame el resultado (una captura del emulador o la salida del comando) y espera mi "ok" antes de seguir con la siguiente.

**Sistema:** Windows con PowerShell. PowerShell 5.1 no entiende `&&`: usa un comando por línea o sepáralos con `;`. Gradle se llama con `.\gradlew.bat <tarea>`.

**Capturas del emulador:** en PowerShell, `adb exec-out screencap -p > x.png` daña el PNG. Usa:
```powershell
adb shell screencap -p /sdcard/captura.png
adb pull /sdcard/captura.png
```

---

## 1. Qué es el proyecto

Una app de armario: cada persona registra su ropa con foto, y la app le sugiere outfits ("pintas") según el clima, su ánimo, sus planes y lo que ha aprendido de su estilo.

Hasta ahora solo avanzó la **web**, que está completa. La app de Expo (`Armario/movil/`) quedó a medias y se abandona. Vamos a construir la app Android **nativa en Kotlin, desde cero**, hasta que haga lo mismo que la web. El backend ya existe y funciona: no se rehace, solo se amplía.

| Parte | Dónde | Estado |
|---|---|---|
| Backend | Supabase, proyecto `jupwjapcmewyguoghkqx` (`https://jupwjapcmewyguoghkqx.supabase.co`) | Funciona: Postgres con RLS, Storage (bucket privado `prendas`) y Edge Functions |
| Código del backend | Repositorio Armario (GitHub `vbecerra123/Armario`), en mi PC: `C:\Users\Dani Becerra\Downloads\Armario`. Carpetas `supabase/migrations/` y `supabase/functions/` | Funciona |
| Web | `Armario/docs/`, publicada en https://vbecerra123.github.io/Armario/ | Funciona. **Es la referencia** de cómo se ve y qué hace cada pantalla |
| App Expo | `Armario/movil/` | Obsoleta. Solo se consulta; no se reutiliza ni se borra sin preguntarme |
| App Android (nueva) | Proyecto nuevo `ArmarioIA` en Android Studio, en su propio repositorio | Por hacer |

Copia este archivo como `CLAUDE.md` en la raíz del proyecto `ArmarioIA`, para que se cargue solo en cada sesión.

### Pantallas de la web que hay que igualar

| Web | Qué hace | Fase |
|---|---|---|
| `index.html` + `app.js` | Entrar, crear cuenta, recuperar contraseña, Google | 1 |
| `armario.html` / `armario.js` | Cuadrícula, filtros, agregar y editar prenda, fotos, Rellenar con IA, Planchar con IA | 3 y 4 |
| `hoy.html` / `hoy.js` | Clima por franjas, ánimo y plan, sugerencias, "Me lo pongo", rechazo con motivo, pinta planeada del día, Seguir en Claude | 5 |
| `armar.html` / `armar.js` | Armar la pinta paso a paso, análisis y opinión de la IA | 6 |
| `pintas.html` / `pintas.js` | Mis pintas, filtros, ★, renombrar, eliminar, "Lo que he aprendido de tu estilo" | 6 |
| `calendario.html` / `calendario.js` | Mes, pintas planeadas y usadas, Google Calendar | 7 |
| `lib/vista.js` | "✨ Ver cómo se ve junta" (imagen de la pinta con IA) | 7 |
| `asistente.html` / `asistente.js` | Chat con el asistente | 8 |
| `ajustes.html` / `ajustes.js` | Perfil, colores, apariencia, asistente, conectar con Claude, cuenta y seguridad, tus datos | 8 |

Antes de construir una pantalla, **lee su `.html` y su `.js`** para copiar los textos, el orden y el comportamiento. Usa los mismos textos en español.

---

## 2. Reglas importantes

- **Secretos.** Las llaves de IA viven solo en Supabase como secretos (`NVIDIA_API_KEY`, `NVIDIA_VLM_MODEL`, `LLM_API_KEY`, `CLOUDFLARE_ACCOUNT_ID`, `CLOUDFLARE_API_TOKEN`, etc.). Nunca van en la app, en Gradle, en `local.properties` ni en Git. La app solo usa la URL de Supabase y la *publishable key*, que son públicas: están en `Armario/docs/config.js`. Van en `BuildConfig` desde `local.properties`, y `local.properties` no se sube a Git.
- **Base de datos.** Nunca edites una migración que ya existe en `Armario/supabase/migrations/`. Crea una nueva (`AAAAMMDDHHMMSS_nombre.sql`, con fecha posterior a la última) y aplícala con `npx supabase db push --remote`.
- **Despliegue de funciones.** `npx supabase functions deploy <nombre> --no-verify-jwt`. La función valida la sesión por su cuenta. Si falla por Docker o por tiempo, agrega `--use-api`.
- **La lógica de outfits no se copia a Kotlin.** Las reglas de combinación, de clima, de estilo aprendido y de armonía de color se usan desde Edge Functions (`sugerir` en la Fase 2 y `armar` en la Fase 6), para que la web, la app y el conector MCP usen las mismas reglas.
  - Sí se copian los **datos de interfaz**: listas de colores con sus muestras, estampados, ánimos, planes, motivos de rechazo y los textos de formalidad y calidez. Van juntos en un solo archivo `Catalogos.kt`, con un comentario que diga de qué archivo de la web salió cada lista. Así es fácil mantenerlos iguales.
- **No borres datos ni archivos del usuario sin preguntarme.** Si algo falla, muéstrame el error completo antes de cambiar el enfoque.
- **Versiones.** No inventes versiones de librerías. Antes de agregar una dependencia, revisa su página oficial y usa la última versión **estable**, nunca alpha. Pon las versiones en `gradle/libs.versions.toml`.
- **Llave de firma.** La `.jks` que firma la APK no se sube a Git. Recuérdame hacer una copia de seguridad, porque sin ella no se pueden publicar actualizaciones de la app.
- **Antes de dar una fase por terminada:** `.\gradlew.bat assembleDebug` y `.\gradlew.bat testDebugUnitTest` sin errores, y la prueba en el emulador del criterio "Listo cuando".

---

## 3. Backend que ya existe (úsalo tal cual)

### Login
Supabase Auth con correo y contraseña, y Google si está configurado. Al registrarse, un trigger crea la fila en `perfiles`. Para recuperar la contraseña, la web ya maneja el enlace del correo (`docs/index.html`, evento `PASSWORD_RECOVERY`).

### Tablas
Todas tienen RLS: cada usuario solo ve sus filas.

| Tabla | Columnas y notas |
|---|---|
| `perfiles` | `id`, `apodo`, `ciudad`, `lat`, `lon`, `estilo`, `colores_favoritos[]`, `colores_evitar[]`, `onboarding_listo` |
| `categorias` | 41 filas, catálogo fijo (`id`, `nombre`, `grupo`, `orden`). Grupos: superior, inferior, completo, abrigo, calzado, accesorio, pijama, deporte |
| `ocasiones` | 12 filas, catálogo fijo (`id`, `nombre`, `orden`) |
| `prendas` | `id` uuid, `categoria_id`, `nombre`, `colores text[]` (el principal primero, en minúsculas), `estampado`, `material`, `formalidad` 1-5, `calidez` 1-5, `apta_lluvia`, `foto_path`, `estado` (disponible, lavanderia, prestada, archivada), `favorita`, `veces_usada`, `ultimo_uso`, `notas`. Máximo 500 por persona (lo controla un trigger) |
| `prenda_ocasiones` | `prenda_id`, `ocasion_id` |
| `outfits` | `origen` (ia o manual), `nombre`, `favorito`, `vista_path` (imagen generada con IA) |
| `outfit_prendas` | `outfit_id`, `prenda_id`, `capa` (base, abrigo, calzado o accesorio) |
| `dias` | Por usuario y fecha: ánimo, planes, sale_de_noche, ciudad_destino, clima jsonb. Único por (`usuario_id`, `fecha`) |
| `sugerencias` | `outfit_id`, `dia_id`, `puntaje`, `explicacion`, `estado` (propuesta, aceptada o rechazada) y `motivo_rechazo` |
| `usos` | `outfit_id`, `dia_id`, `fecha`. Un trigger suma `veces_usada` y actualiza `ultimo_uso` en las prendas |
| `pintas_planeadas` | `fecha`, `outfit_id`, `momento` (máx. 140), `evento_id` (id del evento de Google, opcional). Único por (usuario, fecha, outfit). Máximo 1000 por persona |
| `usos_ia` | Contador de topes diarios de IA. Solo se lee; lo escriben las funciones |

- **Vista `v_prendas`:** prenda + categoría + grupo + ocasiones[].
- **Fotos:** bucket privado `prendas`, máximo 5 MB por archivo.
  - Prendas: `<usuario_id>/<prenda_id>-<timestamp>.jpg`.
  - Imágenes de pintas: `<usuario_id>/pintas/<outfit_id>.jpg`.
  - Se muestran con URLs firmadas de 1 hora; pídelas en lote con `createSignedUrls`.
  - Al reemplazar o borrar una foto, se borra también el archivo viejo.

### Edge Functions
Todas reciben `Authorization: Bearer <token de la persona>`. Si fallan, responden `{ error, codigo }`. Lee el encabezado de cada `index.ts` antes de usarla.

| Función | Entrada → salida | Tope por persona en 24 h |
|---|---|---|
| `mcp` | Servidor MCP para Claude (no lo usa la app) | — |
| `analizar-prenda` | `{ imagen_base64 }` (JPEG de unos 768 px) → `{ sugerencia: { categoria_id, categoria, colores, estampado, formalidad, calidez, apta_lluvia, ocasiones[], nombre_sugerido, confianza } }`. Puede tardar hasta unos 115 s | `ANALISIS_POR_DIA` (40) |
| `planchar-prenda` | `{ imagen (~1024 px), imagen_pequena (máx. 500 px) }` → `{ imagen: base64, mime, modelo }`. No guarda nada | `PLANCHADOS_POR_DIA` (10) |
| `vestir-pinta` | `{ imagen: collage ≤500×500, modo: junta, maniqui, mujer u hombre, piezas: [{ rol, nombre, colores, en_collage }] }` → `{ imagen, mime }`. No guarda nada | `VISTAS_POR_DIA` (15) |
| `asistente` | `{ mensajes, stream? }`. Con `stream: true` responde en NDJSON: `pensando`, `herramientas`, `fin` y `error` | `ASISTENTE_POR_DIA` (60) |
| `eliminar-cuenta` | `{ confirmar: "ELIMINAR" }` → `{ eliminada: true }` | — |

**Tiempos de espera.** El cliente HTTP de la app debe esperar hasta 150 s en `analizar-prenda`, `planchar-prenda`, `vestir-pinta` y `asistente`. Configura el `HttpTimeout` de Ktor para esas llamadas; el valor por defecto es mucho menor. Cuando la función responde que se llegó al tope, muestra un mensaje claro en español.

### Motor y clima
`Armario/supabase/functions/_shared/motor.ts` (`generarCombinaciones`, `armonia`, `abrigoNecesario`, `aprenderEstilo`, `gustoPinta`) y `clima.ts` (`geocodificar`, `pronostico`), más `estilo.ts` y `planes.ts` (Fase 2). Son TypeScript puro. El clima usa Open-Meteo, que es gratis y no pide llave. `docs/lib/motor.js` y `docs/lib/clima.js` se **generan** a partir de esos archivos con esbuild (comando en el README, sección "Código compartido").

---

## 4. Tecnología de la app

- Kotlin, Jetpack Compose y Material 3. Una sola Activity, Navigation Compose, MVVM (ViewModel + StateFlow) y corrutinas. Una barra inferior con Hoy, Calendario, Armar, Armario y Ajustes; el Asistente se abre desde un botón.
- **Supabase para Kotlin** (`supabase-kt`): módulos `auth-kt`, `postgrest-kt`, `storage-kt` y `functions-kt` con su BOM, más el motor Ktor `ktor-client-okhttp`.
  - Usa la última versión estable de https://supabase.com/docs/reference/kotlin/installing.
  - Comprueba allí el `groupId` y el paquete actuales (`io.github.jan-tennert.supabase` o el que indique la versión estable). No lo supongas.
  - La versión de Ktor debe ser la que pide esa versión de supabase-kt.
- La sesión se guarda sola en el dispositivo. Verifica que se cargue al abrir la app (`autoLoadFromStorage`) y que el token se renueve solo.
- `kotlinx.serialization` para los modelos, con `@SerialName` igual a las columnas de la base.
- Coil 3 para cargar imágenes desde las URLs firmadas. Usa como clave de caché el `foto_path`, no la URL firmada, que cambia cada hora.
- **Fotos:** el Photo Picker del sistema (`PickVisualMedia`) y la cámara con `TakePicture` hacia un archivo propio a través de un `FileProvider`. Los dos son más simples que CameraX.
- **Quitar el fondo:** ML Kit Subject Segmentation, `com.google.android.gms:play-services-mlkit-subject-segmentation`. Está en beta y el modelo llega por Google Play services. Agrega `<meta-data android:name="com.google.mlkit.vision.DEPENDENCIES" android:value="subject_segment" />` en el `AndroidManifest`.
- **Diseño:** usa los colores, la tipografía y los radios de `docs/estilos.css` (el morado de la marca es `#7c3aed` y el fondo de catálogo, `#F4F1EC`). Modo claro y oscuro, como en la web.
- `minSdk 26` y `targetSdk` el más reciente estable.
- **Paquete:** pregúntamelo antes de crear el proyecto (ver la Fase 0).

---

## 5. Fases

### Fase 0 · Entorno y proyecto

1. Verifica Android Studio, el SDK y Java 17 o superior. Si no existe, crea un emulador Pixel con una imagen que incluya Google Play, porque ML Kit la necesita.
2. **Pregúntame el paquete**, con estas dos opciones:
   - **El mismo de la app Expo, `com.vbecerra123.armarioia`.** Así la app nueva reemplaza a la vieja en los teléfonos de los testers sin desinstalarla, pero solo si se firma con **la misma llave**. Esa llave está en EAS: se baja con `npx eas-cli@latest credentials` (Android › Keystore › Download), desde `Armario/movil`.
   - **Uno nuevo**, por ejemplo `com.vbecerra.armarioia`. Es más simple, pero los testers tendrán que desinstalar la app vieja.
3. Crea el proyecto *Empty Activity* (Compose) `ArmarioIA`, inicializa Git y deja un `.gitignore` que incluya `local.properties`, `*.jks`, `*.keystore`, `/build`, `/app/build`, `.gradle/` y `.idea/` (salvo lo que Android Studio recomienda compartir).
4. Agrega a `local.properties` `SUPABASE_URL` y `SUPABASE_PUBLISHABLE_KEY` (cópialos de `Armario/docs/config.js`) y exponlos con `buildConfigField`. Activa `buildFeatures { buildConfig = true }`.
5. Crea el tema de Material 3 con los colores de la web y la estructura de navegación vacía, con las pestañas.

**Listo cuando:** la app vacía corre en el emulador con ▶, se ven las pestañas, y las Previews de Compose se ven en Android Studio.

### Fase 1 · Login y sesión

- Pantallas Entrar, Crear cuenta (con apodo) y Olvidé mi contraseña, con mensajes de error en español: correo o contraseña incorrectos, correo ya registrado, demasiados intentos, sin conexión. Toma los textos de `docs/app.js` (función `traducir`).
- "Olvidé mi contraseña" envía el correo con `redirectTo = https://vbecerra123.github.io/Armario/`. La nueva contraseña se pone en la web, que ya lo resuelve. La app no usa enlaces profundos.
- Al abrir la app: si hay sesión, ir a Hoy; si no, al login. Mientras se carga la sesión, una pantalla de inicio (no un parpadeo del login).
- Cerrar sesión, desde Ajustes (por ahora basta un botón temporal).
- Google queda para la Fase 9, y es opcional.

**Listo cuando:** inicio sesión, cierro la app por completo, la abro y sigo dentro. Cerrar sesión funciona. Con una contraseña mala sale el mensaje en español.

### Fase 2 · Backend `sugerir` (Edge Function, en el repositorio Armario)

1. Mueve `motor.ts` y `clima.ts` a `supabase/functions/_shared/`. Actualiza los imports de `mcp/index.ts` y `mcp/pruebas_test.ts`. Los archivos de `_shared` solo pueden tener imports relativos o `npm:` con versión exacta.
2. Corre `deno test supabase/functions/mcp/pruebas_test.ts`. Vuelve a desplegar `mcp` y comprueba que responde 401 al abrir la URL en el navegador.
3. Busca cómo se generan `docs/lib/motor.js` y `docs/lib/clima.js` (el encabezado dice "GENERADO desde…"). Actualiza el comando para que lea desde `_shared`, genera de nuevo, comprueba que la web sigue funcionando y **deja el comando escrito en el README**.
4. Lleva a `_shared/estilo.ts` lo que hace `docs/lib/estilo.js` (`pesoPinta` y `cargarEstilo`), para que el servidor aprenda el estilo igual que la web.
5. Lleva a `_shared/planes.ts` la tabla `PLANES` de `docs/lib/calendario.js` (plan → ocasión y formalidad).
6. Crea `supabase/functions/sugerir/index.ts`, con su `deno.json`:
   - Exige sesión: usa `withSupabase({ auth: 'user' })`, igual que `mcp`, para que RLS aplique.
   - Entrada: `{ solo_clima?, fecha?, animo?, plan?, ocasion?, formalidad?, sale_de_noche?, ciudad_destino?, evitar_ids?, incluir_prenda_id?, cantidad? }`.
     - Si llega `plan`, saca la ocasión y la formalidad de `PLANES`.
     - El ánimo ajusta la formalidad igual que `docs/hoy.js` (líneas 142-145): "Quiero verme elegante" suma 1, y "Quiero ir cómodo/a" o "Cansado/a" resta 1, siempre entre 1 y 5.
     - `cantidad` vale 9 por defecto, como en la web.
   - Con `solo_clima: true`: solo devuelve `{ clima }` (para la tarjeta de Hoy) y no escribe nada.
   - Si no, hace lo siguiente:
     1. Un upsert del día en `dias`.
     2. Consulta el clima con `pronostico()`, usando la ciudad del perfil o la ciudad destino (con `geocodificar()`).
     3. Calcula la temperatura más fría y la lluvia máxima de las franjas en que la persona estará fuera (la noche cuenta solo si sale de noche).
     4. Lee `v_prendas` (sin las archivadas), los `colores_evitar` del perfil y el estilo aprendido.
     5. Llama a `generarCombinaciones`.
   - Salida: `{ dia, clima, candidatos }`. Cada candidato trae `prendas` (con `id`, `nombre`, `grupo`, `colores` y `foto_path`), `puntaje` y `razones`.
7. Despliega con `npx supabase functions deploy sugerir --no-verify-jwt`.

**Listo cuando:** una llamada de prueba con mi sesión devuelve el clima y los candidatos, y los mismos datos de entrada dan las mismas prendas que la web en Hoy. Para la prueba, pídeme un token o inicia sesión con la CLI; nunca guardes el token en un archivo del repositorio.

### Fase 3 · Mi armario

- Cuadrícula de prendas con foto (URL firmada). Filtros por grupo: Todo, Arriba, Abajo, Vestidos, Abrigos, Calzado, Accesorios, Pijamas y Deporte. Cada tarjeta lleva una etiqueta con el estado y una estrella si es favorita. Las prendas archivadas no aparecen. Si no hay prendas, un mensaje que invite a agregar la primera.
- **Detalle y edición:** todos los campos (categoría, nombre, colores, estampado, material, formalidad, calidez, apta para lluvia, ocasiones y notas), cambiar la foto (borrando la anterior), cambiar el estado, marcar como favorita y eliminar la prenda con confirmación (borrando también su foto).
- **Agregar prenda:**
  1. Foto desde la cámara o la galería.
  2. Reducir a 1280 px como máximo, en JPEG calidad 85 y respetando la orientación EXIF (`androidx.exifinterface`).
  3. Generar el uuid en el cliente, subir la foto a la carpeta del usuario e insertar la prenda. Luego guardar las ocasiones en `prenda_ocasiones`, igual que `docs/armario.js`.
  4. Si falla la inserción, borrar la foto que se subió.
- Selector de colores con muestras: la misma lista que `COLORES` en `docs/app.js`. El primero que se marca es el principal. Deslizadores de formalidad y calidez con los mismos textos que la web.
- Los errores en español: sin conexión, llegaste al máximo de 500 prendas, la foto pesa más de 5 MB.

**Listo cuando:** agrego 3 prendas con foto desde el emulador, las veo en la web y en la tabla `prendas`, y las fotos están en `prendas/<mi_id>/`. Edito una, le cambio la foto, y la foto vieja ya no está en Storage.

### Fase 4 · Fotos inteligentes: catálogo, Rellenar con IA y Planchar con IA

**4a. Foto de catálogo (ML Kit, en el teléfono).** Al elegir la foto en Agregar o Editar:

1. Pasar ML Kit (`getForegroundBitmap()`) sobre la imagen ya reducida.
2. Si el resultado está vacío o es casi toda la imagen, aplicar solo la corrección de color.
3. Recortar al rectángulo de la prenda con un margen del 8 % y centrarla en un lienzo de 1080×1440 con fondo `#F4F1EC`, ocupando como máximo el 84 %, con una sombra suave.
4. Hacer una corrección de color leve, medida solo sobre la prenda: auto-niveles recortando el 0,5 % y balance de blancos limitado a ±8 % por canal.
5. Mostrar Antes / Después con los botones "Usar mejorada" (por defecto) y "Usar original". Una casilla "Mejorar foto automáticamente", activada por defecto, que se recuerda con DataStore.
6. Guardar en `foto_path` la que se elija.

Verifica los números contra `docs/lib/mejorar-foto.js` y `docs/lib/ajuste-foto.js`: si la web usa otros, gana la web. Deja el procesamiento en funciones puras con pruebas unitarias, y córrelo en `Dispatchers.Default`.

**4b. Rellenar con IA (NVIDIA, función `analizar-prenda`, que ya existe).**

1. Antes de empezar, confirma con `npx supabase secrets list` que existen `NVIDIA_API_KEY` y `NVIDIA_VLM_MODEL`. Si no existen, detente y avísame: la llave la genero yo.
2. Al elegir la foto de una prenda nueva, manda una copia JPEG de 768 px en base64 y precarga el formulario con el aviso "Sugerido por IA, revisa". No guarda nada hasta que pulse Guardar.
3. Agrega también el botón "🪄 Rellenar con IA", que sirve al editar.
4. Mientras espera, muestra un indicador. Si la IA está ocupada, llegó al tope o tarda demasiado, avisa y deja llenar el formulario a mano.

**4c. Planchar con IA (Cloudflare, función `planchar-prenda`, que ya existe).**

1. Agrega el botón "👔 Planchar con IA". Manda `imagen` (de unos 1024 px) e `imagen_pequena` (de 500 px como máximo).
2. Muestra el resultado como "Después" y deja siempre la opción de usar la original, porque la IA a veces cambia un logo.

**Listo cuando:** una prenda fotografiada sobre la cama queda centrada sobre fondo crema, sin la cama y sin cambios visibles de color. De 5 fotos reales, al menos 4 traen bien el tipo de prenda y el color principal. Planchar devuelve una imagen, o un mensaje claro si llegué al tope.

### Fase 5 · Hoy

- **Tarjeta de clima** (con `sugerir` y `solo_clima: true`): franjas de mañana, tarde y noche, con temperatura y probabilidad de lluvia, y un consejo corto, como en `docs/hoy.js`.
- **Pinta planeada:** si hay una en `pintas_planeadas` para hoy, se muestra arriba con el botón "Me la pongo", igual que la web.
- **Chips:**
  - Ánimo: Con energía, Tranqui, Cansado/a, Quiero verme elegante, Quiero ir cómodo/a, Con frío.
  - Plan: Universidad, Oficina, Reunión formal, Día normal, Cita, Fiesta, Casa, Deporte (las claves de `PLANES`).
  - "Salgo de noche" y "Estoy en otra ciudad" (este último pide la ciudad).
  - Si ya hay un registro en `dias` para hoy, se precargan sus valores.
- **"Sugerirme outfits"** llama a `sugerir` con el `plan` y el `animo`. Muestra 3 outfits con las fotos y el porqué (incluida la razón "va con tu estilo"), y estos botones:
  - **Me lo pongo:** crea el outfit (`origen: 'ia'`) con sus `outfit_prendas` (la capa según el grupo, como la función `capa` de `docs/hoy.js`), la sugerencia aceptada y el uso.
  - **Otra opción:** muestra el siguiente candidato.
  - **No me gusta:** pide el motivo con chips (Muy formal, Muy casual, Me daría calor, Me daría frío, No me gustan los colores, No combina, Ya lo usé hace poco) más un campo "Otro", y guarda la sugerencia rechazada.
- **"Seguir en Claude":** abre `https://claude.ai/new?q=<mensaje>` con un Intent. El mensaje se arma como en `mensajeClaude()` de `docs/hoy.js`. Ofrece también copiar el mensaje.

**Listo cuando:** con mi armario real obtengo sugerencias coherentes con el clima, y "Me lo pongo" suma un uso a esas prendas (`veces_usada` sube en la tabla).

### Fase 6 · Armar mi pinta y Mis pintas

**Backend.** Crea la Edge Function `armar`, con `withSupabase({ auth: 'user' })` y reutilizando `_shared`, para que la app no copie las reglas. Lee primero `docs/armar.js` para ver qué calcula hoy en el navegador.

- `{ accion: 'paso', grupo, elegidas: [ids], fecha? }` → las prendas de ese grupo ordenadas por armonía de color, formalidad y estilo aprendido, con la marca `combina: true` en las que mejor van.
- `{ accion: 'analisis', elegidas: [ids], fecha? }` → el análisis inmediato: colores, estampados, formalidad, clima del día y lluvia, y si se parece a lo que la persona suele elegir. Debe dar el mismo resultado que la web.

Despliégala con `--no-verify-jwt`.

**App.**
- **Armar:** paso a paso, igual que la web: arriba (o vestido o enterizo), abajo, abrigo, zapatos y accesorios. En cada paso, primero las prendas marcadas "✨ Combina". Al final, la pinta completa con el análisis, el botón "Lo que dice la IA" (llama a `asistente` igual que `armar.js`; cuenta como 1 mensaje del tope diario), y los botones **Me la pongo hoy** y **Guardar como favorita**. Acepta abrir con una fecha y un evento desde el Calendario.
- **Mis pintas:** filtros Todas, Favoritas, Armadas por mí y Ya usadas. En cada pinta, marcar o quitar la ★, renombrar, "Me la pongo hoy" y eliminar con confirmación (también borra su historial de uso, pero no las prendas). Arriba, la tarjeta "💜 Lo que he aprendido de tu estilo", como `describirEstilo` en la web.

**Listo cuando:** armo una pinta en la app y la veo en Mis pintas de la web. Una pinta favorita cambia el orden de las sugerencias en Hoy.

### Fase 7 · Calendario y "Ver cómo se ve"

**Calendario (sin Google):**
- Vista de mes. En cada día salen las pintas planeadas (`pintas_planeadas`) y las usadas (`usos`), con miniatura (`vista_path` si existe).
- Al tocar un día: "Armar una pinta para este día" (abre Armar con la fecha), "Elegir de Mis pintas", "Me la pongo" (solo hoy) y quitar la pinta planeada.

**Google Calendar (opcional, solo lectura):**
- En Android no sirve el ID de cliente web. Hay que crear en Google Cloud un **ID de cliente de OAuth de tipo Android**, con el paquete y el SHA-1. Dame los dos SHA-1: el de debug (`.\gradlew.bat signingReport`) y el de release (Fase 9). Ese paso lo hago yo en la consola.
- Pide permiso con la Authorization API de Google Identity (`play-services-auth`, `Identity.getAuthorizationClient`) y solo estos dos permisos: `calendar.events.readonly` y `calendar.calendarlist.readonly`. Con el token, llama a la REST API `https://www.googleapis.com/calendar/v3`.
- Los eventos no se guardan en la base. Solo se guardan el título (`momento`) y el `evento_id` cuando se asocia una pinta. Al cerrar sesión se olvida el token. Botón "Desconectar".
- `planDeEvento` (título del evento → plan) es una tabla de palabras. Cópiala tal cual de `docs/lib/calendario.js` a `Catalogos.kt`. Hoy precarga el plan con los eventos del día, igual que la web.
- Junto a cada evento, el botón "Armar para esto".

**"✨ Ver cómo se ve junta"** (en Armar, Mis pintas y el día del Calendario):
1. Arma en la app el collage de 500×500 con las fotos de las prendas, en el mismo orden y la misma distribución que `docs/lib/vista.js` (`generarVista`).
2. Llama a `vestir-pinta` con el `modo` elegido (En maniquí, Puesta · mujer, Puesta · hombre, Juntas) y las `piezas`.
3. Sube el resultado a `<usuario_id>/pintas/<outfit_id>.jpg` y guarda la ruta en `outfits.vista_path`. Si ya existe, muéstrala sin volver a generarla. Ofrece "Generar otra vez".

**Listo cuando:** planeo una pinta para mañana desde la app y aparece en el calendario de la web. Con Google conectado veo mis eventos. "Ver cómo se ve" genera la imagen y aparece también en la web.

### Fase 8 · Asistente, Ajustes e Historial

**Asistente:** chat como `docs/asistente.html`. Llama a `asistente` con `stream: true` y lee el NDJSON línea por línea (Ktor, `bodyAsChannel()`), mostrando "Pensando…" y las herramientas en uso. Usa el mismo formato de mensajes y el mismo límite de historial que `docs/asistente.js`. Muestra las fotos de outfits cuando la respuesta las trae. Un enlace con `?q=` solo deja escrita la pregunta; nunca la envía sola.

**Ajustes** (las mismas tarjetas que `docs/ajustes.html`):
- Perfil: apodo, ciudad (con la geocodificación de Open-Meteo, guardando `lat` y `lon`) y estilo.
- Colores: favoritos y los que evita.
- Apariencia: claro, oscuro o el del sistema (con DataStore).
- Asistente: si está listo (lo comprueba igual que `ajustes.js`) y cuántos mensajes quedan hoy, si la web lo muestra.
- Conectar con Claude: la URL del conector MCP con un botón para copiarla, y las instrucciones.
- Cuenta y seguridad: cambiar la contraseña y cerrar sesión.
- Tus datos: exportarlos, si la web lo hace, y **Eliminar mi cuenta**, que pide escribir ELIMINAR, llama a `eliminar-cuenta`, cierra sesión y vuelve al login.

**Historial:** lista por fecha de lo que usé, con las fotos (de `usos` con sus `outfits`).

**Listo cuando:** cambio la ciudad y Hoy muestra el clima de la nueva ciudad. El asistente responde "¿qué me pongo hoy?" en streaming. Eliminar la cuenta funciona, pero pruébalo solo con una cuenta de prueba que yo te indique.

### Fase 9 · Google (opcional), pulido y APK firmada

1. **Entrar con Google** (opcional, pregúntame primero): Credential Manager con `GetSignInWithGoogleOption` y `auth.signInWith(IDToken)` de supabase-kt. Necesita el ID de cliente **web** en Supabase y el ID de cliente **Android** con el SHA-1. Si no lo quiero, quita el botón.
2. **Pulido:**
   - Icono adaptable (puedes tomarlo de `Armario/movil/assets/images/android-icon-*.png`) y splash con el morado de la marca.
   - Nombre visible "Armario IA".
   - Que todo funcione sin conexión con un mensaje claro.
   - Que nada se congele al procesar fotos.
3. **APK firmada:**
   - Build › Generate Signed App Bundle / APK › APK.
   - Si en la Fase 0 elegí el mismo paquete de Expo, firma con la llave bajada de EAS. Si no, crea la llave `.jks` **fuera del repositorio** y recuérdame hacer una copia de seguridad (de la llave y de sus contraseñas).
   - Usa la variante release, con R8 activado y las reglas de ProGuard que pidan kotlinx.serialization, Ktor y supabase-kt. Prueba la APK release en el emulador antes de entregarla.
   - Dime dónde quedó el `.apk`.
   - Si el paquete es nuevo, avísame que quien tenga la app vieja de Expo debe desinstalarla, porque tiene otro paquete y otra firma.
4. **En el repositorio Armario:**
   - Actualiza el README: quita la sección "Siguiente: fase 2" sobre Expo y agrega una sección corta sobre la app Kotlin (dónde está su repositorio y cómo se compila).
   - Pregúntame si borramos `Armario/movil/` o lo dejamos archivado.
   - Recuérdame quitar `armarioia://**` de las *Redirect URLs* de Supabase si sigue ahí.

---

## 6. Al terminar cada fase

1. Muéstrame los archivos cambiados (una línea por cada uno) y cómo lo probaste.
2. Si la fase cambió el repositorio Armario (funciones, migraciones o `docs/`), haz su commit aparte, en ese repositorio.
3. Antes de subir, muéstrame `git status` y `git diff --stat` para revisar que no van secretos, `local.properties`, tokens ni el `.jks`. Agrega los archivos por nombre o carpeta, no con `git add .` a ciegas. Luego, uno por línea:

```powershell
git add <archivos>
git commit -m "<qué hiciste>"
git push
```
