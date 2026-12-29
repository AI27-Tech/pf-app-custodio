# Echo

Captura en campo para los custodios de AI27: fotos y notas de voz con metadatos (fecha, hora, GPS, autor, placa y etiqueta) que reemplazan el envío por WhatsApp. Cada archivo sube de inmediato a Firebase; el reporte (un viaje) es el contenedor que los agrupa.

Para el diseño, el contrato de datos y el roadmap completo: `docs/PLAN.md`.

## Estado

- Versión **1.0.4** (`versionCode 5`, `app/build.gradle.kts`). `minSdk 26`, `targetSdk` y `compileSdk` 37.
- Fases B1 a B7 completadas según `docs/PLAN.md` §9. Los cambios posteriores (correo + contraseña, retiro del etiquetado, WebP y `RevelarFoto`, índices de Room) están en `CHANGELOG.md`.
- Ramas: `pf-appcus-d` (integración), `pf-appcus-q` y `pf-appcus-m`. El trabajo entra por PR hacia `-d`; los PR de promoción `-d → -q` y `-q → -m` los abre `.github/workflows/promotion-pr-dq.yml` y `promotion-pr-qm.yml`.
- CI (`.github/workflows/ci.yml`): en cada PR y push a las tres ramas corre `testDebugUnitTest` y compila `assembleDebug` y `assembleDebugAndroidTest`. No corre las pruebas instrumentadas ni construye el release.
- Stack: Kotlin 2.3, Jetpack Compose (Material3), Hilt, Room 3 (esquema versión 7), WorkManager, CameraX y Firebase (Auth, Firestore, Storage, Crashlytics, Analytics). Versiones en `gradle/libs.versions.toml`.

## Cómo funciona hoy

- **Identidad:** el custodio inicia sesión con **correo + contraseña** (`signInWithEmailAndPassword`). Después de autenticar, la app comprueba que exista el documento `correos_autorizados/{correo en minúsculas}`; si no existe, cierra la sesión. El teléfono ya no es llave de acceso.
- **Captura:** foto y nota de voz con GPS por archivo. No hay etiquetado ni candado por situación: el archivo se encola para subir en cuanto termina el GPS (o su timeout de 8 s). El cierre del viaje admite un comentario.
- **Fotos:** el obturador copia el JPEG crudo sin decodificar y `RevelarFoto` lo revela una sola vez fuera del hilo principal: marca de agua y WebP con lado largo máximo de 1280 px. El worker de subida nunca sube una foto cruda: si encuentra una con más de 20 s de captura, la revela sin mapa antes de subirla.
- **Subida:** WorkManager con reintentos. Los repositorios de Firestore y Storage son idempotentes y la cola global se ve en Pendientes.
- **Firebase:** proyecto `custodio-906e7268` (`app/google-services.json`, versionado a propósito: no es un secreto). Las reglas, las funciones y el aprovisionamiento viven en `../pf-infra-firebase`.

## Estado de producción

La autorización vive en `pf-infra-firebase` (reglas, función `beforeCreate` de Identity Platform y aprovisionamiento). El estado vigente de las reglas, la función y las cuentas está en el README y en `DESPLIEGUE-PROD-CHECKLIST.md` de ese repo. Del lado de la app:

- **Catálogo de etiquetas:** `catalogos/etiquetas` sigue en el contrato de datos, pero el etiquetado está retirado del flujo de captura (`docs/PLAN_RETIRO_ETIQUETADO.md`). El código quedó comentado, no borrado.
- **Panel del analista:** lo atiende `pf-web-frontend-analist-panel`; sus perfiles se dan de alta en infra (`provision/perfiles.js`, colección `acceso_panel`).
- **Pendiente manual (GA4):** registrar los parámetros de `foto_revelada` como dimensiones y métricas personalizadas.

## Build y verificación

```bash
./gradlew assembleDebug          # APK de desarrollo
./gradlew testDebugUnitTest      # pruebas JVM (JUnit4, sin dispositivo)
./gradlew assembleRelease        # APK firmado para el campo
./gradlew installDebug           # instalar en dispositivo conectado
cd ../pf-infra-firebase && npm test # reglas de Firestore/Storage contra el Emulator Suite
```

### Pruebas instrumentadas contra el Emulator Suite

`app/src/androidTest/.../data/remote/RemotoEmuladorTest.kt` ejercita `FirebaseReporteRemoto`
y `FirebaseMedioRemoto` contra los emuladores. Es la red de regresión del hallazgo **B1** de
`docs/AUDIT.md` (las escrituras a Firestore no funcionaban y ninguna prueba lo detectaba),
así que conviene correrla antes de cada release.

Requiere **tres pasos**, y el segundo es el que se olvida:

```bash
# 1. Levantar los emuladores en la máquina de desarrollo
cd ../pf-infra-firebase && npx firebase emulators:start --only firestore,storage,auth

# 2. Abrir los túneles al dispositivo (en otra terminal)
adb reverse tcp:8080 tcp:8080    # Firestore
adb reverse tcp:9199 tcp:9199    # Storage
adb reverse tcp:9099 tcp:9099    # Auth

# 3. Correr las pruebas
./gradlew connectedDebugAndroidTest
```

**Por qué hacen falta los túneles.** `ModoEmulador.HOST` es `127.0.0.1`, y dentro de un
teléfono eso apunta al propio teléfono, no a tu Mac. `adb reverse` hace que el puerto local
del dispositivo salga por el cable hacia el host, así que la constante sigue sirviendo sin
cambiarla. En un emulador de Android la alternativa sería `10.0.2.2`, pero `adb reverse`
funciona en los dos casos y evita tener dos configuraciones. Sin los túneles las pruebas
fallan con `SinConexion` y parece un problema de las reglas cuando no lo es.

Los túneles se caen al desconectar el cable; `adb reverse --list` los muestra.

Para correr una sola clase:

```bash
./gradlew connectedDebugAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.ai27.app.custodio.data.remote.RemotoEmuladorTest
```

(Nota: `connectedDebugAndroidTest` no acepta `--tests`; se filtra con esa propiedad.)

## Provisión de equipos y cuentas

El backend (reglas, funciones y aprovisionamiento) vive en `../pf-infra-firebase`; su README es la fuente del procedimiento completo. Aquí solo lo que toca a esta app.

### Alta y baja de custodios

La identidad del custodio es su **correo + contraseña**. Las cuentas **solo nacen del aprovisionamiento** con Admin SDK: la app no crea cuentas, solo autentica las existentes, y el alta por cliente está restringida a administradores en Identity Platform.

- **Alta:** llenar `provision/custodios.csv` (columnas `correo,contrasena,nombre,telefono`; el real no se versiona, hay un `custodios.example.csv`) y correr el script, que es idempotente. Crea la cuenta de Authentication, el directorio `usuarios/{uid}` y la allowlist `correos_autorizados/{correo}`:

  ```bash
  export GOOGLE_APPLICATION_CREDENTIALS="$HOME/custodio-service-account.json"   # gitignored
  export GOOGLE_CLOUD_PROJECT=custodio-906e7268
  cd ../pf-infra-firebase/provision && node provisionar.js custodios.csv
  ```

  Poner el correo solo en la allowlist no basta: sin cuenta de Authentication no puede entrar.
- **Baja:** borrar el documento del correo en `correos_autorizados` (Firestore) y revocar la cuenta en Authentication. Quitar el correo del CSV no lo da de baja. Los documentos ya subidos no se tocan.
- **Candado en el servidor:** la función `bloquearCorreoNoAutorizado` (`user.beforeCreate`, en `../pf-infra-firebase/functions`) rechaza altas de correos fuera de la allowlist. Runbook: `../pf-infra-firebase/functions/DESPLIEGUE.md`.
- **Emulador:** el Auth emulator no envía correos reales. Para iniciar sesión hay que tener la cuenta y su documento en `correos_autorizados`; el seed (`../pf-infra-firebase/seed`) y su procedimiento están en el README de infra.

### Analistas y clientes del panel

El panel web los resuelve con el perfil `acceso_panel/{correo}` que escribe `provision/perfiles.js` en infra (`config/analistas.correos` queda como respaldo mientras dure la transición). No se administran desde esta app.

### Instalación en equipos (sideload)

Cada versión que llega a los custodios se publica con **[`docs/RELEASE.md`](docs/RELEASE.md)**: build desde `pf-appcus-m`, verificación de la firma, prueba en teléfono, release de GitHub con notas y enlace https://echo-app.ai27.com/. Lo de abajo es la instalación manual en un equipo.

1. Construir el APK firmado de release:

   ```bash
   ./gradlew assembleRelease
   # app/build/outputs/apk/release/app-release.apk
   ```

2. Copiarlo al equipo (cable, pendrive o App Distribution) e instalarlo. En Android la instalación requiere permitir "orígenes desconocidos" para el instalador usado; decidir con el responsable de los equipos si los dispositivos se gestionan (MDM) para centralizar la instalación y las actualizaciones.

3. Vehículo de distribución preferido para las actualizaciones: **App Distribution** (ver abajo).

### Firma de release — qué resguardar

La firma vive en `app/keystore/release.jks` con sus contraseñas en `keystore.properties`. **Ambos están gitignored a propósito** y son la pieza que permite actualizar instalaciones ya desplegadas sin desinstalar:

- **Respaldo obligatorio:** copiar `app/keystore/release.jks` y `keystore.properties` fuera del repo (gestor de secretos o caja fuerte) y anotar quién los custodia.
- Si se pierden, cualquier APK nuevo firmado con otra llave no podrá pisotear una instalación previa: habría que desinstalar y perder lo que haya en cola sin subir.
- No se suben al repo ni al CI mientras no exista un mecanismo seguro de secretos.
- **El cert actual es `CN=Echo, OU=AI27, O=AI27, L=CDMX, ST=CDMX, C=MX`** (alias `echo`), regenerado el 2026-09-25 con las mismas contraseñas, algoritmo y vigencia que el anterior (`CN=App Custodio`). Se hizo porque en ese momento no había ningún equipo en campo. Desde que las versiones 1.0.x se instalan en equipos, el keystore está congelado: cambiarlo obligaría a reinstalar y perder la cola local de evidencia.

### App Distribution

Requisitos: `firebase login` con una cuenta con acceso al proyecto, la app registrada en la consola (Firebase → Project settings → Your apps → `mobilesdk_app_id`) y un **grupo de testers** creado. Repartir el APK a un grupo:

```bash
firebase appdistribution:distribute app/build/outputs/apk/release/app-release.apk \
  --app <MOBILE_SDK_APP_ID> \
  --groups <nombre-del-grupo> \
  --release-notes "Cambios de esta versión"
```

Flujo sugerido: grupo `testers` (verificación) primero y grupo `campo` (los custodios) cuando el reporte de prueba esté aprobado. Las notas de versión van en español (México).

## Marca de agua en fotos

Cada foto de evidencia se graba con una marca de agua **irreversible** sobre la imagen (WebP final): fecha y
hora de captura (arriba-izquierda, `YYYY/MM/DD HH:MM:SS` en **hora local del dispositivo**),
coordenadas GPS en grados decimales (abajo-derecha) y un snapshot del mapa del punto
(abajo-izquierda). Solo las fotos se marcan; el audio no. El diseño completo está en
`docs/PLAN_MARCA_DE_AGUA.md`.

La marca se compone **en segundo plano** dentro de `RevelarFoto`, después de que el GPS resuelve
(o vence su timeout de 8 s): el obturador solo guarda el JPEG crudo, sin decodificar, y el revelado
lo reemplaza una sola vez por el WebP de 1280 px ya estampado antes de encolar la subida. La
miniatura de 320 px sale limpia, sin marca. Detalle: `docs/PLAN_REVELAR_FOTO.md`.

### Alta de la API key de Google Maps (paso humano)

El snapshot del mapa usa el **Maps SDK for Android**, que exige una API key. Sin ella la app
compila y funciona, pero las fotos salen con fecha+coords **sin** el tile de mapa (y lo mismo
pasa en campo sin conectividad: el mapa se omite y el resto se graba igual).

1. En la **consola de Google Cloud** del proyecto, habilitar **Maps SDK for Android** y crear
   una API key (conviene restringirla al `applicationId` `com.ai27.app.custodio` y a ese SDK).
2. Agregar la key a `local.properties` (gitignored, igual que `sdk.dir`):

   ```properties
   MAPS_API_KEY=AIza...tu_key
   ```

3. Reconstruir. El build la inyecta como `manifestPlaceholders["MAPS_API_KEY"]` en el
   `meta-data` `com.google.android.geo.API_KEY` del manifest. **La key nunca se commitea.**

## Crashlytics

Plugin de Gradle aplicado y SDK inicializado en `AppCustodioApplication`; la recolección está habilitada de forma explícita en el manifest. Nota: con R8 apagado no hay archivo de mapping, así que las trazas no vienen desofuscadas (es aceptable con el código sin ofuscar).

## Verificación manual del ciclo completo

Con un equipo real y una cuenta de custodio aprovisionada:

1. Iniciar sesión con correo y contraseña, crear un viaje por número económico y capturar foto/audio con GPS.
2. Cerrar el viaje y comprobar que aparece en Historial (y su detalle en solo lectura).
3. Descartar otro viaje con motivo y verificar que se sincroniza y que no sube evidencia nueva.
4. En modo avión: capturar, recuperar red y ver cómo la cola sube sola; reintentar manualmente una celda FALLIDA.
5. Derribar la app con una excepción y confirmar el crash en Crashlytics.
6. **Marca de agua** (requiere `MAPS_API_KEY` configurada): capturar una foto en tres condiciones y confirmar lo grabado sobre el pixel del archivo subido:
   - Con red + permiso de ubicación → fecha (arriba-izq) + coordenadas (abajo-der) + mapa (abajo-izq).
   - Sin permiso de ubicación → solo fecha.
   - Con permiso pero en modo avión → fecha + coordenadas, sin mapa.
   Confirmar además que la miniatura de la rejilla queda **sin** marca, que el obturador no se demora y que la foto subida es WebP (`image/webp`).
