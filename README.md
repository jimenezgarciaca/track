# Track

App Android minimalista para cargar, grabar y seguir rutas GPX sobre mapas sin conexión. Uso personal.

Es un fork independiente de [Offline GPX](https://github.com/Samq64/OfflineGPX) (Samuel Q., GPLv3+), recortado a lo imprescindible. Igual que el original, la app no tiene permiso de internet: los mapas son ficheros [Mapsforge](https://download.mapsforge.org) `.map` que se importan a mano y las rutas son ficheros `.gpx` normales.

Requiere Android 12 o posterior.

## Compilación

GitHub Actions ejecuta los tests y compila el APK en cada push a `main`. Si existen los secretos `SIGNING_KEYSTORE_BASE64` y `SIGNING_STORE_PASSWORD` (alias de la clave: `track`, o el del secreto opcional `SIGNING_KEY_ALIAS`), el APK sale firmado y se publica en la release `ultima`.

En local hace falta el SDK de Android y un JDK 17 o posterior:

```sh
./gradlew :core:test :app:testDebugUnitTest
./gradlew :app:assembleDebug
```

La compilación falla si alguna dependencia añade un permiso de red al manifiesto (`CheckNoNetworkPermissions` en `app/build.gradle.kts`).

## Licencia

GPLv3 o posterior, como el proyecto original. Ver [LICENSE](LICENSE).
