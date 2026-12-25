# TV Remote

[← Volver al README](../README.md)

Requiere un celular con **Android 8.0+**. [Descargar el APK](https://github.com/DavidCevallos15/david-launcher-tv/releases/latest/download/tv-remote.apk) e instalarlo en el celular, no en el televisor.

> **¿Usas iPhone / iPad, o prefieres no instalar nada en Android?** No hace falta instalar nada de la App Store ni pagar nada: en el inicio del TV pulsa **Conectar celular** (fila *Sistema*), escanea el QR con la cámara de tu teléfono y guárdalo como app: en iPhone (Safari), **Compartir → Agregar a pantalla de inicio**; en Android (Chrome), **⋮ → Agregar a pantalla principal**. Tendrás clickpad con repetición continua, teclado (con el dictado de tu teléfono), lanzador de todas tus apps y gestor/subida de fondos.
>
> **Todos los botones, en cualquier app.** Al abrir *Conectar celular*, el launcher pide lo que falte, una sola vez:
> - **Con la depuración por red activada** (*Opciones de desarrollador → Depuración por red*, o *USB* en algunos TV): acepta “¿Permitir depuración?” y marca *Permitir siempre*. Todas las teclas llegan a cualquier app (YouTube, Netflix…). Con ese permiso el launcher también enciende su servicio de accesibilidad y lo recupera si una actualización o el sistema lo apagan.
> - **Sin depuración:** elige *Activar en Accesibilidad*. En Android 13+ alcanza para todo; en versiones anteriores las flechas pueden no responder dentro de apps como YouTube. Cambiar de entrada (HDMI) siempre necesita la depuración.
>
> El aviso de depuración solo sale desde esa pantalla, nunca mientras ves algo. Mientras el control esté encendido, su accesibilidad se vuelve a activar sola: para quitarlo usa **Conectar celular → Apagar el control desde el celular**. La autorización de depuración se revoca en *Opciones de desarrollador → Revocar autorizaciones de depuración USB*.
>
> **Copia de tus fondos:** al conectarse, el control guarda en el teléfono una copia de los fondos del TV. Si se borran los datos del launcher, abre *Conectar celular* en el TV, escribe el PIN y toca **Fondos → Restaurar en el TV**. La copia vive en el navegador del teléfono y va ligada a la dirección IP del TV: se pierde si borras los datos del navegador (en iPhone, también al quitar el icono), y no aparece si el TV cambia de IP. Los ajustes, el dock y las secciones no se copian.
>
> **Otro televisor:** el icono de cadena rota desvincula el teléfono. Después escanea el QR del otro TV (que también debe tener David Launcher TV y el control activado) o escribe su dirección. Cada TV tiene su propio icono en la pantalla de inicio, así que puedes tener varios vinculados a la vez.


Control remoto para el celular (Android) en `remote/`. Habla el protocolo oficial **Android TV Remote v2** (el de la app Google TV), y requiere un Android TV / Google TV con Android TV Remote Service compatible. Su funcionamiento depende del firmware; no necesita ADB ni root para el control.

| Función | Cómo |
|---|---|
| Navegación | Clickpad estilo Siri Remote: desliza para moverte, toca el centro para OK, **mantén un borde (o desliza y sostén en el borde) para movimiento continuo**, mantén el centro para OK largo |
| Teclado | Escribe en el celular y se inserta en el TV. Si el TV anuncia su campo por el protocolo IME, entra con tildes, ñ y emojis; si no (algunos TCL), se teclea carácter a carácter sin tildes |
| Escribir por voz | Mantén el **mic azul**, habla (ves la transcripción en vivo) y suelta: se escribe en el campo enfocado del TV. En el panel de teclado, el mic dicta al campo del celular para revisar antes de enviar |
| Asistente del TV | Mantén el chip **Asistente TV**: el audio va directo al Asistente/búsqueda del TV, como el mic del control físico (si el TV lo soporta) |
| Volumen | Botones en pantalla (mantener repite) y **las teclas de volumen del celular** |
| Accesos configurables | YouTube, Netflix, Disney+, Prime Video, Max, Spotify, Entrada, Ajustes y apps personalizadas (toca **＋ Editar** o mantén presionado un chip para reordenar/quitar) |
| Enviar fondo | Botón **Enviar fondo** que sube fotos o videos cortos directo al servidor local del launcher |
| Air Mouse (Beta) | En Android 9+, botón **Mouse (Beta)** para mover el puntero del TV con trackpad o giroscopio vía Bluetooth HID |

**Primera vez:** conecta el celular y el TV a la misma red, abre la app → elige tu TV (se descubre por mDNS) o escribe su IP → ingresa el código de 6 caracteres que aparece en el TV.

**Si no escribe en el TV:** el texto con tildes (IME) depende del teclado y del servicio del TV. El proyecto recomienda **Gboard para Android TV**; varios TCL traen su propio teclado. Cámbialo en el TV (Ajustes → Preferencias del dispositivo → Teclado → Teclado actual → Gboard) o por ADB:

```bash
adb shell ime list -s                      # ver los teclados instalados
adb shell ime set com.google.android.inputmethod.latin/com.android.inputmethod.latin.LatinIME
```

Sin cambiar de teclado, en el panel de teclado toca **Modo** para usar *Teclas* (letra por letra, sin tildes).

**Diagnóstico:** mantén presionado el nombre del TV en la app para ver qué funciones anuncia el TV y cada mensaje enviado/recibido; el botón *Copiar* lo deja listo para compartir.

**Si falla el emparejamiento:** toca el estado en la app para ver el error completo. Si persiste, en el TV: Ajustes → Apps → Apps del sistema → *Android TV Remote Service* → Borrar datos, y empareja de nuevo.

**Emparejamiento y almacenamiento:** TLS mutuo con una identidad RSA-2048 propia del celular, guardada cifrada (AES-256-GCM con llave del AndroidKeyStore) en almacenamiento excluido de backups. El PIN amarra criptográficamente ambos certificados (anti-MITM) y después se fija el certificado del TV (TOFU): si cambia, la app pide emparejar de nuevo.


## Si el TV no aparece

Comprueba que ambos dispositivos están en la misma red, sin aislamiento de clientes o red de invitados. Prueba la IP manual y verifica que Android TV Remote Service esté habilitado en el TV. El descubrimiento usa mDNS. No se garantiza compatibilidad con Fire TV ni con televisores sin este servicio.

El dictado usa el reconocedor de Google cuando está instalado y escribe **en vivo**: el texto aparece en el TV mientras hablas. Por defecto reconoce **español**; mantén presionado el mic del panel de teclado para cambiar entre español e inglés. Puede necesitar Internet.

Si escribes antes de que el TV abra su teclado (por ejemplo, el buscador de Spotify enfocado pero sin teclado en pantalla), el texto queda en espera hasta 30 s: pulsa **OK** sobre el campo del TV y se envía solo. Concede el micrófono cuando la app lo solicite. Los accesos a aplicaciones dependen de que estén instaladas y de las funciones anunciadas por el TV.

[Pruebas del protocolo y desarrollo](DEVELOPMENT.md#pruebas).
