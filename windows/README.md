# Receptor de Nexora Gamepad para Windows

## Qué hace
El receptor recibe por UDP los controles enviados por los teléfonos Android, combina hasta cuatro teléfonos y los presenta como un único mando compartido. Escucha en el puerto **26760**.

## Primera ejecución
1. Descarga `NexoraGamepad.exe` desde los artefactos de GitHub Actions o desde una versión publicada.
2. Ejecuta el archivo en Windows. La aplicación abre una ventana para iniciar y detener el receptor, elegir el modo de entrada y consultar el código de emparejamiento.
3. Deja seleccionado **Teclado**, que viene por defecto y es la opción recomendada. **Automático** es experimental para intentar XInput; **Diagnóstico** solo comprueba la conexión.
4. Si Windows Firewall pregunta, permite el acceso únicamente en redes privadas y de confianza.
5. Cuando el receptor esté iniciado, mostrará un código temporal de seis dígitos y las direcciones IPv4 disponibles.
6. En Android, introduce la IPv4 del adaptador de red que comparte conexión con el teléfono y el código mostrado en Windows.
7. Pulsa **Detener** en Nexora cuando termines.

## Modos de control
- **Teclado (predeterminado y recomendado):** no necesita controladores virtuales. Consulta [PPSSPP.md](PPSSPP.md) para configurar las teclas.
- **XInput automático (experimental):** usa `vgamepad` para intentar crear un mando Xbox 360 virtual. Si falla, Nexora muestra un aviso y activa el teclado. No instala controladores ni solicita permisos de administrador.
- **Diagnóstico:** recibe paquetes, pero no envía controles a un juego.

### Estado de los controladores virtuales investigados

| Opción | Compatibilidad publicada | Riesgos, licencia y decisión |
|---|---|---|
| ViGEmBus | Windows 10/11 en versiones 1.17+; x86, x64 y ARM64 | BSD-3-Clause. Controlador de núcleo retirado; repositorio archivado el 2-11-2023. No se recomienda ni es requisito. |
| HIDMaestro | Windows 10/11 x64 y Windows 11 ARM64 | MIT, .NET 10 y administrador. Usa UMDF2 con certificado local propio en x64; USB/IP en ARM64. No está integrado ni validado por Nexora. |
| VIIPER | Windows mediante USB/IP y usbip-win2 | `libVIIPER` GPL-3.0; el servidor y clientes tienen licencias separadas. Requiere controlador USB/IP de núcleo e instalación administrativa. No está integrado ni validado por Nexora. |

La recomendación para esta versión es **usar Teclado**. No instales ViGEmBus ni otro controlador para poder probar Nexora. HIDMaestro y VIIPER son opciones investigadas, no sustitutos comprobados de `vgamepad`.

Fuentes oficiales:
- https://github.com/nefarius/ViGEmBus
- https://github.com/hifihedgehog/HIDMaestro
- https://github.com/Alia5/VIIPER

## Conexión
- **Wi-Fi:** PC y teléfonos en la misma red local.
- **USB:** activa Anclaje USB en Android y usa en Windows la IPv4 del adaptador Ethernet/RNDIS.
- **Bluetooth:** activa Anclaje Bluetooth/PAN y usa la IPv4 del adaptador de red Bluetooth.

USB y Bluetooth PAN transportan tráfico de red; Nexora todavía no implementa USB HID ni Bluetooth HID/RFCOMM nativo.

## Seguridad
El código temporal dificulta conexiones casuales, los intentos incorrectos se limitan por IP y el receptor acota la memoria usada para registrar direcciones que fallan el emparejamiento. También valida y normaliza los ejes recibidos y descarta estructuras de entrada fuera de los límites. El protocolo UDP no cifra el tráfico. No compartas el código, no abras el puerto 26760 hacia Internet y evita redes públicas. Cierra el receptor al terminar.
