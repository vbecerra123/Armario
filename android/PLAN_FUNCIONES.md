# Plan de trabajo · Nuevas funciones de Armario IA (Fases 10 a 19)

> Escrito el 2026-12-09. Sigue las reglas de `CLAUDE.md`: trabajar por fases y en orden, mostrar el resultado de cada fase y esperar el "ok" antes de seguir.
> Las versiones de las librerías **no** se escriben aquí: se buscan en su página oficial al empezar la fase (última **estable**) y van a `gradle/libs.versions.toml`.

## Índice

| Fase | Función | Inspirada en | Tamaño |
|---|---|---|---|
| 10 | Puesta al día (lo pendiente de la revisión) | — | S |
| 11 | Aviso de la mañana y widget de Hoy | Cladwell (outfit diario) | L |
| 12 | Compras, estadísticas y prendas olvidadas | Whering, Acloset, Indyx, Stylebook | L |
| 13 | "¿Me lo compro?", huecos del armario y lista de deseos | Tiendas con probador, Cladwell (shopping list) | XL |
| 14 | Lavandería rápida | — | S |
| 15 | Compartir una pinta | Whering Social | S |
| 16 | Maleta para viajes | Whering, Indyx | L |
| 17 | Retos y rachas | — | M |
| 18 | Donar, vender o regalar | Whering (donar), Indyx (resale) | M |
| 19 | Probador con tu propia foto (opcional) | Tryoom, Wairra, Cladwell "See it on me" | L |

S = 1 sesión · M = 2 · L = 3–4 · XL = 5 o más.

---

## Principios para todas las fases

1. **Las reglas viven en el servidor.** Todo lo que decide qué combina, qué falta o qué llevar va en `supabase/functions/_shared/` (TypeScript puro, con pruebas Deno), igual que `motor.ts`. Así lo usan la app, la web y el conector MCP de Claude. En Kotlin solo van los textos y las listas de interfaz (en `Catalogos.kt`, diciendo de dónde salen).
2. **Base de datos.** Cada cambio es una migración **nueva** (`AAAAMMDDHHMMSS_nombre.sql`) con RLS ("cada quien ve lo suyo"), topes por persona (como el de 500 prendas) y `check` en los textos. Nunca se edita una migración existente.
3. **Paridad con la web.** Para cada función se decide si es solo de la app (widget, notificaciones, compartir) o también de la web. El backend se hace para los dos; la pantalla web puede quedar para después, pero queda anotada.
4. **Conector MCP.** Lo nuevo que tenga sentido preguntarle a Claude (estadísticas, maleta, "¿me lo compro?", huecos) se agrega también como herramienta en `supabase/functions/mcp/`.
5. **Privacidad.** Nada de fotos ni datos personales nuevos sin explicarlo. Lo que se manda a una IA se dice en la pantalla. Las fotos que no se piden guardar (la de la tienda, la de tu cuerpo) se quedan en memoria.
6. **Errores en español** con `traducir()`; sin conexión, la app no se congela ni pierde lo escrito.
7. **Antes de cerrar cada fase:** `.\gradlew.bat assembleDebug` y `.\gradlew.bat testDebugUnitTest` sin errores, `deno test` de lo que se tocó en `_shared`, la prueba "Listo cuando" en el emulador con captura, y el commit por separado (app / backend) revisando `git status` y `git diff --stat`.

---

## Herramientas

| Herramienta | Para qué | Estado |
|---|---|---|
| Android Studio + emulador Pixel con Google Play | Compilar, Previews, pruebas, capturas | Listo |
| Teléfono real (Android 14+) | Widget, notificaciones, Google, rendimiento | Listo |
| `npx supabase` (CLI) | Migraciones (`db push --remote`) y despliegues (`functions deploy … --no-verify-jwt`) | Listo. **El modo automático bloquea los cambios en producción**: los corres tú, o agregas una regla de permiso para `npx supabase db push` y `functions deploy` |
| **Deno** | `deno test` de `_shared` y de las funciones | **Falta instalar:** `winget install DenoLand.Deno` |
| esbuild | Volver a generar `docs/lib/motor.js` si cambia `motor.ts` (comando en el README, "Código compartido") | Por `npx` |
| `adb` | Capturas (`adb shell screencap -p /sdcard/captura.png` + `adb pull`), probar el widget y las notificaciones | Listo |
| Skills de Android Studio | `glance-canonical-layouts` y `glance-appwidget-updates-and-memory` (Fase 11), `testing-setup`, `jetpack-compose-performance`, `play-policy-insights` (antes de publicar: notificaciones y fotos), `android-cli` (capturas) | Disponibles |
| `version_lookup` del IDE + página oficial | Versión estable de cada librería nueva | — |

### Librerías nuevas (versión estable por confirmar al empezar)

| Librería | Fase |
|---|---|
| `androidx.work:work-runtime-ktx` (WorkManager) | 11, 14, 17 |
| `androidx.glance:glance-appwidget` y `androidx.glance:glance-material3` | 11 |

Nada más. Compartir usa el `FileProvider` que ya existe; el selector de fechas es el `DatePicker` de Material 3.

---

## Fase 10 · Puesta al día

1. Commit de la revisión de seguridad (respaldo de la sesión, Google atado a la cuenta, geocodificación con tiempo de espera, barra inferior).
2. `npx supabase db push --remote`: aplica `20261209000000_categorias_personales.sql` y `20261209000100_limites_categorias.sql`.
3. `npx supabase functions deploy planchar-prenda --no-verify-jwt` y `… deploy sugerir --no-verify-jwt`.
4. En Google Cloud: clientes OAuth de **Android** para `com.vbecerra.armarioia` con el SHA-1 de debug y de release (y el de Play si se publica allí).
5. Instalar Deno y correr `deno test supabase/functions/`.

**Listo cuando:** crear una categoría propia funciona; "Mejorar con IA" y "Planchar con IA" dan resultados distintos; Calendario muestra "Próximos 7 días"; "Conectar Google" muestra tus eventos.

---

## Fase 11 · Aviso de la mañana y widget de Hoy

**Qué hace**
- **Widget** (pantalla de inicio): clima de hoy (mín–máx y lluvia) y la pinta planeada para hoy con miniaturas. Si no hay pinta planeada: el consejo del clima y el botón "Sugerirme algo". Tocarlo abre la app en Hoy. Dos tamaños: pequeño (solo clima + texto) y mediano (con fotos).
- **Aviso de la mañana** (opcional, apagado por defecto): a la hora que elijas (6:30 por defecto): "Hoy 14°–19°, 60 % de lluvia en la tarde. Tu pinta lista: Jean + camisa blanca". Si no hay pinta planeada: "¿Armamos algo? Toca para ver sugerencias".
- **Aviso de la noche** (opcional): "Mañana tienes *Reunión con cliente*. ¿Le planeamos una pinta?" (solo si Google Calendar está conectado y la app está abierta en ese teléfono con esa cuenta).

**Backend**
- `sugerir`: nuevo `{ resumen_dia: true, fecha? }` → `{ clima, consejo_datos, planeadas: [{ outfit_id, nombre, prendas[{ nombre, foto_path, grupo }] }] }`. **No escribe en `dias`** (el widget no debe crear filas vacías cada mañana).

**App**
- `ui/widget/WidgetHoy.kt` (`GlanceAppWidget`) + `ReceptorWidgetHoy` (`GlanceAppWidgetReceiver`) + `res/xml/widget_hoy_info.xml`. Seguir la skill `glance-canonical-layouts` para el diseño y `glance-appwidget-updates-and-memory` para el límite de memoria de las imágenes (reducir las miniaturas antes de dárselas a RemoteViews).
- `datos/TrabajoResumenDia.kt` (`CoroutineWorker`): llama `resumen_dia`, descarga y reduce las miniaturas (Coil → `Bitmap` de ≤ 200 px), guarda el resultado en el estado del widget y publica la notificación si toca. Si no hay sesión: el widget dice "Entra a Armario IA".
- Programación: `PeriodicWorkRequest` de 24 h con retraso inicial hasta la hora elegida, con red como restricción. Sin alarmas exactas (no hace falta ese permiso). Al cambiar la hora se reprograma (`ExistingPeriodicWorkPolicy.UPDATE`).
- El widget también se actualiza al hacer "Me la pongo", al planear o quitar una pinta de hoy y al cerrar sesión (que lo deja en "Entra a Armario IA").
- Ajustes › nueva tarjeta **Avisos**: interruptor "Aviso de la mañana" + hora (`TimePicker`); interruptor "Recordarme planear mañana". Al activar, en Android 13+ pide `POST_NOTIFICATIONS`; si lo niega, explica cómo activarlo y deja el interruptor apagado.
- Canal de notificación "Tu pinta del día" (importancia normal, sin sonido fuerte).
- Preferencias en DataStore: `aviso_manana`, `hora_aviso`, `aviso_noche`.

**Pruebas**
- Unitarias: texto del aviso (`ReglasAviso`): con y sin pinta, con lluvia, sin clima. Cálculo del retraso hasta la próxima hora elegida (cruza medianoche, cambio de día).
- Deno: `resumen_dia` no escribe en `dias`.
- Emulador: `adb shell cmd jobscheduler run -f com.vbecerra.armarioia <id>` o la pestaña *App Inspection › Background Task Inspector* para forzar el trabajo.

**Listo cuando:** el widget muestra el clima y la pinta planeada de hoy y al tocarlo abre Hoy; con el aviso a una hora cercana llega la notificación; con el permiso negado no se rompe nada; al cerrar sesión el widget dice "Entra a Armario IA".

---

## Fase 12 · Compras, estadísticas y prendas olvidadas

**Qué hace**
- En cada prenda: **precio** (opcional, en pesos, con separador de miles) y **fecha de compra** (opcional).
- Pantalla **"Tu armario en números"** (desde Armario y desde Ajustes › Tus datos):
  - Cuántas prendas tienes y cuántas usaste en los últimos 30 días (porcentaje).
  - Las 5 más usadas y las 5 que menos.
  - **Costo por uso** de cada prenda con precio (precio ÷ veces usada), ordenable; valor total del armario.
  - Colores dominantes (barra con las muestras de `Catalogos.COLORES`).
  - Por grupo: cuántas tienes de cada uno.
- **Prendas olvidadas:** disponibles, que no son pijama, sin uso en 60 días (o nunca usadas y agregadas hace más de 30). En Hoy, una tarjeta discreta: "¿Hoy le damos una oportunidad a tu chaqueta verde?" con "Sugerirme con ella" (usa `incluir_prenda_id`, que `sugerir` ya acepta) y "Ahora no" (no la vuelve a mostrar en 7 días).

**Base de datos** (`…_compras_y_estadisticas.sql`)
- `prendas`: `precio numeric(12,0) check (precio >= 0 and precio <= 100000000)`, `fecha_compra date check (fecha_compra <= current_date)`. Ambas nulas por defecto.
- Volver a crear `v_prendas` con las columnas nuevas al final (`create or replace view` solo permite agregar al final).
- Función `public.estadisticas_armario()` (`security invoker`, `stable`, devuelve `jsonb`): todos los números de arriba, calculados con RLS. Así la web, la app y el MCP muestran lo mismo.
- Función `public.prendas_olvidadas(dias int default 60, limite int default 10)`.

**Backend:** herramienta MCP `estadisticas` que llama la función SQL.

**App**
- `PantallaPrenda`: campos Precio (teclado numérico, formato `$ 120.000`) y Fecha de compra (`DatePickerDialog`), en una sección plegable "Compra" para no alargar el formulario.
- `ui/estadisticas/PantallaEstadisticas.kt` + `EstadisticasViewModel`. Gráficas sencillas con Compose (barras con `Canvas`), sin librería de gráficas.
- `RepositorioArmario.guardar`: envía `precio` y `fecha_compra`. `Modelos.kt`: los campos nuevos con `@SerialName`.
- Exportar datos: incluye las columnas nuevas (sale solo de `v_prendas`).
- Web: campos en `armario.html` y una sección en `ajustes.html` (puede ir después).

**Pruebas:** unitarias del formato de precio y del costo por uso (división por cero → "sin usar todavía"); SQL probado con una cuenta de prueba.

**Listo cuando:** pongo precio a 3 prendas y veo su costo por uso; "Me lo pongo" lo baja; Hoy me ofrece una prenda olvidada y "Sugerirme con ella" trae outfits que la incluyen.

---

## Fase 13 · "¿Me lo compro?", huecos del armario y lista de deseos

**Qué hace**
- **"¿Me lo compro?"** (botón en Armario, junto a "Agregar"): foto de una prenda en la tienda (cámara o galería, o captura de una tienda en línea) →
  - "Combina con **14** cosas tuyas" y los 3 mejores outfits que la incluyen (con la foto de la tienda en su lugar).
  - "Ya tienes **2** parecidas" con sus fotos (mismo grupo y tipo, color principal cercano, mismo estampado).
  - Veredicto corto: 👍 *Buena compra* / 🤔 *Piénsalo* / ✋ *Ya tienes algo así*, siempre con el porqué.
  - Botones: **"La compré: agregarla"** (abre Agregar prenda con la foto y los datos ya llenos, sin volver a llamar a la IA), **"Guardar en mi lista de deseos"** y **"No, gracias"**.
  - La foto de la tienda **no se guarda** salvo que la agregues o la pases a la lista de deseos.
- **Huecos del armario:** en Estadísticas y en el asistente: "Con un zapato neutro (blanco o beige) desbloqueas 23 outfits más", "No tienes calzado para lluvia", "No tienes abrigo para menos de 12°".
- **Lista de deseos:** lo que quieres comprar (de "¿Me lo compro?", de un hueco o a mano), con nota y precio esperado. Al comprarla: "Ya la compré" → Agregar prenda.

**Base de datos** (`…_deseos.sql`)
- Tabla `deseos`: `id uuid`, `usuario_id` (default `auth.uid()`), `nombre` (1–120), `categoria_id`, `colores text[]`, `estampado`, `formalidad`, `calidez`, `precio_esperado`, `nota` (≤ 300), `foto_path` (opcional, en `<usuario_id>/deseos/<id>.jpg`), `origen` (`compra`, `hueco` o `manual`), `creado`. RLS completa. Tope: 200 por persona (trigger). Al borrar un deseo se borra su foto (como en las prendas).

**Backend**
- `_shared/compras.ts` (con `compras_test.ts`):
  - `evaluarCompra(armario, candidata, ctx)` → `{ combinaciones, mejores[3], parecidas[], veredicto, razones[] }`. Usa `generarCombinaciones` con la prenda virtual incluida (`incluirPrendaId`) y cuenta las combinaciones **nuevas** (las que no existían sin ella).
  - `parecidas(armario, candidata)`: mismo grupo, misma categoría o hermana, `armonia` alta del color principal, mismo estampado.
- `_shared/huecos.ts` (con pruebas): reglas declarativas `{ id, titulo, falta(armario), desbloquea(armario) }`: calzado neutro, calzado para lluvia, abrigo de calidez ≥ 4, prenda formal por grupo, básico neutro de arriba/abajo. `desbloquea` cuenta cuántas combinaciones nuevas daría una prenda modelo.
- Función `evaluar-compra` (o `accion: 'comprar'` en `armar`): entrada `{ candidata: { categoria_id, colores, estampado, formalidad, calidez } }`; `withSupabase({ auth: 'user' })`. La foto **no** viaja a esta función: solo los datos que devolvió `analizar-prenda` (que ya cuenta en el tope `ANALISIS_POR_DIA`).
- `armar` `accion: 'huecos'`. Herramientas MCP `me_lo_compro` (con texto: "camisa azul de rayas") y `huecos`.

**App**
- `ui/compras/PantallaMeLoCompro.kt` + `MeLoComproViewModel`: foto → reducir a 768 px → `analizar` → `evaluar-compra` → resultado. Reutiliza `ProcesadorFotos` y `ClienteIA`.
- Pasar a "Agregar prenda" con la foto y la sugerencia en memoria: `EditarPrenda(prendaId = null)` + un "borrador" en el repositorio (no en la ruta de navegación, porque la foto no cabe allí).
- `ui/deseos/PantallaDeseos.kt` (desde Armario y Estadísticas).
- Tarjeta "Lo que le falta a tu armario" en Estadísticas, con "Agregar a mi lista de deseos".

**Pruebas:** Deno de `evaluarCompra` (una prenda que combina con todo, una repetida, una que choca), de `parecidas` y de cada regla de `huecos`. Unitarias del veredicto en la app.

**Listo cuando:** con la foto de una camisa que ya tengo casi igual sale "Ya tienes algo así" con la foto de la mía; con un color nuevo que combina sale el número de outfits; "La compré" abre Agregar prenda ya lleno; el hueco de calzado para lluvia aparece si no tengo ninguno.

---

## Fase 14 · Lavandería rápida

**Qué hace**
- Después de "Me lo pongo" (Hoy, Calendario, Mis pintas): una hoja inferior "¿Algo va para lavar?" con las prendas de la pinta como chips (calzado y accesorios desmarcados por defecto). "Listo" las pasa a `lavanderia`.
- Armario: filtro **"En lavandería (N)"** y botón **"Ya lavé todo"** (todas vuelven a `disponible`, con opción de desmarcar alguna).
- Recordatorio opcional: si hay prendas en lavandería hace más de 5 días, un aviso suave el fin de semana.
- El motor ya deja fuera lo que no está `disponible`, así que las sugerencias no proponen ropa sucia.

**Backend / base de datos:** nada nuevo. Opcional: `prendas.estado_desde timestamptz` (con trigger que lo actualiza al cambiar `estado`) para el recordatorio.

**App:** `HojaLavanderia.kt` reutilizable; `RepositorioArmario.cambiarEstado(ids, estado)` en un solo `update ... in`; trabajo semanal de WorkManager para el recordatorio.

**Listo cuando:** "Me lo pongo" → marco la camisa para lavar → no aparece en Sugerirme → "Ya lavé todo" → vuelve a aparecer.

---

## Fase 15 · Compartir una pinta

**Qué hace**
- Botón **"Compartir"** en Mis pintas, en cada outfit de Hoy y en el día del Calendario.
- Si la pinta tiene imagen de "Ver cómo se ve", comparte esa; si no, arma un collage con las fotos de las prendas (el mismo de `VistaPinta`) con el nombre de la pinta y una marca pequeña "Armario IA".
- Texto: "¿Qué opinas de esta pinta para hoy?". Se elige la app (WhatsApp, Instagram…) con el selector del sistema.

**App**
- `datos/CompartirPinta.kt`: genera el JPEG en `cacheDir/compartir/` (se borran los de más de 1 día), lo expone con el `FileProvider` existente (agregar `<cache-path name="compartir" path="compartir/" />` a `rutas_fotos.xml`) y lanza `Intent.ACTION_SEND` con `FLAG_GRANT_READ_URI_PERMISSION`.
- Sin datos de la persona en la imagen (ni correo ni apodo).

**Listo cuando:** comparto una pinta por WhatsApp desde el emulador o el teléfono y llega la imagen con el texto.

---

## Fase 16 · Maleta para viajes

**Qué hace**
- Desde Calendario: **"Planear un viaje"** → ciudad, fecha de ida y regreso (máx. 14 días), plan de cada día (chips de `PLANES`, con "igual todos los días"), "¿Habrá lavadora?" y "Equipaje de mano".
- Resultado:
  - La **lista mínima de prendas** que da para todos los días, agrupada (Arriba, Abajo, Abrigo, Calzado…), con fotos y casillas **"Empacada"**.
  - El **outfit de cada día** con su clima.
  - Avisos: "Llueve el martes: va tu chaqueta impermeable", "Hace 8° de noche: lleva capa".
- "Planear en el calendario" deja cada outfit en `pintas_planeadas` con el momento "Viaje a Cartagena".
- Se puede cambiar una prenda, regenerar o agregar algo a mano. La lista se ve sin conexión (se guarda en la base y en la caché de la app).

**Clima:** Open-Meteo solo da pronóstico hasta 7 días (`clima.ts`). Para los días más lejanos se usa el clima típico de la ciudad en esa época (Open-Meteo Historical/Climate API, gratis y sin llave; **verificar** antes de usarla) y la pantalla dice "Pronóstico aproximado; se actualiza cuando falten 7 días". Botón "Actualizar clima".

**Base de datos** (`…_viajes.sql`)
- `viajes`: `id`, `usuario_id`, `ciudad`, `lat`, `lon`, `desde`, `hasta` (check `hasta - desde <= 13`), `opciones jsonb` (planes por día, lavadora, mano), `creado`. Tope: 50 por persona.
- `viaje_prendas`: `viaje_id`, `prenda_id`, `empacada boolean`, `agregada_a_mano boolean`. PK compuesta. RLS por el dueño del viaje.

**Backend**
- `_shared/maleta.ts` (con pruebas): `capsulaMaleta(armario, dias[{ fecha, clima, plan }], opciones)`. Algoritmo voraz: para cada día pide candidatos a `generarCombinaciones`, premia reutilizar prendas ya elegidas y castiga sumar nuevas, con un máximo de usos por prenda (más si hay lavadora) y calzado limitado (2–3 pares, 1 con equipaje de mano). Devuelve `{ prendas[], dias[{ fecha, prendas[] }], avisos[] }`.
- Función `maleta`: `{ accion: 'crear' | 'regenerar' | 'clima', viaje_id?, ciudad, desde, hasta, opciones }`; geocodifica, consulta el clima, guarda `viajes` y `viaje_prendas`. Herramienta MCP `planear_maleta`.

**App:** `ui/viajes/PantallaViajes.kt` (lista), `PantallaViaje.kt` (detalle con pestañas *Empacar* / *Día a día*), `ViajeViewModel`. Marcar "empacada" funciona sin conexión y se sincroniza después.

**Pruebas:** Deno del algoritmo: 5 días templados → ≤ 3 pares de calzado y reutiliza los pantalones; un día con lluvia → incluye algo `apta_lluvia`; sin suficiente ropa → aviso claro, sin fallar.

**Listo cuando:** planeo 4 días en otra ciudad, la lista tiene menos prendas que 4 outfits completos sin repetir, marco "empacada" sin conexión y al volver la red queda guardado; las pintas aparecen en el calendario de la web.

---

## Fase 17 · Retos y rachas

**Qué hace**
- **Racha:** días seguidos registrando lo que te pones (con "Me lo pongo"). Tarjeta pequeña en Hoy: "🔥 5 días seguidos". Sin regaños si se rompe ("¡Empecemos otra!").
- **Retos** (uno activo a la vez, opcionales):
  - *30 días sin repetir pinta.*
  - *Rescata 10 prendas olvidadas este mes* (usa la Fase 12).
  - *Un color nuevo por semana.*
  - *Una semana solo con 15 prendas* (mini cápsula elegida por el motor).
- Al cumplir uno: una celebración sencilla en la app y la insignia en Ajustes › Tus datos.

**Base de datos** (`…_retos.sql`): tabla `retos` (`id`, `usuario_id`, `tipo` con check, `inicio`, `fin`, `estado`: activo, cumplido o abandonado, `datos jsonb`), máx. 1 activo (índice único parcial). Función `public.progreso_retos()` (`security invoker`) que calcula racha y progreso desde `usos`, `outfit_prendas` y `prendas`.

**App:** tarjeta en Hoy, `PantallaRetos.kt`, textos en `Catalogos.kt` (`RETOS`). Las notificaciones de reto usan el canal de la Fase 11 y respetan el interruptor de avisos.

**Listo cuando:** registro 2 días seguidos y la racha dice 2; empiezo "30 días sin repetir" y repetir una pinta muestra que el reto se rompió.

---

## Fase 18 · Donar, vender o regalar

**Qué hace**
- En Estadísticas: **"¿Las sueltas?"** con las prendas sin usar en 6 meses (no favoritas, no pijama), una por una, con la foto grande y 4 botones: **Me la quedo** (no la vuelve a preguntar en 90 días), **Donar**, **Vender**, **Regalar**.
- Donar, vender o regalar la deja `archivada` con el motivo y la fecha (no se borra: sigue en tu historial y puedes recuperarla).
- Resumen: "Este año soltaste 12 prendas". Para vender: "Copiar descripción" con nombre, talla (si la tiene en notas), colores y la foto, lista para Marketplace o WhatsApp (sin integración con tiendas).

**Base de datos** (`…_soltar.sql`): `prendas.motivo_archivo` (check: `donada`, `vendida`, `regalada` u `otro`), `prendas.archivada_en date` y `prendas.revisar_despues date`.

**App:** `PantallaSoltar.kt`, reutiliza Compartir (Fase 15) para la foto y el texto. Filtro "Archivadas" en Armario para recuperarlas.

**Listo cuando:** marco una prenda como donada, desaparece del armario y de las sugerencias, aparece en "Archivadas" y en el resumen del año; "Me la quedo" la saca de la lista por 90 días.

---

## Fase 19 · Probador con tu propia foto (opcional, decisión tuya)

**Antes de empezar, decidir contigo:** se sube una foto de cuerpo entero de la persona a un proveedor de IA. Hay que elegir el proveedor (que acepte dos imágenes: la persona y el collage), revisar sus condiciones de uso de datos y escribir el texto de privacidad.

**Qué hace**
- En "Ver cómo se ve", un modo nuevo **"En mí"**: subes una foto de cuerpo entero (con guía: de frente, buena luz, fondo simple) y la IA te muestra con la pinta puesta.
- Por defecto la foto **no se guarda**: se usa en ese momento. Opcional "Recordar mi foto en este teléfono" (archivo privado de la app, nunca en Supabase) con "Borrar mi foto".
- Consentimiento explícito la primera vez, con el texto de a dónde va la foto.

**Backend:** `vestir-pinta` acepta `modo: 'en_mi'` con `imagen_persona` (≤ 1024 px, se valida tamaño y tipo); cuenta en el mismo tope `VISTAS_POR_DIA`. La imagen resultante se guarda como hoy (`<usuario_id>/pintas/<outfit_id>.jpg`) solo si la persona pulsa "Guardar".

**Listo cuando:** con mi foto veo la pinta puesta; sin aceptar el consentimiento no se manda nada; "Borrar mi foto" la quita del teléfono.

---

## Riesgos y cómo los manejamos

| Riesgo | Plan |
|---|---|
| Topes de IA (`analizar-prenda` 40/día, vistas 15/día) | "¿Me lo compro?" gasta 1 análisis; avisar cuántos quedan. El resto de las fases no usa IA de pago. |
| Widget y avisos gastan batería o datos | Un solo trabajo diario con red como restricción; miniaturas pequeñas; nada de alarmas exactas. |
| `categorias.id` es `smallint` | Con el tope de 30 por persona alcanza para unas 1000 cuentas activas creando categorías. Si la app crece, migración para pasarlo a `integer` (hay que tocar `prendas.categoria_id`, `deseos.categoria_id` y volver a crear `v_prendas`). |
| Diferencias entre la web y la app | El backend es el mismo; cada fase deja anotado qué falta en la web. |
| Datos sensibles (precio, fotos de la persona) | Todo con RLS; la foto del cuerpo nunca va a Supabase; el exportar incluye todo lo nuevo; eliminar la cuenta lo borra todo (revisar `eliminar-cuenta` en las fases 13, 16 y 18, que crean carpetas o tablas nuevas). |
| Políticas de Google Play | Antes de publicar, correr la skill `play-policy-insights` (notificaciones, fotos, sección de seguridad de datos). |

## Al terminar todo

- Subir `versionCode` y `versionName`, generar la APK firmada (release, R8) y probarla en el emulador y el teléfono.
- Actualizar el README (sección de la app Kotlin) y el CLAUDE.md con las fases nuevas.
- Copia de seguridad de la llave `.jks` y sus contraseñas.
