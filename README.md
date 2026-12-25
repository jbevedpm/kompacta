# Kompacta

Cámara digital del 2004 para Android. Las fotos y los videos salen con el look de esa época, y toda
la pantalla es la parte de atrás de una cámara: pantallita de baja resolución, botones y menú
pixelado. No tiene publicidad, no usa internet y no pide cuenta: todo queda en tu teléfono.

<img src="docs/camaras.jpg" alt="Las tres cámaras: compacta, celular con tapita y webcam">

- Tres cámaras, cada una con su carcasa y su forma de sacar fotos
- Fotos y video a 24 cuadros por segundo, con sonido
- Fecha naranja en la esquina, la de hoy o en 2004
- Flash que quema las caras, zoom, disparador automático y selfie
- También le pone el look a fotos que ya tenés en el teléfono
- Decorador como el de los fotologs: marcos, brillos, stickers y letras con glitter

La misma foto en la compacta, la tapita y la webcam:

<img src="docs/fotos.jpg" width="820" alt="Un gato fotografiado con las tres cámaras">

Necesita Android 9 o posterior.

## Instalar

1. Desde el teléfono, **[descargá Kompacta 0.3](https://github.com/jbevedpm/kompacta/raw/main/descargas/Kompacta.apk)**.
2. Abrilo. La primera vez, Android te pide permitir que el navegador (o la app de archivos)
   instale aplicaciones. Aceptá y volvé atrás.
3. Tocá **Instalar**.

Descargala solo desde esta página. Cuando termines, conviene volver a quitarle ese permiso al
navegador, desde los ajustes de Android.

Para actualizar, instalá la versión nueva encima. No se pierde nada.

### Si el teléfono no te deja instalarla

Es normal: Android desconfía de las apps que no vienen de una tienda. Según el teléfono, puede
frenarla una de estas dos protecciones. **Apagala solo para instalar Kompacta y volvé a prenderla
apenas termines.** La app sigue funcionando igual.

**Samsung: Bloqueador automático.** Viene activado en los modelos más nuevos y no deja instalar
apps de afuera de las tiendas.

1. Entrá a **Ajustes > Seguridad y privacidad > Bloqueador automático** y apagalo.
2. Instalá Kompacta.
3. Volvé al mismo lugar y **prendelo de nuevo**.

Más información en [la página de Samsung](https://www.samsung.com/latin/support/mobile-devices/protege-tu-dispositivo-galaxy-con-la-nueva-funcion-de-bloqueo-automatico/).

**Google Play Protect.** Puede avisarte que no conoce la app u ofrecerte analizarla. Dejá que la
analice. Si aun así no te deja seguir:

1. Abrí **Play Store**, tocá tu foto de perfil y entrá a **Play Protect > Configuración**.
2. Apagá **Analizar las apps con Play Protect**. Si te ofrece pausarlo en lugar de apagarlo,
   elegí pausarlo.
3. Instalá Kompacta.
4. Volvé al mismo lugar y **prendelo de nuevo**.

Más información en [la ayuda de Google](https://support.google.com/googleplay/answer/2812853?hl=es-419).

Los nombres de los menús pueden cambiar un poco según el teléfono.

## Cómo se usa

- **MODELO**, debajo de la pantallita, cambia de cámara. Está en el mismo lugar en las tres.
- **El parlante** silencia todo. De fábrica solo suena la foto; los demás sonidos se prenden en
  **Menú > Sonidos**.
- **W y T** son el zoom. Las teclas de volumen también sacan la foto.
- **Video:** en la compacta es la llavecita al lado del disparador, en la tapita la tecla 0 y en la
  webcam el botón "Modo video". La primera vez pide permiso para usar el micrófono; si no se lo
  das, graba sin sonido.
- **Ver** (o **Fotos**) muestra lo que sacaste. Desde ahí se envía, se borra o se decora.

Las fotos quedan en la galería, en el álbum **Kompacta**.

## Decorar

<img src="docs/flog.png" width="260" alt="Una foto decorada con marco de corazones, brillos y letras con glitter">

Mirando una foto, tocá **Decorar**. Se puede guardar como foto, como GIF animado o como video
vertical para historias.

## Compilar

Hace falta JDK 17, Gradle 8.9 o posterior y el SDK 35 de Android. Abrí la carpeta en Android
Studio, o ejecutá:

```
gradle assembleDebug
```

Está escrita en Kotlin y dibujada a mano sobre Canvas. La única biblioteca es CameraX. El código está
en `app/src/main/java/app/camara2004`:

| Archivo | Qué hace |
| --- | --- |
| `Look.kt`, `Develop.kt` | El revelado: flash, ruido, color, nitidez de más, JPEG y fecha |
| `Cam.kt` | Cámara del teléfono |
| `Recorder.kt`, `Player.kt` | Grabar y reproducir video |
| `Machine.kt` | Pantallas y botones |
| `Lcd.kt`, `Body.kt`, `CamView.kt` | La pantallita y las tres carcasas |
| `Store.kt` | Guardar en la galería |
| `Flog.kt`, `PixelArt.kt`, `EditorActivity.kt` | El decorador |
| `Gif.kt`, `Mp4.kt` | Exportar animado |

`gradle testDebugUnitTest` recorre la app y deja un dibujo de cada pantalla en `app/build/pantallas`.
Con la variable `CAMARA_FOTO` se elige la foto de prueba.

## Créditos

- Letra [Silkscreen](https://fonts.google.com/specimen/Silkscreen), de Jason Kottke (licencia OFL).
- Las fotos del gato y del café de esta página son de la colección de ejemplo de
  [scikit-image](https://scikit-image.org/) (dominio público, CC0).

Las cámaras son inventadas. No imitan ni representan a ninguna marca.
