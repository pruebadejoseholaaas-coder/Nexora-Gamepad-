# Nexora Gamepad

Versión de desarrollo: **0.7.0**. No es una versión estable ni una publicación final.

Nexora convierte uno o varios teléfonos Android en un mando táctil compartido para Windows mediante una conexión de red local.

## Funciones implementadas en el código

- Aplicación Android horizontal en español, con interfaz azul, cruceta, dos sticks, botones A/B/X/Y y gatillos superiores.
- Asistente inicial de conexión en español. Windows genera el código temporal de seis cifras; Android solicita la IPv4 y el código.
- Perfiles General, PPSSPP, Acción y Personal, con sensibilidad, zona muerta, diseño y asignación de botones.
- Editor para reasignar botones digitales y guardar los cambios por perfil.
- Conexión UDP local con emparejamiento, confirmación y reconexión.
- Hasta cuatro teléfonos pueden compartir un único mando virtual. Los botones se combinan y los ejes se mezclan según la intensidad.
- Receptor Windows con ventana para iniciar/detener, elegir modo y consultar código e IP.
- **Modo teclado predeterminado y recomendado** para juegos que permiten asignar teclas, como PPSSPP; no necesita controladores virtuales.
- Modo XInput experimental mediante `vgamepad` y un controlador virtual compatible. No es requisito ni se instala ningún controlador. Si falla, Automático muestra un aviso en español y cambia al modo teclado.
- Vibración local en Android. La vibración de retorno desde el juego depende de que XInput y el controlador virtual admitan notificaciones.
- Liberación de controles al desconectar el teléfono, perder la conexión o cerrar el receptor.
- Conexión por Wi-Fi, anclaje USB (RNDIS) y anclaje Bluetooth (PAN).
- Compilación automática del APK y EXE y pruebas automáticas de protocolo y del paquete de Windows.

## Estado de pruebas

### Comprobado automáticamente en GitHub Actions
- El APK Android se compila y Android Lint termina correctamente.
- El EXE de Windows se compila.
- Las pruebas automatizadas del receptor cubren el protocolo, el emparejamiento, hasta cuatro teléfonos simulados, la liberación por inactividad, el teclado y la vibración.
- La prueba de humo del paquete de Windows inicia el receptor empaquetado y simula conexiones UDP y envío de controles.
- Las pruebas nuevas comprueban que, si no se puede crear XInput, el modo Automático activa el teclado y muestra el aviso correspondiente.

### Simulado, no comprobado con dispositivos físicos
- Los teléfonos usados por las pruebas son clientes UDP simulados; no son móviles reales.
- La prueba de humo no demuestra que un juego de Windows reconozca el mando virtual.
- La vibración se prueba a nivel de lógica/protocolo, no con un teléfono y un juego reales.
- La captura visual de referencia se ejecuta en un emulador Android a **1600 × 720 y 320 dpi** (horizontal, equivalente a 800 × 360 dp). La misma sesión comprueba también **1280 × 720** y **1200 × 720**. La inspección de esas imágenes es una prueba de emulador, no de un teléfono real; la cámara frontal, las esquinas y los márgenes del modelo físico deben confirmarse también en el móvil.

### Pendiente de probar en equipos reales
- Inspeccionar las capturas reales del emulador a 1600 × 720, 1280 × 720 y 1200 × 720, y comprobar en un teléfono que los controles caben, se ven y responden sin superponerse.
- Conectar un teléfono y una PC por Wi-Fi.
- Probar USB mediante anclaje RNDIS y Bluetooth mediante anclaje PAN.
- Comprobar botones, cruceta, ambos sticks, gatillos, vibración, reconexión y liberación al desconectar.
- Confirmar en una PC real si el modo XInput experimental puede crear un mando virtual y si algún juego lo reconoce. No se recomienda instalar ViGEmBus, que está retirado.
- Comprobar el modo teclado con PPSSPP en primer plano.

Consulta [TESTING.md](TESTING.md) para seguir la prueba física paso a paso y [windows/README.md](windows/README.md) para la información del receptor.

## XInput y controladores virtuales

**Modo recomendado: Teclado.** Es la opción predeterminada y no necesita instalar controladores. Para PPSSPP, configura sus teclas según [windows/PPSSPP.md](windows/PPSSPP.md).

XInput queda como modo experimental. El backend actual usa `vgamepad`, cuyo camino tradicional depende de ViGEmBus. El proyecto oficial de ViGEmBus está archivado desde el 2 de noviembre de 2023 y su última versión publicada es 1.22.0. Aunque la licencia es BSD-3-Clause y sus versiones 1.17+ declaraban Windows 10/11, es un controlador de núcleo retirado y no lo recomendamos como requisito ni sugerimos instalarlo.

Alternativas investigadas, pero **no integradas ni validadas por Nexora**:
- **HIDMaestro (MIT):** declara Windows 10/11 x64 y Windows 11 ARM64. Requiere .NET 10 y permisos de administrador; en x64 usa UMDF2 con un certificado local propio, y en ARM64 recurre a USB/IP. No es un reemplazo directo de `vgamepad`.
- **VIIPER:** emula dispositivos por USB/IP. La biblioteca integrada `libVIIPER` es GPL-3.0 y en Windows depende de `usbip-win2`, un controlador de núcleo que requiere instalación administrativa. No elimina la necesidad de un componente de sistema.

Por ahora ninguna alternativa ha sido integrada y probada suficientemente para recomendarla como requisito. Nexora no instala controladores automáticamente. Si XInput falla, Automático activa el modo teclado. La prueba de ese cambio es simulada; XInput real sigue pendiente de una PC física.

Fuentes oficiales:
- https://github.com/nefarius/ViGEmBus
- https://github.com/hifihedgehog/HIDMaestro
- https://github.com/Alia5/VIIPER

## Conexiones compatibles

- **Wi-Fi:** PC y teléfono en la misma red local.
- **USB:** anclaje USB de Android, que crea una conexión de red RNDIS.
- **Bluetooth:** anclaje Bluetooth mediante PAN.

USB y Bluetooth PAN transportan paquetes de red. Nexora **no** implementa USB HID, Bluetooth HID ni Bluetooth RFCOMM.

## Seguridad y privacidad

No necesita cuenta, anuncios ni servicios en la nube. El código de seis cifras es temporal y los intentos incorrectos se limitan por IP. El protocolo UDP no cifra el tráfico: usa una red privada y de confianza, no compartas el código y no expongas el puerto UDP 26760 a Internet. Permite el acceso del Firewall solo en redes privadas.

## Estado del proyecto

**En desarrollo.** La compilación y las pruebas automatizadas no sustituyen las pruebas físicas. No se ha publicado una versión estable.

## Licencia

GPL-3.0-or-later. Consulta [LICENSE](LICENSE).
