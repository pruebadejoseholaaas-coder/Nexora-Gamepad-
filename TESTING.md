# Guía sencilla para probar Nexora Gamepad

Esta es una prueba inicial. Haz primero la conexión por Wi-Fi. No hace falta instalar Python ni escribir comandos.

## 1. Descargar el APK y el programa de Windows

1. Abre el repositorio de Nexora en GitHub.
2. Entra en **Actions**.
3. Abre la ejecución más reciente que tenga resultado verde y que incluya los cambios que quieres probar.
4. Baja hasta **Artifacts**.
5. Descarga:
   - **Nexora-Gamepad-Android**: contiene la aplicación para el teléfono.
   - **Nexora-Gamepad-Windows**: contiene el programa para la PC.
6. Abre cada ZIP y extrae su contenido en una carpeta fácil de encontrar.

Si una ejecución no está verde, no uses sus archivos como si fueran una versión comprobada. Nexora sigue en desarrollo.

## 2. Instalar la aplicación en el teléfono

1. Pasa el archivo APK al teléfono o descárgalo directamente desde allí.
2. Toca el archivo APK para instalarlo.
3. Android puede pedir permiso para instalar esa aplicación. Si no sabes si debes permitirlo, consulta a una persona adulta de confianza.
4. Abre **Nexora Gamepad**.
5. Coloca el teléfono en horizontal. Debe aparecer el mando y el asistente para conectarlo.

Todavía no damos por comprobado que todos los controles quepan en cada modelo de teléfono. En tu pantalla de 1200 × 720 habrá que revisar que no falte ninguna parte.

## 3. Abrir Nexora en Windows

1. En la PC, abre la carpeta donde extrajiste el ZIP de Windows.
2. Ejecuta **NexoraGamepad.exe**.
3. En la ventana, elige **Teclado (recomendado para PPSSPP)** para la primera prueba.
4. Pulsa **Iniciar conexión**.
5. Si Windows pregunta por el Firewall, permite el acceso solo en redes privadas y de confianza.
6. Espera a que aparezcan un código de seis cifras y varias direcciones IP.
7. Deja la ventana abierta.

El código lo genera Windows. No lo genera el teléfono.

## 4. Conectar por Wi-Fi

1. Conecta el teléfono y la PC a la misma red Wi-Fi.
2. En la ventana de Windows, busca las direcciones IPv4.
3. Usa la dirección del adaptador Wi-Fi de la PC que comparte la red con el teléfono. No uses una dirección que diga que pertenece a otro adaptador que no estás utilizando.
4. En el teléfono, selecciona **WI-FI**.
5. Escribe la IPv4 de Windows.
6. Escribe el código de seis cifras que aparece en la PC.
7. Pulsa **CONECTAR**.
8. Espera a que el teléfono muestre **CONECTADO**. En Windows debe aparecer un mensaje indicando que el teléfono se emparejó.

No compartas el código ni una captura donde aparezca.

## 5. Probar los controles

Para probar el modo teclado, abre PPSSPP en Windows y déjalo en primer plano. En PPSSPP configura las teclas indicadas en [windows/PPSSPP.md](windows/PPSSPP.md).

Prueba uno por uno:

1. Pulsa A, B, X e Y. Cada pulsación debe llegar al juego como la tecla asignada.
2. Prueba arriba, abajo, izquierda y derecha en la cruceta.
3. Mueve el stick izquierdo en todas las direcciones y luego el derecho.
4. Prueba los gatillos y los botones superiores.
5. Prueba Start y Select.
6. Si activaste la vibración local, revisa si el teléfono vibra cuando la función de la app lo solicita.

En modo teclado, los sticks y gatillos se convierten en teclas según la tabla de PPSSPP. La vibración de retorno desde un juego requiere XInput y no funciona en modo teclado.

**Qué debe pasar si todo va bien:** el teléfono permanece en estado CONECTADO, Windows indica que recibe controles y PPSSPP responde a las teclas asignadas. Al soltar un botón, la tecla debe dejar de estar pulsada.

## 6. Probar desconexión

1. En el teléfono, pulsa **DESCONECTAR**.
2. Comprueba que Windows deja de recibir controles de ese teléfono.
3. Vuelve a conectarlo con la misma IP y el código actual, mientras el receptor siga abierto.
4. Al terminar, pulsa **Detener conexión** en Windows.

Al desconectar, Nexora debe liberar las teclas y controles que estaban pulsados.

## 7. Si algo falla

- **No aparece el código:** comprueba que pulsaste Iniciar conexión y que el estado de Windows no indique un error. Detén y vuelve a iniciar el receptor.
- **El teléfono dice que no puede conectar:** revisa que ambos estén en la misma Wi-Fi, que la IP sea la del adaptador correcto y que el código sea el actual.
- **Windows pregunta por Firewall:** permite Nexora solo en una red privada y de confianza.
- **El teléfono conecta, pero el juego no responde:** asegúrate de que PPSSPP esté en primer plano y que sus teclas estén configuradas como indica la guía.
- **Los controles se quedan pulsados:** desconecta el teléfono y detén el receptor. Si vuelve a ocurrir, anota qué botón estabas usando y el mensaje que aparece.
- **El mando no aparece en un juego que necesita XInput:** prueba primero el modo teclado. El modo Automático necesita un controlador virtual compatible. Si no lo encuentra, Nexora muestra un aviso y activa el teclado automáticamente.

## 8. Sobre XInput y ViGEmBus

Nexora utiliza la biblioteca `vgamepad` para intentar crear un mando Xbox 360 virtual. Para ello necesita que Windows tenga un controlador virtual compatible.

ViGEmBus fue retirado y su repositorio oficial está archivado desde 2023. Nexora no lo instala por su cuenta. No instales controladores antiguos sin revisar sus riesgos y pedir ayuda a una persona adulta de confianza. Si el controlador falta o no funciona, el modo Automático debe mostrar un aviso y seguir en modo teclado. La detección del fallo se prueba automáticamente con un error simulado; aún falta comprobar el funcionamiento real de XInput en una PC física.

Información del proyecto original: https://github.com/nefarius/ViGEmBus/releases

## 9. Pruebas USB y Bluetooth (después de Wi-Fi)

Estas opciones no son USB HID ni Bluetooth HID. Son conexiones de red compartida.

### USB

1. Conecta el teléfono a la PC con un cable que permita datos.
2. Activa **Anclaje USB** en los ajustes del teléfono.
3. En Windows, busca la IPv4 del adaptador de red que aparece al activar el anclaje (RNDIS).
4. En Nexora Android, selecciona **USB** y escribe esa IP y el código.
5. Pulsa **CONECTAR**.

### Bluetooth

1. Empareja el teléfono y la PC desde los ajustes Bluetooth.
2. Activa **Anclaje Bluetooth** en Android y conecta Windows a la red compartida Bluetooth (PAN).
3. Busca la IPv4 del adaptador Bluetooth en Windows.
4. En Nexora Android, selecciona **BLUETOOTH** y escribe esa IP y el código.
5. Pulsa **CONECTAR**.

La disponibilidad de estos tipos de anclaje depende del teléfono, Windows y sus adaptadores. Si no aparecen, deja esa prueba pendiente y continúa usando Wi-Fi.

## 10. Qué falta comprobar físicamente

- Que la interfaz completa se vea en el teléfono sin botones cortados ni superpuestos.
- Que todos los botones, cruceta, sticks y gatillos respondan bien en el teléfono real.
- Que la conexión Wi-Fi funcione de manera estable.
- Que USB RNDIS y Bluetooth PAN funcionen en los equipos disponibles.
- Que la vibración del teléfono y la vibración de retorno funcionen con un juego real.
- Que XInput se cree y sea reconocido por Windows y por el juego cuando haya un controlador virtual compatible.

Las pruebas automáticas y simuladas no sustituyen estas comprobaciones.
