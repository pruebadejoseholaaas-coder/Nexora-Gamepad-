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
- Modo teclado para juegos que permiten asignar teclas, como PPSSPP.
- Modo XInput opcional mediante `vgamepad` y un controlador virtual compatible. Si no puede crear el mando, el modo Automático ahora muestra un aviso en español y cambia al modo teclado.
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
- La interfaz Android aún necesita una captura válida del emulador a 1200 × 720. El intento anterior falló porque el emulador de la máquina Linux no pudo arrancar; por eso no se afirma que el diseño esté visualmente validado.

### Pendiente de probar en equipos reales
- Instalar el APK en un teléfono y comprobar que todos los controles caben, se ven y responden sin superponerse.
- Conectar un teléfono y una PC por Wi-Fi.
- Probar USB mediante anclaje RNDIS y Bluetooth mediante anclaje PAN.
- Comprobar botones, cruceta, ambos sticks, gatillos, vibración, reconexión y liberación al desconectar.
- Confirmar que XInput aparece en Windows y que los juegos lo reconocen cuando hay un controlador virtual compatible.
- Comprobar el modo teclado con PPSSPP en primer plano.

Consulta [TESTING.md](TESTING.md) para seguir la prueba física paso a paso y [windows/README.md](windows/README.md) para la información del receptor.

## XInput y controladores virtuales

El backend actual usa `vgamepad` y necesita un controlador virtual que cree un mando Xbox 360 compatible con XInput. ViGEmBus fue retirado y su repositorio oficial está archivado desde noviembre de 2023; no recibe actualizaciones. Nexora no instala controladores ni realiza cambios de sistema por su cuenta. Si falta el controlador o no se puede crear el mando, Automático activa el modo teclado y muestra instrucciones. La detección se ha probado mediante pruebas automatizadas de error simulado; todavía falta validar XInput en una PC real.

Información histórica oficial de ViGEmBus: https://github.com/nefarius/ViGEmBus/releases. Al ser un controlador de sistema retirado, no recomendamos instalarlo sin revisar primero su estado y pedir ayuda a una persona adulta de confianza. No descargues controladores de páginas de terceros.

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
