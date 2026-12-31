<p align="center"><img src="docs/icono.png" width="96" alt=""></p>

<h1 align="center">Fuzee</h1>

<p align="center">Generador de contraseñas para Android que parte de una palabra tuya.</p>

<p align="center">
  <a href="https://github.com/AndresArreguy/fuzee-password/releases/latest"><b>Descargar el APK</b></a>
</p>

<p align="center"><img src="docs/captura.png" width="300" alt="Fuzee con la palabra guitarra: sus letras aparecen en amarillo entre caracteres al azar"></p>

Escribes una palabra, eliges de 8 a 40 caracteres y decides si lleva símbolos. Fuzee reparte tus letras entre caracteres al azar y cambia algunas por mayúsculas, números o símbolos parecidos. La misma palabra da una contraseña distinta cada vez.

## Instalar

1. Descarga `fuzee.apk` desde la [última versión](https://github.com/AndresArreguy/fuzee-password/releases/latest) en tu teléfono.
2. Ábrelo. Android te pedirá permiso para instalar apps desde el navegador o el gestor de archivos.
3. Acepta e instala.

Requiere Android 8 o posterior.

Cuando hay una versión nueva, la app te muestra un botón para actualizarla. La primera vez, Android te pedirá permiso para que Fuzee instale apps. Al actualizarse la app se cierra, así que copia antes la contraseña que tengas en pantalla.

Fuzee no guarda las contraseñas y no puede volver a generar una anterior. Cópiala a tu gestor de contraseñas antes de generar otra.

## Seguridad

- **La palabra no cuenta como protección.** Cambiar `a` por `4` no frena a quien descifra contraseñas. Por eso la palabra ocupa como máximo el 40 % y el nivel que ves se calcula solo con los caracteres al azar.
- **El azar viene del sistema.** Se usa el generador criptográfico de Android, sin favorecer ningún carácter.
- **Internet solo para actualizarse.** Al abrirse, la app pregunta a GitHub cuál es la última versión. No envía tu palabra ni tus contraseñas, y la pantalla que las muestra tiene bloqueado el acceso a la red. Como en cualquier visita, GitHub ve tu dirección IP.
- **Actualizaciones firmadas.** Android solo instala una versión nueva si está firmada con la misma clave que la que ya tienes.
- **Sin rastros propios.** No guarda la palabra ni la contraseña, y le pide al teclado que no aprenda lo que escribes.
- **Portapapeles.** Lo copiado se marca como sensible, así Android 13 y posteriores no lo muestran en pantalla. Sigue en el portapapeles hasta que copies otra cosa o Android lo borre.

| Nivel | Bits de azar | Ejemplo con símbolos y una palabra de 8 letras |
| --- | --- | --- |
| Débil | menos de 50 | 12 caracteres |
| Aceptable | 50 a 69 | 16 caracteres |
| Fuerte | 70 a 89 | 20 caracteres |
| Muy fuerte | 90 o más | 24 caracteres |

Fuzee no pasó por una auditoría de seguridad externa.

## Cómo está hecho

| Parte | Dónde | Qué hace |
| --- | --- | --- |
| Generador | [`src/lib.rs`](src/lib.rs) | Toda la lógica de la contraseña, en Rust |
| Puente | [`src/android.rs`](src/android.rs) | Expone el generador a Android |
| Pantalla | [`android/assets/index.html`](android/assets/index.html) | La interfaz, incluida en la app |
| App | [`MainActivity.java`](android/java/app/fuzee/MainActivity.java) | Muestra la pantalla y copia al portapapeles |
| Actualizador | [`Updater.java`](android/java/app/fuzee/Updater.java) | Busca e instala la última release |

## Compilar

Necesitas Rust, un JDK, `zip` y el SDK de Android con estos paquetes:

```bash
sdkmanager "platforms;android-35" "build-tools;35.0.0" "ndk;27.2.12479018"
```

```bash
rustup target add aarch64-linux-android armv7-linux-androideabi x86_64-linux-android
```

Con `ANDROID_HOME` definido, este comando deja la app en `build/fuzee.apk`:

```bash
./build.sh
```

Las pruebas del generador corren sin Android:

```bash
cargo test
```

`build.sh` firma con una clave de desarrollo. Para firmar con la tuya, define `FUZEE_KEYSTORE` (ruta) y `FUZEE_KEYSTORE_PASS` (contraseña). Nunca subas esa clave al repositorio.

## Publicar una versión

1. Sube `versionCode` y `versionName` en [`AndroidManifest.xml`](android/AndroidManifest.xml), y `version` en `Cargo.toml`.
2. Compila con la clave de firma de siempre. Con otra, Android rechaza la actualización.
3. Crea una release con la etiqueta `v` más el número de versión, por ejemplo `v0.3.0`, y adjunta el APK con el nombre `fuzee.apk`.

La app ignora los borradores y las versiones preliminares.

## Licencia y créditos

El código usa la [licencia MIT](LICENSE).

Las tipografías [Atkinson Hyperlegible Next](https://github.com/googlefonts/atkinson-hyperlegible-next) y [Mono](https://github.com/googlefonts/atkinson-hyperlegible-next-mono), elegidas porque distinguen bien `0` de `O` y `l` de `1`, tienen su propia licencia, la SIL Open Font License ([Next](android/assets/fonts/OFL.txt), [Mono](android/assets/fonts/OFL-Mono.txt)).
