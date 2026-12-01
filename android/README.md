# Nexora Gamepad para Android

Versión de desarrollo: **0.7.0**.

App de mando bloqueada en horizontal. Requiere Android 8.0 o posterior. Resolución visual principal de referencia: **1600 × 720 píxeles a 320 dpi** (800 × 360 dp). También se generan PNG con Robolectric en la JVM a 1280 × 720 y 1200 × 720 (equivalentes a 640 × 360 dp y 600 × 360 dp).

## Diseño horizontal y área segura

La actividad permanece en horizontal y oculta las barras del sistema durante el uso del mando. La interfaz aplica márgenes seguros de los insets del sistema y del recorte de pantalla (`display cutout`) para evitar colocar controles debajo de una cámara frontal o en zonas no visibles. La escala se calcula usando el espacio lógico disponible y la densidad del dispositivo; las capturas automatizadas se generan en la JVM con Robolectric y `GraphicsMode.Mode.NATIVE`, dibujando la vista principal medida y colocada con las dimensiones exactas: 1600 × 720 (800 × 360 dp), 1280 × 720 (640 × 360 dp) y 1200 × 720 (600 × 360 dp), todas a 320 dpi equivalentes. No son capturas de un emulador ni de un teléfono real, y no validan la cámara frontal, las esquinas físicas ni las barras del sistema.

## Conexión por Wi-Fi, USB o Bluetooth

En la pantalla principal puedes elegir el tipo de conexión. El selector guarda tu preferencia y muestra los pasos; los paquetes de control usan el mismo protocolo UDP y Android los envía por la interfaz de red que corresponda a la IP del PC. La app intenta enlazar el socket UDP a la interfaz correspondiente al modo elegido (Wi-Fi, Ethernet/USB o Bluetooth PAN), y debes introducir la IPv4 correcta del adaptador del PC. Algunos Android no exponen la interfaz de anclaje en `ConnectivityManager`; en USB y Bluetooth, Nexora intenta entonces la ruta de red que el propio Android tenga configurada. Si no conecta, comprueba el anclaje, la IPv4 del adaptador del PC y que ambos equipos puedan comunicarse por esa red. USB y Bluetooth usan anclaje de red (RNDIS/PAN): Nexora aún no funciona como dispositivo USB HID ni Bluetooth HID/RFCOMM directo.

### Wi-Fi
1. Conecta el PC y el teléfono a la misma red Wi-Fi.
2. Introduce en Nexora la IPv4 del PC y el código de seis dígitos que muestra el receptor Windows.

### USB
1. Conecta el teléfono al PC con un cable USB que permita datos.
2. En Android, abre Ajustes > Punto de acceso/Compartir Internet y activa **Anclaje USB**.
3. En Windows, abre `ipconfig` y localiza la dirección IPv4 del adaptador de Ethernet/RNDIS creado por el teléfono.
4. Introduce esa IPv4 en Nexora, junto con el código del receptor.

### Bluetooth
1. Empareja el teléfono y el PC desde los ajustes Bluetooth de ambos.
2. En Android, activa **Anclaje Bluetooth** o **Compartir Internet por Bluetooth**.
3. En Windows, conéctate a la red PAN del teléfono si no se conecta automáticamente.
4. En Windows, abre `ipconfig` y localiza la IPv4 del adaptador de red Bluetooth.
5. Introduce esa IPv4 en Nexora y el código del receptor.

Los nombres de los menús pueden variar según la marca y la versión de Android. USB y Bluetooth PAN son conexiones de red; no son modos USB HID ni Bluetooth HID.

## Emparejamiento
El receptor Windows muestra un código temporal de seis dígitos. Introdúcelo en cada teléfono que quieras conectar. Se permiten hasta cuatro teléfonos por sesión y todos comparten el mismo mando del PC; los botones se combinan y los ejes se mezclan usando el valor de mayor magnitud. Los intentos incorrectos se limitan por dirección IP durante una ventana temporal para dificultar pruebas repetidas del código.

## Controles y perfiles
- Botones A/B/X/Y, cruceta, dos sticks, L3/R3, gatillos LT/RT, hombros LB/RB y botones superiores SELECT/START. Los controles táctiles gestionan varios dedos y liberan cada botón o stick al levantar su propio dedo, evitando entradas atascadas.
- Perfiles locales: General, PPSSPP, Acción y Personal.
- Cada perfil guarda su propia sensibilidad, zona muerta, diseño Xbox/Nintendo y asignación personalizada de controles.
- Puedes alternar entre diseño Xbox y Nintendo; cambian las asignaciones predeterminadas.
- El botón **MAPEAR** abre un editor visual para reasignar los 14 controles digitales: A/B/X/Y, cruceta, L1/R1, Select/Start y pulsaciones L3/R3. Puedes repetir una misma señal en varios controles; la configuración se guarda por perfil.
- Los perfiles se seleccionan manualmente; no detectan automáticamente el juego abierto en Windows.
- Vibración local configurable y recepción de vibración de retorno desde Windows: solo acepta mensajes de la IP del PC configurado y el código de sesión, con duración máxima de 500 ms y límite de frecuencia. El envío desde Windows requiere un backend XInput compatible que notifique los eventos de vibración.
- Los ajustes se guardan en el teléfono.

## Asistente de conexión

En el primer uso se abre el asistente para elegir Wi-Fi, USB o Bluetooth e introducir la IPv4 de Windows y el código temporal de seis dígitos. Después de emparejarse correctamente, el asistente no vuelve a aparecer automáticamente; se puede abrir de nuevo con el botón **CONECTAR**. Si no se ha completado el primer emparejamiento, vuelve a aparecer al abrir la aplicación.

## Privacidad
No necesita cuenta, nube ni servidores externos. Los datos de control se envían directamente al PC dentro de la conexión local elegida. El protocolo UDP no cifra los datos; úsalo únicamente en una red de confianza.
