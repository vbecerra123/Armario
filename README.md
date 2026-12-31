# Armario IA · Fase 1

La base del proyecto: base de datos, cuentas, servidor MCP para Claude y la web de registro y autorización. Todo cabe en planes gratuitos.

```
armario-app/
├── supabase/
│   ├── config.toml
│   ├── migrations/20261204000000_esquema_armario.sql   ← tablas, catálogos, seguridad (RLS)
│   ├── functions/asistente/index.ts                    ← chat de la web (modelo gratis + tu MCP)
│   └── functions/mcp/                                  ← servidor MCP (Edge Function)
│       ├── index.ts        herramientas que usa Claude
│       ├── motor.ts        motor de combinaciones (reutilizable en la APK)
│       ├── clima.ts        pronóstico Open-Meteo por franjas
│       ├── pruebas_test.ts pruebas del motor y del clima
│       └── deno.json
└── docs/                                               ← web de cuentas, se publica en GitHub Pages
    ├── index.html          crear cuenta / entrar / recuperar contraseña
    ├── hoy.html            clima, tu día y sugerencias de outfits
    ├── armario.html        tus prendas con fotos
    ├── asistente.html      chat con el asistente (sin salir de la web)
    ├── ajustes.html        perfil, colores, apariencia, conector, cuenta y datos
    ├── mas.html            "Más": las herramientas de abajo, en un solo lugar (ícono de arriba)
    ├── estadisticas.html   tu armario en números, costo por uso y lo que le falta
    ├── comprar.html        ¿Me lo compro? (foto de la tienda → cómo va con tu armario)
    ├── deseos.html         lista de deseos
    ├── soltar.html         ¿Las sueltas? (prendas sin usar en 6 meses)
    ├── historial.html      lo que te has puesto, día por día
    ├── viajes.html, viaje.html  maletas para viajes
    ├── retos.html          retos y rachas
    ├── oauth/consent.html  pantalla "Permitir" que ve la persona al conectar Claude
    ├── app.js, estilos.css
    └── config.js           ← aquí van la URL y la llave pública de tu proyecto
```

## Cómo funciona

```
Tester ─► web (GitHub Pages) ─► crea su cuenta en Supabase Auth
Tester ─► claude.ai: agrega el conector con la URL del MCP
Claude ─► MCP pide login ─► pantalla "Permitir" (web) ─► token OAuth de ESA cuenta
Claude ─► herramientas MCP ─► Postgres con RLS: cada quien solo ve su ropa
```

La cuenta del armario no depende de la cuenta de Claude. Cualquier persona entra con su usuario del armario, y Supabase renueva el token por su cuenta, así que la sesión se mantiene, también en la app de Claude del celular.

---

## Instalación paso a paso

Necesitas: una cuenta en [supabase.com](https://supabase.com) y otra en GitHub (las dos gratis), y Node.js 20 o superior. La CLI de Supabase se usa con `npx supabase …`, así que no hay que instalarla.

### 1. Crear el proyecto en Supabase
1. En supabase.com, crea un proyecto nuevo. La región más cercana a Bogotá es **South America (São Paulo)**.
2. Guarda la contraseña de la base de datos.
3. En **Project Settings › API** copia la **Project URL**, la **publishable key** y el **Project ref** (el código de la URL).

### 2. Subir la base de datos
```bash
cd armario-app
npx supabase login
npx supabase link --project-ref TU_PROJECT_REF
npx supabase db push --remote
```
Comprueba en **Table Editor** que aparecen las tablas `perfiles`, `prendas`, etc., y que `categorias` tiene 41 filas.
La migración `20261209000000_categorias_personales.sql` añade categorías privadas por cuenta y habilita su uso seguro en prendas.

### 3. Publicar la web en GitHub Pages
1. Edita `docs/config.js` con tu Project URL y tu publishable key.
2. Sube este repositorio a GitHub y déjalo **público** (Pages gratis solo publica repositorios públicos).
3. En **Settings › Pages**, elige *Deploy from a branch*, rama `main`, carpeta `/docs`.
4. En un minuto queda en `https://TU_USUARIO.github.io/NOMBRE_DEL_REPO/`.

### 4. Configurar el login en Supabase
En **Authentication › URL Configuration**:
- **Site URL**: `https://TU_USUARIO.github.io/NOMBRE_DEL_REPO` (sin `/` al final)
- **Redirect URLs**: agrega `https://TU_USUARIO.github.io/NOMBRE_DEL_REPO/**` y `armarioia://**` (app móvil)

En **Authentication › OAuth Server** (la opción puede estar en *Sign In / Providers*):
- Activa el **OAuth 2.1 server**.
- **Authorization path**: `/oauth/consent`
- Activa **Allow Dynamic OAuth Apps** (registro dinámico), para que Claude se registre solo.

Mientras sea una prueba con pocas personas, puedes desactivar **Confirm email** en *Sign In / Providers › Email*. El correo que trae Supabase en el plan gratis permite pocos envíos por hora.

### 5. Desplegar el servidor MCP
```bash
npx supabase functions deploy mcp --no-verify-jwt
```
La URL del servidor es `https://TU_PROJECT_REF.supabase.co/functions/v1/mcp`.

#### Código compartido (`supabase/functions/_shared/`)
Las reglas de outfits viven en un solo lugar y las usan la web, el conector MCP y la app Android:

| Archivo | Qué tiene |
|---|---|
| `motor.ts` | `generarCombinaciones`, `armonia`, `abrigoNecesario`, `aprenderEstilo`, `gustoPinta` |
| `clima.ts` | `geocodificar`, `pronostico` (Open-Meteo, sin llave) |
| `estilo.ts` | `pesoPinta`, `cargarEstilo` (igual que `docs/lib/estilo.js`) |
| `planes.ts` | `PLANES` (igual que `docs/lib/calendario.js`), ajuste por ánimo y clima de referencia (igual que `docs/hoy.js`) |

Open-Meteo recibe la ubicación actual al abrir Hoy, si la persona concede permiso; solo se usa para consultar el clima y no se guarda como coordenadas del perfil. Si no concede permiso o no hay ubicación disponible, se usa la ciudad guardada. En el pronóstico de hoy se descartan las horas que ya pasaron para que una lluvia prevista por la mañana no siga apareciendo como lluvia futura por la noche.

En `_shared` solo se permiten imports relativos o `npm:` con versión exacta. Pruebas: `npx -y deno@2.9.6 test --allow-net supabase/functions/_shared supabase/functions/mcp`.

`docs/lib/motor.js` y `docs/lib/clima.js` **se generan** desde `_shared` (no se editan a mano). Después de cambiar `motor.ts` o `clima.ts`, corre desde la raíz del repositorio:

```powershell
foreach ($m in "motor","clima") { npx -y esbuild@0.25.10 "supabase/functions/_shared/$m.ts" --format=esm --target=es2020 "--banner:js=// GENERADO desde supabase/functions/_shared/$m.ts — no editar aquí (ver README)." --outfile="docs/lib/$m.js" --log-level=warning }
```

Y vuelve a desplegar las funciones que lo usan (`mcp` y `sugerir`).

#### Función `sugerir` (app Android)
Arma las sugerencias de la pantalla Hoy en el servidor, con las mismas reglas que la web. Recibe `{ solo_clima?, fecha?, animo?, plan?, ocasion?, formalidad?, sale_de_noche?, ciudad_destino?, evitar_ids?, incluir_prenda_id?, cantidad? }` y devuelve `{ dia, clima, condiciones, candidatos }` (o solo `{ clima }` con `solo_clima: true`). Exige sesión y respeta RLS.

```bash
npx supabase functions deploy sugerir --no-verify-jwt
```

#### Función `armar` (app Android)
"Armar mi pinta" con las mismas reglas que `docs/armar.js` (`_shared/armar.ts`). Acciones: `paso` (las prendas de un grupo ordenadas, con la marca "✨ Combina"), `analisis` (el análisis con reglas y la pregunta para la IA) y `estilo` ("Lo que he aprendido de tu estilo"). Exige sesión y respeta RLS.

```bash
npx supabase functions deploy armar --no-verify-jwt
```

### 6. Probar
1. Abre tu web, crea tu cuenta y entra. Te mostrará la URL del conector.
2. En **claude.ai** (en la web o en la app de escritorio): **Configuración › Conectores › Agregar conector personalizado**. Ponle de nombre *Armario* y pega la URL.
3. Claude abrirá tu pantalla "Autorizar acceso". Entra y pulsa **Permitir**.
4. Desde ahí funciona también en la app de Claude del celular. El conector solo se agrega desde la web o el escritorio, y luego queda disponible en el móvil.
5. Prueba con: *"Agrega a mi armario un jean azul clásico y unos tenis blancos"* y *"¿Qué me pongo hoy? Voy a la universidad y salgo de noche"*.

### 7. Invitar testers
Mándales el link de tu web. Cada uno crea su cuenta y agrega el conector en **su propia** cuenta de Claude. En el plan gratis de Claude se permite un conector personalizado, que es suficiente para esto.

### 8. (Opcional) Login con Google
1. En [console.cloud.google.com](https://console.cloud.google.com) crea un proyecto llamado *Armario IA*.
2. Configura la **pantalla de consentimiento de OAuth**: tipo *Externo*, estado *Prueba*, y agrega como *usuarios de prueba* los correos de tus testers (hasta 100).
3. En **Credenciales › Crear ID de cliente de OAuth › Aplicación web**, usa como URI de redirección autorizada `https://TU_PROJECT_REF.supabase.co/auth/v1/callback`.
4. Pega el Client ID y el Secret en Supabase, en **Authentication › Sign In / Providers › Google**.

Este mismo proyecto de Google servirá en la fase 2 para guardar las fotos en Drive. Habrá que activar la *Google Drive API* y usar el permiso `drive.file`, que solo da acceso a los archivos que crea la app y no al resto del Drive.

---

### 9. Activar el asistente de la web (gratis)
El chat de **Asistente** usa tu mismo servidor MCP, pero quien entiende las preguntas es un modelo con plan gratuito. Por defecto es Gemini de Google: no pide tarjeta.

1. Entra a [aistudio.google.com](https://aistudio.google.com), pulsa **Get API key › Create API key** y cópiala.
2. Guárdala como secreto en Supabase (no va en el código ni en la web):
   ```bash
   npx supabase secrets set LLM_API_KEY=TU_LLAVE
   ```
3. Despliega la función:
   ```bash
   npx supabase functions deploy asistente --no-verify-jwt
   ```
4. En la web, **Ajustes › Asistente** debe decir *Listo*.

Por defecto usa `gemini-flash-lite-latest`, que es rápido y tiene más cupo gratis. Si ese modelo tarda o llega a su límite, reintenta una vez con `gemini-flash-latest`, porque cada modelo tiene su propio cupo. Se cambian con los secretos `LLM_MODEL` y `LLM_MODEL_RESPALDO`.

Para cambiar de proveedor, basta con cambiar los secretos `LLM_BASE_URL`, `LLM_MODEL` y `LLM_API_KEY`. Sirve cualquier API compatible con OpenAI que soporte herramientas, por ejemplo Groq (`https://api.groq.com/openai/v1`) u OpenRouter (`https://openrouter.ai/api/v1`).

Ten en cuenta:
- El plan gratis de Gemini tiene límites por minuto y por día. Si se pasa, el chat pide esperar un momento.
- En el plan gratis, Google puede usar las conversaciones para mejorar sus modelos. No escribas datos sensibles en el chat.
- El asistente no ve fotos ni borra prendas: eso se hace en *Mi armario*.

---

### 10. Fotos de catálogo (gratis, en el dispositivo)
**Web y Android:** la mejora automática quita el fondo localmente, centra la prenda sobre un fondo crema (#F4F1EC) y conserva la foto original. No analiza ni reconstruye partes cortadas. El botón manual **✨ Mejorar con IA** envía la foto a `planchar-prenda`: identifica el tipo de prenda, limpia el fondo y puede inferir partes fuera del encuadre. La inferencia puede equivocarse; se muestra **Antes / Después** para revisar y elegir cuál guardar.

- La mejora automática solo usa segmentación local (ML Kit en Android; BiRefNet/U-2-Netp en web); no envía la foto a la nube.
- El botón manual con IA solo se ejecuta al pulsarlo. Antes de usarlo, la app informa que la foto se envía al proveedor configurado.
- En web, **Modo liviano** selecciona el modelo local pequeño y las preferencias quedan guardadas en el navegador.

| Modo | Modelo | Licencia | Descarga (una sola vez) |
|---|---|---|---|
| Normal | [studioludens/birefnet-lite-512](https://huggingface.co/studioludens/birefnet-lite-512) (fp16). Con WebGPU si hay; si no, en el procesador (más lento) | MIT | ~98 MB |
| Liviano | [BritishWerewolf/U-2-Netp](https://huggingface.co/BritishWerewolf/U-2-Netp) | Apache-2.0 | ~4,6 MB |

Además del modelo, el motor [ONNX Runtime Web](https://onnxruntime.ai) 1.31.1 (MIT) baja un archivo WebAssembly desde jsDelivr. Todo queda en la caché del navegador. El modelo corre en un worker (`docs/lib/fondo-worker.js`) que se cierra después de cada foto: así la página no se congela y se devuelve la memoria (si no, Android cierra la pestaña al abrir la cámara y la página vuelve al inicio). U-2-Netp recorta mal las prendas claras sobre fondos claros; por eso el modo normal usa BiRefNet aunque no haya WebGPU. No usar `briaai/RMBG-1.4` ni `RMBG-2.0` (no permiten uso comercial) ni `ISNet-ONNX` (AGPL).

**Celular:** por ahora solo hace el ajuste automático de luz y color con Skia (`@shopify/react-native-skia`), con el botón **↺ Usar original**. Skia tiene código nativo: hay que generar una build nueva con EAS; Expo Go no sirve.

### 11. Rellenar los datos de la prenda con IA (gratis, NVIDIA)
Al elegir la foto de una prenda nueva, la IA sugiere tipo, colores, estampado, formalidad, calidez, si sirve para lluvia, ocasiones y un nombre. No guarda nada: la persona revisa y pulsa Guardar. También está el botón **🪄 Rellenar con IA** para usarlo cuando quieras, incluso al editar. Las personas que usan la app no configuran nada: la llave es tuya y vive en el servidor.

1. En [build.nvidia.com](https://build.nvidia.com) crea la llave (vigencia de 12 meses) y elige un modelo de visión con **Free Endpoint**. Copia el id exacto del ejemplo de código de su página (`"model": "..."`).
2. Guarda los secretos tú mismo en tu terminal:
   ```powershell
   npx supabase secrets set NVIDIA_API_KEY=nvapi-TU_LLAVE
   npx supabase secrets set NVIDIA_VLM_MODEL=ID_DEL_MODELO
   ```
3. Despliega: `npx supabase functions deploy analizar-prenda --no-verify-jwt`

Para cambiar de modelo basta con volver a guardar `NVIDIA_VLM_MODEL`: no hay que tocar el código ni desplegar otra vez. Hoy el principal es `nvidia/nemotron-3.5-super-vl-120b-a12b` (`mistralai/mistral-large-4-1t-a52b` pasaba siempre de 45 s). Si el principal tarda más de 45 s o falla, se prueban en orden los de `NVIDIA_VLM_MODEL_RESPALDO` (opcional, ids separados por coma; por defecto `nvidia/nemotron-3.5-super-vl-120b-a12b,google/gemma-3-4b-it`; `off` para desactivarlo), sin pasar de 115 s en total. NVIDIA retira modelos sin avisar: responden 404 "Function … Not found for account" (le pasó a `google/gemma-3-12b-it`). Los ids exactos están en `https://integrate.api.nvidia.com/v1/models`. El nivel gratis de NVIDIA es para prototipos, con unas 40 solicitudes por minuto entre todas las personas; si la IA está ocupada, la app lo avisa y el formulario se llena a mano.


### 12. Planchar la prenda con IA (gratis, Cloudflare)

El botón **👔 Planchar con IA** (web y celular) manda la foto a `planchar-prenda`, con instrucciones para reconocer la construcción de la prenda, respetar mangas largas y conservar color, estampado y detalles mientras reduce arrugas. Si la foto corta una parte, el modelo intenta inferir una continuación plausible en vez de pedir una foto completa. **Mejorar con IA** usa la misma función con el modo `mejorar`: conserva la textura y las arrugas naturales, limpia el fondo y reconstruye partes cortadas. La IA puede inventar detalles; el resultado queda como "Después" y la foto original sigue disponible para comparar.

Usa **FLUX.2 [klein] 4B** en [Cloudflare Workers AI](https://developers.cloudflare.com/workers-ai/models/flux-2-klein-4b/). El cupo gratis es de 10.000 "neuronas" al día por cuenta, unas 100 fotos al día entre todas las personas, y se renueva a las 00:00 UTC. Cloudflare solo acepta fotos de entrada menores de 512×512, así que la app manda también una copia pequeña. Mejorar y planchar comparten el límite por persona (`PLANCHADOS_POR_DIA`, 10 por defecto).

1. Crea una cuenta gratis en <https://dash.cloudflare.com>. Copia el **Account ID**, que está en la página de inicio, a la derecha, o en **Workers AI** → **Use REST API**.
2. Crea un token en **My Profile** → **API Tokens** → **Create Token** → plantilla **Workers AI**.
3. Guárdalos como secretos. No los pegues en el código ni en el chat:

```powershell
npx supabase secrets set CLOUDFLARE_ACCOUNT_ID=tu_account_id
npx supabase secrets set CLOUDFLARE_API_TOKEN=tu_token
npx supabase db push --remote
npx supabase functions deploy planchar-prenda --use-api
```

- `PLANCHADOS_POR_DIA` (opcional, por defecto 10): tope por persona en 24 h, para que nadie gaste el cupo de todos. Se cuenta en la tabla `usos_ia` y cuenta cada intento, aunque la IA falle.
- Gemini (de pago) queda apagado. Para usarlo como respaldo: `PLANCHAR_CON=cloudflare,gemini`. Usa `GEMINI_API_KEY` o `LLM_API_KEY`, necesita facturación activa, y sus modelos se eligen con `IMG_MODEL` (por defecto `gemini-3.1-flash-image-preview,gemini-2.5-flash-image`).
- Licencia: revisa los [términos de Black Forest Labs](https://bfl.ai/legal/terms-of-service) antes de un uso comercial.

## Herramientas del servidor MCP

| Herramienta | Para qué |
|---|---|
| `mi_perfil`, `actualizar_perfil`, `ver_catalogos` | Gustos, ciudad (se ubica sola) y nombres válidos de categorías y ocasiones |
| `agregar_prenda`, `listar_prendas`, `editar_prenda`, `eliminar_prenda` | Registrar y organizar la ropa (`estado` sirve para marcar lavandería, prestada o archivada) |
| `resumen_armario` | Totales por grupo, colores dominantes y prendas olvidadas |
| `clima`, `registrar_dia` | Pronóstico por franjas y contexto del día (ánimo, planes, noche, viaje) |
| `generar_combinaciones` | Candidatos con puntaje y razones |
| `proponer_outfit`, `responder_sugerencia`, `registrar_uso`, `historial` | Aprender de lo que aceptas, rechazas y usas |

**Reglas del motor:** el color manda (los neutros combinan con todo, y hay pares buenos y choques), la formalidad tiene que ser coherente, nunca se juntan dos estampados, y la calidez de base más abrigo se ajusta a la temperatura más fría del día (la noche solo cuenta si sales). Si hay probabilidad de lluvia, da prioridad al calzado y abrigo aptos para lluvia. Nunca usa prendas en lavandería ni colores que evitas, la pijama solo aparece para dormir, y prefiere las prendas que menos has usado.

## Probar el motor
```bash
deno test supabase/functions/mcp/pruebas_test.ts
```

## Modelo de datos

```mermaid
erDiagram
  PERFILES ||--o{ PRENDAS : tiene
  PERFILES ||--o{ OUTFITS : crea
  PERFILES ||--o{ DIAS : registra
  CATEGORIAS ||--o{ PRENDAS : clasifica
  PRENDAS ||--o{ PRENDA_OCASIONES : sirve_para
  OCASIONES ||--o{ PRENDA_OCASIONES : aplica
  OUTFITS ||--|{ OUTFIT_PRENDAS : contiene
  PRENDAS ||--o{ OUTFIT_PRENDAS : aparece_en
  DIAS ||--o{ SUGERENCIAS : genera
  OUTFITS ||--o{ SUGERENCIAS : propuesto_en
  OUTFITS ||--o{ USOS : se_usa
  DIAS |o--o{ USOS : ocurre_en
```

### 13. Armar mi pinta (web)

La sección **Armar** (`docs/armar.html`) guía paso a paso: arriba (o vestido/enterizo), abajo, abrigo, zapatos y accesorios. En cada paso salen primero, marcadas con "✨ Combina", las prendas que mejor van con lo que ya elegiste, según la armonía de color y la formalidad del motor. Al final muestra la pinta completa con un análisis inmediato (colores, estampados, formalidad, clima de hoy y lluvia) y la opinión del asistente de IA, que cuenta como 1 mensaje del tope diario. Se puede guardar con **Me la pongo hoy** (queda en el historial y suma usos) o como favorita.

**Mis pintas** (`docs/pintas.html`, pestaña dentro de Armar) lista las pintas armadas, favoritas o ya usadas, con filtros (Todas, Favoritas, Armadas por mí, Ya usadas). En cada una se puede marcar o quitar la ★, renombrarla, registrarla con "Me la pongo hoy" o eliminarla. Eliminar también borra su historial de uso, pero no toca las prendas.

### 14. Estilo aprendido (sin IA externa)

La app aprende de tus pintas (`aprenderEstilo` y `gustoPinta` en `supabase/functions/_shared/motor.ts`, `pesoPinta` y `cargarEstilo` en `_shared/estilo.ts`, y `docs/lib/estilo.js` en la web). Cada pinta pesa así:

| Señal | Peso |
|---|---|
| Cada vez que la usaste (hasta 3) | +1 |
| Favorita | +1.5 |
| Armada por ti | +0.5 |
| Cada vez que la rechazaste como sugerencia | −1.5 |

Con esos pesos acumula qué pares de colores y de prendas te gustan, y tu formalidad habitual. Se usa en tres lugares:

- **Hoy**: las sugerencias suben las parecidas a lo que te gusta y muestran la razón "va con tu estilo".
- **Armar**: las prendas se ordenan también por tu estilo, y el análisis avisa si la pinta se parece a lo que eliges o es distinta. El resumen va además a la IA.
- **Conector MCP**: `generar_combinaciones` lo usa igual.
- **App Android**: la función `sugerir` lo usa igual.

Sin historial no cambia nada, y solo cuentan las reglas. Todo corre en el navegador o en la función, sin servicios extra.

### 15. Calendario y Google Calendar (web)

La sección **Calendario** (`docs/calendario.html`) muestra el mes. En cada día salen tus eventos, las pintas que planeaste y las que te pusiste. Al tocar un día:

- **Armar para esto**, junto a un evento: abre Armar con la fecha y el evento. Armar usa el clima de ese día (si está dentro de los próximos 7) y la formalidad que pide el evento.
- **Armar una pinta para este día** o **Elegir de Mis pintas** sirven aunque no tengas Google conectado.
- La pinta queda guardada en `pintas_planeadas`. **Hoy** la muestra arriba con el botón "Me la pongo".

El plan se adivina por el título del evento (`planDeEvento` en `docs/lib/calendario.js`). Por ejemplo, "Clase" da Universidad, "Entrevista" da Reunión formal y "Gym" da Deporte. Hoy también precarga el plan con los eventos del día.

**Primero, la base de datos** (crea la tabla `pintas_planeadas`):

```powershell
npx supabase db push --remote
```

**Conectar Google Calendar** (opcional; sin esto el calendario funciona igual, solo con tus pintas). Se usa el mismo proyecto de Google Cloud de la sección 8:

1. En **APIs y servicios › Biblioteca**, activa **Google Calendar API**.
2. En **Pantalla de consentimiento de OAuth › Permisos (Data access)**, agrega estos dos permisos:
   - `.../auth/calendar.events.readonly`
   - `.../auth/calendar.calendarlist.readonly`

   Los dos son de solo lectura. Mientras la app esté en *Prueba*, solo pueden conectarse los *usuarios de prueba* (hasta 100), y Google les muestra el aviso "app no verificada". Para abrirla a todo el mundo hay que pedir la verificación de Google.
3. En **Credenciales**, abre tu ID de cliente web (o crea uno nuevo de tipo *Aplicación web*). En **Orígenes de JavaScript autorizados**, agrega `https://TU_USUARIO.github.io`, sin la ruta del repo.
4. Copia el **ID de cliente** (termina en `.apps.googleusercontent.com`) en `docs/google-config.js`:

   ```js
   export const GOOGLE_CLIENT_ID = '1234-abcd.apps.googleusercontent.com'
   ```

   No es un secreto. El **secreto del cliente** no se usa aquí y nunca va en `docs/`.

**Cada persona conecta su propia cuenta.** El ID de cliente identifica a la app y es el mismo para todos. Cada usuario toca "Conectar Google Calendar", entra con su cuenta de Google y da permiso solo sobre su calendario.

- La conexión queda atada a la sesión de la app.
- Si otra persona entra en el mismo navegador, no hereda la conexión de la anterior.
- Al cerrar sesión se borra el token del navegador.
- Mientras la app esté en *Prueba*, solo pueden conectarse los correos que agregues como usuarios de prueba.
- Para abrirlo a cualquiera, en Google Cloud ve a **Público › Publicar app** y pide la verificación. Google pide una página de inicio, una política de privacidad en tu dominio y un video corto mostrando para qué usas el calendario.

Cómo funciona por dentro:

- Google Calendar se lee **desde el navegador** con Google Identity Services. No pasa por Supabase.
- El permiso dura 1 hora y vive en `sessionStorage`, que se borra al cerrar la pestaña. Luego el botón "Ver mis eventos" lo renueva.
- Los eventos **no se guardan** en la base de datos. Solo se guarda el título del evento al que asocias una pinta.
- "Desconectar" revoca el permiso en Google.

### 16. Ver cómo se ve la pinta (IA, gratis con Cloudflare)

En Armar, en Mis pintas y en cada día del Calendario, el botón **"✨ Ver cómo se ve junta"** pide a la IA una imagen con toda la pinta. Hay cuatro modos:

- **En maniquí**
- **Puesta · mujer**: de cuerpo entero, sin mostrar la cara.
- **Puesta · hombre**: igual, de cuerpo entero y sin cara.
- **Juntas**: las prendas acomodadas, vistas desde arriba.

Cómo funciona:

- El navegador arma un collage de 500×500 con las fotos de las prendas. La función `vestir-pinta` se lo pasa a FLUX.2 klein en Cloudflare, el mismo modelo de Planchar.
- La imagen queda guardada en `<usuario>/pintas/<outfit>.jpg` y en `outfits.vista_path`, así no se vuelve a generar. El calendario la muestra en el día y en miniatura en el mes.
- Se comparte el cupo gratis de Cloudflare con Planchar (10.000 neuronas al día).
- Cada persona tiene un tope de `VISTAS_POR_DIA` imágenes en 24 horas (por defecto 15).

Para activarlo:

```powershell
npx supabase db push --remote
npx supabase functions deploy vestir-pinta --use-api
```

## Seguridad y límites

- **Datos:** todas las tablas tienen RLS: cada persona solo ve y cambia lo suyo. Las fotos van en un bucket privado, en la carpeta de cada persona, y se ven con enlaces que vencen en 1 hora.
- **Topes por persona en 24 h**, para que una sola cuenta no gaste el cupo gratis de todos. Se cuentan en `usos_ia` con la función `reservar_uso_ia`, que es atómica: varias peticiones al mismo tiempo no se saltan el tope.

  | Uso | Secreto | Por defecto |
  |---|---|---|
  | Mensajes al asistente | `ASISTENTE_POR_DIA` | 60 |
  | Llenar datos con IA | `ANALISIS_POR_DIA` | 40 |
  | Mejorar/planchar con IA | `PLANCHADOS_POR_DIA` | 10 |

- **Máximo por persona:** 500 prendas. Las fotos no tienen tope de cantidad; cada una puede pesar hasta 5 MB.
- **Eliminar cuenta:** en Ajustes (web y app), la función `eliminar-cuenta` borra las fotos, todos los datos y el usuario. Es el derecho de supresión de la Ley 1581 de 2012.
- **Librería de Supabase en la web:** `docs/lib/supabase-js.js` es una copia fija de `@supabase/supabase-js` 2.120.0. No se baja de un CDN, para que una versión nueva o comprometida no llegue sola al navegador. Para actualizarla, sube primero la versión en `movil/package.json` y luego, desde `movil/`:

  ```powershell
  "export { createClient } from '@supabase/supabase-js'" | Out-File -Encoding utf8 .entrada.js
  npx -y esbuild@0.25.10 .entrada.js --bundle --format=esm --platform=browser --target=es2020 --minify --legal-comments=eof --outfile=../docs/lib/supabase-js.js
  Remove-Item .entrada.js
  ```

- **Servidor MCP:** sus dependencias tienen versión exacta en `supabase/functions/mcp/deno.json`. Súbelas a mano y prueba antes de desplegar.
- **Asistente:** un enlace `asistente.html?q=…` solo deja escrita la pregunta; la persona la revisa y la envía.
- **En el panel de Supabase (no está en el código):**
  - Mientras sean testers, desactiva **Allow new users to sign up**, o activa CAPTCHA (*Authentication › Attack Protection*).
  - En *Authentication › Providers › Email*, activa **Secure password change** y pon la contraseña mínima en 8.
  - Quita `armarioia://**` de *Redirect URLs*: la app no lo usa.

## Mantenerlo gratis
- Supabase pausa los proyectos gratuitos que pasan una semana con muy poca actividad. Si se usa a diario no pasa, y si pasa, se reactiva desde el panel.
- Open-Meteo no necesita llave. GitHub Pages es gratis para repositorios públicos.
- La función OAuth 2.1 de Supabase está en beta y es gratis durante la beta.

## App Android (Kotlin)
La app nativa vive en `android/` (Kotlin, Jetpack Compose, Material 3, Navigation 3, supabase-kt). Usa la misma cuenta, las mismas tablas y las mismas reglas que la web: las sugerencias (`sugerir`) y "Armar mi pinta" (`armar`) se calculan en Edge Functions con el código de `supabase/functions/_shared`. La guía completa está en `android/CLAUDE.md`.

- **Abrir y correr:** en Android Studio, *File › Open* → la carpeta `android/`, y ▶.
- **Datos de Supabase:** en `android/local.properties` (no se sube a Git) van `SUPABASE_URL` y `SUPABASE_PUBLISHABLE_KEY`, copiados de `docs/config.js`.
- **Compilar y probar:** desde `android/`, `.\gradlew.bat assembleDebug testDebugUnitTest`.
- **APK firmada:** `.\gradlew.bat assembleRelease` → `android/app/build/outputs/apk/release/app-release.apk`. La llave (`armario-ia.jks`) y sus contraseñas están en `~/.armario/` (fuera del repositorio). Sin esa llave no se pueden publicar actualizaciones: guárdala también en otro lugar seguro.
- **Paquete:** `com.vbecerra.armarioia` (distinto al de la app Expo, que hay que desinstalar una vez).
- **Funciones que usa:** `sugerir`, `armar`, `analizar-prenda`, `planchar-prenda`, `vestir-pinta`, `asistente` y `eliminar-cuenta`. Después de cambiar prompts en `_shared`, vuelve a desplegar `planchar-prenda`; después de cambiar el motor, vuelve a desplegar `mcp`, `sugerir` y `armar`.
- **Diseño:** el logo de percha se comparte entre el encabezado, el ícono y el inicio. En Ajustes se elige entre cuatro paletas; la selección se guarda en el teléfono y funciona en modo claro u oscuro.
- **Categorías propias:** el selector de tipo de prenda incluye «+ Crear categoría». Cada categoría queda asociada a la cuenta y a un grupo; aplicar la migración `20261209000000_categorias_personales.sql` antes de usar esta función.
- **Clima y recomendaciones:** Hoy considera temperatura, lluvia y ocasión, y reparte las propuestas entre más prendas, dando descanso a las usadas recientemente sin ignorar gustos e historial. Tras cambiar el motor, regenera `docs/lib/motor.js` y despliega de nuevo `mcp`, `sugerir` y `armar`.
- **Google Calendar en Android:** se autoriza desde Calendario con permisos de solo lectura; la app recupera el acceso silenciosamente al volver a esa pantalla, sin guardar el token en Supabase ni en el teléfono. El permiso se revoca desde Ajustes. Para conectar, habilita Google Calendar API y configura en el mismo proyecto de Google Cloud un cliente OAuth de tipo Android con el paquete `com.vbecerra.armarioia` y las huellas SHA-1 de debug/release.
- **Pronóstico en el Calendario:** muestra los próximos siete días para la ciudad guardada en el perfil; al seleccionar un día se ven temperaturas y probabilidad de lluvia por franjas. Al armar una pinta para esa fecha, el análisis consulta el pronóstico de ese día y considera temperatura y lluvia. Requiere desplegar la versión actualizada de la función `sugerir`.
