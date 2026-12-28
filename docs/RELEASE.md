# Publicar un release de Echo

Procedimiento obligatorio para cada versión que llega a los custodios. Es la forma en que salieron la v1.0.4 y la v1.0.5. Quien publique (persona o agente) sigue todos los pasos en orden y no se salta la prueba en teléfono.

La app se distribuye como APK por https://echo-app.ai27.com/, que redirige al último release de GitHub de este repo. No hay tienda ni forma de forzar la actualización: lo que se publica lo descarga cualquier custodio de inmediato, y desde la v1.0.5 la propia app avisa que hay versión nueva.

## Antes de construir

1. La versión ya está en `pf-appcus-m`: `versionCode` y `versionName` subidos en `app/build.gradle.kts`, con su entrada en `CHANGELOG.md`, promovida `-d → -q → -m` con CI en verde.
2. Lo que la versión necesita del lado de Firebase (reglas, índices, funciones de `pf-infra-firebase`) ya está desplegado en producción. Se anota en las notas, sección «Requisitos ya cumplidos».

## Construir y verificar

Desde una copia limpia de `pf-appcus-m`, nunca desde la rama de trabajo:

```bash
git fetch origin
git worktree add --detach /tmp/appcus-m origin/pf-appcus-m
cp keystore.properties local.properties /tmp/appcus-m/
mkdir -p /tmp/appcus-m/app/keystore && cp app/keystore/release.jks /tmp/appcus-m/app/keystore/
cd /tmp/appcus-m && ./gradlew clean :app:assembleRelease
```

3. **La firma es la de producción.** El SHA-256 del certificado debe ser el mismo que el del release anterior; si no lo es, no se publica (Android no deja actualizar y habría que desinstalar, lo que borra la cola local):

   ```bash
   BT=$(ls -d ~/Library/Android/sdk/build-tools/* | sort -V | tail -1)
   $BT/apksigner verify --print-certs app/build/outputs/apk/release/app-release.apk | grep SHA-256
   ```

   Certificado vigente: `CN=Echo, OU=AI27, O=AI27, L=CDMX, ST=CDMX, C=MX`, SHA-256 `61d31a98bf62f67fef33eab4712b73ccac7933dfa6d5567e3090e80ddea00472`.
4. `aapt2 dump badging` muestra el `versionCode` y `versionName` esperados.
5. Se borran la llave y `keystore.properties` de la copia temporal y se quita el worktree.

## Probar en un teléfono

6. Instalar como actualización sobre la versión publicada (`adb install -r`), no como instalación nueva: así se prueba la migración de Room y que la cola local sobrevive.
7. Prueba manual mínima: captura de foto y de audio, subida, cierre de reporte y que el reporte quede `CERRADO` en el panel. Se agregan los casos propios de la versión.

## Publicar

8. Tag ligero `vX.Y.Z` sobre el commit de `pf-appcus-m` que se construyó, creado con el release.
9. Dos archivos en el release, el mismo APK:
   - `echo-prod-vX.Y.Z-vcN.apk`: el nombre histórico, con versión.
   - `echo-prod.apk`: nombre fijo. Es el que sirve `https://github.com/AI27-Tech/pf-app-custodio/releases/latest/download/echo-prod.apk`, el destino de https://echo-app.ai27.com/. Sin este archivo, el enlace que usan los custodios y el botón del aviso de versión nueva siguen bajando la versión anterior.
10. Notas con la plantilla de abajo.

```bash
cp app-release.apk echo-prod-vX.Y.Z-vcN.apk && cp app-release.apk echo-prod.apk
gh release create vX.Y.Z echo-prod-vX.Y.Z-vcN.apk echo-prod.apk \
  --target <sha-de-pf-appcus-m> --title vX.Y.Z --notes-file notas.md --latest
```

11. Comprobar que el enlace público entrega la versión nueva (el SHA-256 debe ser el del APK publicado):

```bash
curl -sL https://echo-app.ai27.com/ -o /tmp/echo.apk && shasum -a 256 /tmp/echo.apk
```

12. Avisar a los custodios con el mensaje para instalar la versión nueva.

## Plantilla de notas

Mismo formato que la v1.0.4. En español, cada punto dice qué cambia para el custodio o para la operación, no cómo está hecho.

```markdown
## Echo vX.Y.Z (versionCode N)

APK de producción firmado. Update sobre vX.Y.W (versionCode N-1); conserva los datos y la cola local.

### Qué incluye
- **<Cambio visible, en negritas>.** <Qué pasaba antes y qué pasa ahora, en una o dos frases.>

### Requisitos ya cumplidos
- <Reglas, índices o funciones desplegados en producción que la versión necesita.>
- Base de datos local vK (migración automática desde vK-1), si cambió.

### Verificación
- CI en verde sobre `pf-appcus-m` (`<sha corto>`).
- Prueba manual en <modelo> actualizando desde vX.Y.W: <casos probados>.

### Build
- Construido desde `pf-appcus-m` en `<sha corto>`, con `clean` previo.
- Firmado con el certificado de producción `CN=Echo` (SHA-256 `61d31a98…00472`), el mismo de vX.Y.W.
- SHA-256 del APK: `<sha256>`.
```
