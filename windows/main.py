import os
import json
import math
import secrets
import socket
import subprocess
import sys
import threading
import time

PORT = 26760
HOST = "0.0.0.0"
PACKET_TIMEOUT_SECONDS = 1.0
MAX_PACKET_BYTES = 4096
MAX_CLIENTS = 4

# vgamepad is imported lazily only for the experimental XInput mode.
# Keyboard mode must never depend on a virtual-controller driver or its import.
vg = None
GAMEPAD_AVAILABLE = False

BUTTONS = {
    "A": "XUSB_GAMEPAD_A", "B": "XUSB_GAMEPAD_B",
    "X": "XUSB_GAMEPAD_X", "Y": "XUSB_GAMEPAD_Y",
    "UP": "XUSB_GAMEPAD_DPAD_UP", "DOWN": "XUSB_GAMEPAD_DPAD_DOWN",
    "LEFT": "XUSB_GAMEPAD_DPAD_LEFT", "RIGHT": "XUSB_GAMEPAD_DPAD_RIGHT",
    "LB": "XUSB_GAMEPAD_LEFT_SHOULDER", "RB": "XUSB_GAMEPAD_RIGHT_SHOULDER",
    "BACK": "XUSB_GAMEPAD_BACK", "START": "XUSB_GAMEPAD_START",
    "LS": "XUSB_GAMEPAD_LEFT_THUMB", "RS": "XUSB_GAMEPAD_RIGHT_THUMB",
}

# Teclas pensadas para asignarse manualmente en PPSSPP.
KEYBOARD_BUTTONS = {
    "A": 0x4A, "B": 0x4B, "X": 0x55, "Y": 0x49,
    "UP": 0x26, "DOWN": 0x28, "LEFT": 0x25, "RIGHT": 0x27,
    "LB": 0x51, "RB": 0x45, "BACK": 0x08, "START": 0x0D,
    "LS": 0x43, "RS": 0x56,
}
KEYBOARD_AXES = {
    ("leftX", -1): 0x41, ("leftX", 1): 0x44,
    ("leftY", -1): 0x57, ("leftY", 1): 0x53,
    ("rightX", -1): 0x46, ("rightX", 1): 0x48,
    ("rightY", -1): 0x54, ("rightY", 1): 0x47,
}
KEYBOARD_TRIGGERS = {"leftTrigger": 0x31, "rightTrigger": 0x32}
KEYEVENTF_KEYUP = 0x0002


class PairingAttemptLimiter:
    """Limit incorrect pairing-code attempts per source IP without penalizing valid phones."""
    def __init__(self, max_attempts=5, window_seconds=30.0, max_tracked_ips=1024):
        self.max_attempts = max_attempts
        self.window_seconds = window_seconds
        self.max_tracked_ips = max(1, int(max_tracked_ips))
        self.failures = {}
        self.lock = threading.Lock()

    def allowed(self, ip, now=None):
        now = time.monotonic() if now is None else now
        with self.lock:
            self._prune(now)
            attempts = self.failures.get(ip, [])
            return len(attempts) < self.max_attempts

    def record_failure(self, ip, now=None):
        now = time.monotonic() if now is None else now
        with self.lock:
            self._prune(now)
            if ip not in self.failures and len(self.failures) >= self.max_tracked_ips:
                oldest_ip = min(
                    self.failures,
                    key=lambda address: self.failures[address][-1],
                )
                self.failures.pop(oldest_ip, None)
            attempts = self.failures.setdefault(ip, [])
            attempts.append(now)
            return len(attempts) < self.max_attempts

    def record_success(self, ip):
        with self.lock:
            self.failures.pop(ip, None)

    def _prune(self, now):
        cutoff = now - self.window_seconds
        for ip in list(self.failures):
            recent = [stamp for stamp in self.failures[ip] if stamp > cutoff]
            if recent:
                self.failures[ip] = recent
            else:
                self.failures.pop(ip, None)


def keyboard_keys(buttons, axes):
    """Return the currently-held virtual keys for the optional PPSSPP mode."""
    keys = {KEYBOARD_BUTTONS[name] for name in buttons if name in KEYBOARD_BUTTONS}
    for (axis, direction), key in KEYBOARD_AXES.items():
        value = clamp(axes.get(axis, 0), -1, 1)
        if value * direction > 0.55:
            keys.add(key)
    for axis, key in KEYBOARD_TRIGGERS.items():
        if clamp(axes.get(axis, 0), 0, 1) > 0.5:
            keys.add(key)
    return keys


def apply_keyboard_state(current, previous):
    """Send only key transitions; Windows releases are also sent on disconnect."""
    import ctypes
    for key in previous - current:
        ctypes.windll.user32.keybd_event(key, 0, KEYEVENTF_KEYUP, 0)
    for key in current - previous:
        ctypes.windll.user32.keybd_event(key, 0, 0, 0)


def clamp(value, low, high):
    try:
        number = float(value)
        if not math.isfinite(number):
            return 0.0
        return max(low, min(high, number))
    except (TypeError, ValueError):
        return 0.0

def release_all(pad):
    if pad is None:
        return
    for enum_name in BUTTONS.values():
        try:
            pad.release_button(button=getattr(vg.XUSB_BUTTON, enum_name))
        except Exception:
            pass
    pad.left_joystick(x_value=0, y_value=0)
    pad.right_joystick(x_value=0, y_value=0)
    pad.left_trigger(value=0)
    pad.right_trigger(value=0)
    pad.update()

def parse_input(data):
    """Validate an input message and return normalized button/axis containers."""
    if not isinstance(data, dict) or data.get("version") != 1 or data.get("type") != "input":
        return None
    buttons_data = data.get("buttons", [])
    axes = data.get("axes", {})
    if not isinstance(buttons_data, list) or not isinstance(axes, dict):
        return None
    # Reject unreasonable or unknown fields instead of silently accepting malformed input.
    if len(buttons_data) > 32 or len(axes) > 16:
        return None
    if any(not isinstance(name, str) or name not in BUTTONS for name in buttons_data):
        return None
    allowed_axes = {"leftX", "leftY", "rightX", "rightY", "leftTrigger", "rightTrigger"}
    if any(name not in allowed_axes for name in axes):
        return None
    buttons = set(buttons_data)
    normalized_axes = {}
    for name, value in axes.items():
        if isinstance(value, bool) or not isinstance(value, (int, float)):
            return None
        number = float(value)
        if not math.isfinite(number):
            number = 0.0
        low = 0.0 if "Trigger" in name else -1.0
        normalized_axes[name] = max(low, min(1.0, number))
    return buttons, normalized_axes


def expire_inactive_clients(client_seen, client_states, paired_clients, now, timeout=PACKET_TIMEOUT_SECONDS):
    """Remove stale phones and return their IPs so callers can refresh controls."""
    expired = [ip for ip, seen in client_seen.items() if now - seen > timeout]
    for ip in expired:
        client_seen.pop(ip, None)
        client_states.pop(ip, None)
        paired_clients.discard(ip)
    return expired


def merge_client_states(client_states):
    if not client_states:
        return set(), {}
    buttons = set().union(*(state[0] for state in client_states.values()))
    axes = {}
    axis_names = ("leftX", "leftY", "rightX", "rightY", "leftTrigger", "rightTrigger")
    for name in axis_names:
        values = [clamp(state[1].get(name, 0), -1 if "Trigger" not in name else 0, 1)
                  for state in client_states.values()]
        axes[name] = max(values, key=abs) if "Trigger" not in name else max(values, default=0)
    return buttons, axes


def apply_controls(pad, keyboard_mode, buttons, axes, previous, previous_keyboard):
    if pad is not None:
        for name, enum_name in BUTTONS.items():
            button = getattr(vg.XUSB_BUTTON, enum_name)
            if name in buttons and name not in previous:
                pad.press_button(button=button)
            elif name not in buttons and name in previous:
                pad.release_button(button=button)
        pad.left_joystick(x_value=int(clamp(axes.get("leftX",0),-1,1)*32767), y_value=int(-clamp(axes.get("leftY",0),-1,1)*32767))
        pad.right_joystick(x_value=int(clamp(axes.get("rightX",0),-1,1)*32767), y_value=int(-clamp(axes.get("rightY",0),-1,1)*32767))
        pad.left_trigger(value=int(clamp(axes.get("leftTrigger",0),0,1)*255))
        pad.right_trigger(value=int(clamp(axes.get("rightTrigger",0),0,1)*255))
        pad.update()
    elif keyboard_mode:
        current_keyboard = keyboard_keys(buttons, axes)
        apply_keyboard_state(current_keyboard, previous_keyboard)
        return current_keyboard
    return previous_keyboard


def show_network_addresses():
    """Show IPv4 addresses reported by Windows so the phone can target this PC."""
    try:
        result = subprocess.run(
            ["ipconfig"], capture_output=True, text=True, errors="replace",
            timeout=5, check=False
        )
        lines = result.stdout.splitlines()
        matches = []
        for index, line in enumerate(lines):
            if "IPv4" in line or "IPv4" in line.upper():
                adapter = ""
                for previous_line in reversed(lines[:index]):
                    candidate = previous_line.strip()
                    if candidate.endswith(":"):
                        adapter = candidate
                        break
                matches.append((adapter, line.strip()))
        if matches:
            print("\nDirecciones IPv4 detectadas en Windows:")
            for adapter, address_line in matches:
                if adapter:
                    print(" ", adapter)
                print("   ", address_line)
            print("Usa la IPv4 del adaptador por el que está conectado el teléfono.")
        else:
            print("\nNo se detectaron IPv4 automáticamente. Ejecuta ipconfig en Windows.")
    except (OSError, subprocess.SubprocessError):
        print("\nNo se pudo consultar ipconfig. Ejecuta ipconfig en Windows.")


def send_json(sock, address, payload):
    try:
        sock.sendto(json.dumps(payload, separators=(",", ":")).encode("utf-8"), address)
    except OSError:
        pass


def forward_rumble(sock, client_addresses, clients_lock, message):
    """Forward one game rumble event to a snapshot of all paired UDP endpoints."""
    with clients_lock:
        destinations = list(client_addresses.values())
    for destination in destinations:
        send_json(sock, destination, message)
    return len(destinations)


def build_rumble_message(pairing_code, large_motor, small_motor, duration_ms=120):
    """Convert XInput motor values into a bounded Android haptics message."""
    large = clamp(large_motor, 0, 255)
    small = clamp(small_motor, 0, 255)
    strength = max(large, small) / 255.0
    duration = int(clamp(duration_ms, 0, 500)) if strength > 0 else 0
    return {
        "type": "rumble",
        "version": 1,
        "code": pairing_code,
        "strength": strength,
        "durationMs": duration,
    }


def requested_mode_from_args(arguments):
    """Return a validated launcher mode, or None for legacy interactive startup."""
    if len(arguments) >= 3 and arguments[1] == "--mode" and arguments[2] in ("auto", "keyboard", "diagnostic"):
        return arguments[2]
    return None


def select_input_backend(requested_mode, gamepad_available=None, gamepad_factory=None):
    """Choose XInput, keyboard fallback, or diagnostic mode and explain failures."""
    global vg, GAMEPAD_AVAILABLE
    available = bool(gamepad_available) if gamepad_available is not None else False
    factory = gamepad_factory
    if requested_mode == "auto" and gamepad_available is None and factory is None and os.environ.get("NEXORA_DISABLE_VGAMEPAD") != "1":
        try:
            import vgamepad as loaded_vgamepad
            vg = loaded_vgamepad
            GAMEPAD_AVAILABLE = True
            available = True
            factory = vg.VX360Gamepad
        except Exception:
            vg = None
            GAMEPAD_AVAILABLE = False
            available = False

    if requested_mode == "keyboard":
        return None, True, ["Modo teclado seleccionado desde la interfaz."]
    if requested_mode == "diagnostic":
        return None, False, ["Modo diagnóstico seleccionado desde la interfaz."]

    if not available or factory is None:
        return None, True, [
            "No está disponible la biblioteca necesaria para crear el mando XInput.",
            "Se activará automáticamente el modo teclado para que puedas seguir usando Nexora.",
            "Para PPSSPP, deja el juego en primer plano y configura las teclas de windows/PPSSPP.md.",
        ]

    try:
        return factory(), False, ["Mando virtual XInput preparado."]
    except Exception as exc:
        return None, True, [
            "No se pudo crear el mando virtual XInput.",
            "Puede faltar un controlador virtual compatible o no estar funcionando.",
            "ViGEmBus está retirado y archivado. Nexora no recomienda instalarlo ni lo instala automáticamente.",
            "No necesitas instalar un controlador para usar el modo teclado.",
            "Detalle técnico: " + str(exc),
            "El modo teclado queda ACTIVADO automáticamente.",
            "Para PPSSPP, deja el juego en primer plano y configura las teclas de windows/PPSSPP.md.",
        ]


def main():
    requested_mode = requested_mode_from_args(sys.argv)
    shutdown_event = threading.Event()
    if requested_mode is not None:
        def watch_shutdown_stdin():
            try:
                for line in sys.stdin:
                    if line.strip().lower() in ("quit", "exit", "stop"):
                        shutdown_event.set()
                        return
            finally:
                shutdown_event.set()
        threading.Thread(target=watch_shutdown_stdin, name="Nexora-Shutdown", daemon=True).start()

    # Bind the UDP socket before optional controller initialization. The pairing
    # code is not created or announced until this succeeds.
    sock = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    sock.settimeout(PACKET_TIMEOUT_SECONDS)
    try:
        sock.bind((HOST, PORT))
    except OSError as exc:
        sock.close()
        if getattr(exc, "winerror", None) == 10048 or getattr(exc, "errno", None) == 98:
            print("ERROR: el puerto UDP 26760 ya está ocupado. Cierra otra instancia de Nexora u otra aplicación que lo use.", flush=True)
        elif getattr(exc, "winerror", None) in (10013, 10013):
            print("ERROR: Windows bloqueó la apertura del puerto UDP 26760. Revisa el Firewall y permite Nexora en redes privadas.", flush=True)
        else:
            print("ERROR: no se pudo abrir el puerto UDP 26760: " + str(exc), flush=True)
        return 2

    pad, keyboard_mode, backend_messages = select_input_backend(requested_mode)
    for message in backend_messages:
        print(message, flush=True)
    if pad is None and not keyboard_mode:
        print("Modo diagnóstico: no se enviarán controles al PC.", flush=True)
    elif keyboard_mode:
        print("Modo teclado activo. Usa PPSSPP en primer plano y configura sus teclas según windows/PPSSPP.md.", flush=True)

    pairing_code = f"{secrets.randbelow(1000000):06d}"
    paired_clients = set()
    pairing_limiter = PairingAttemptLimiter()
    client_states = {}
    client_seen = {}
    client_addresses = {}
    clients_lock = threading.Lock()

    rumble_callback = None
    if pad is not None and hasattr(pad, "register_notification"):
        def on_game_rumble(client, target, large_motor, small_motor, led_number, user_data):
            message = build_rumble_message(pairing_code, large_motor, small_motor)
            # Forward zero-strength events so Android can cancel haptics immediately.
            forward_rumble(sock, client_addresses, clients_lock, message)

        try:
            pad.register_notification(callback_function=on_game_rumble)
            rumble_callback = on_game_rumble
            print("Vibración de juegos habilitada para teléfonos emparejados.")
        except Exception as exc:
            print("La retroalimentación de vibración no está disponible:", exc)

    print("Nexora Gamepad escucha en UDP", PORT, flush=True)
    print("Código de emparejamiento (introdúcelo en Android):", pairing_code, flush=True)
    print("Hasta cuatro teléfonos pueden usar el mismo código y quedar emparejados hasta reiniciar el receptor.")
    show_network_addresses()
    print("Introduce en Android la IPv4 del adaptador que comparte red con el teléfono.")
    print("Permite el acceso solo en redes privadas si Firewall lo solicita.")
    print("No expongas este puerto a Internet. Ctrl+C para salir.")

    previous = set()
    previous_keyboard = set()
    last_notice = 0.0
    try:
        while not shutdown_event.is_set():
            try:
                raw, address = sock.recvfrom(MAX_PACKET_BYTES)
                # recvfrom truncates oversized UDP datagrams; never parse a truncated JSON packet.
                if len(raw) >= MAX_PACKET_BYTES:
                    continue
            except socket.timeout:
                now = time.monotonic()
                expired = expire_inactive_clients(client_seen, client_states, paired_clients, now)
                if expired:
                    with clients_lock:
                        for client_id in expired:
                            client_addresses.pop(client_id, None)
                for client_id in expired:
                    print("\nTeléfono desconectado:", client_id[0])
                if expired:
                    buttons, axes = merge_client_states(client_states)
                    previous_keyboard = apply_controls(pad, keyboard_mode, buttons, axes, previous, previous_keyboard)
                    previous = buttons
                    if not client_states:
                        release_all(pad)
                        if previous_keyboard:
                            apply_keyboard_state(set(), previous_keyboard)
                            previous_keyboard.clear()
                        previous.clear()
                        print("\nTodos los teléfonos desconectados: controles liberados.")
                continue
            try:
                data = json.loads(raw.decode("utf-8"))
            except (UnicodeDecodeError, json.JSONDecodeError):
                continue
            if not isinstance(data, dict) or data.get("version") != 1:
                continue
            now = time.monotonic()
            expired = expire_inactive_clients(client_seen, client_states, paired_clients, now)
            if expired:
                with clients_lock:
                    for client_id in expired:
                        client_addresses.pop(client_id, None)
            for client_id in expired:
                print("\nTeléfono desconectado:", client_id[0])
            if expired:
                buttons, axes = merge_client_states(client_states)
                previous_keyboard = apply_controls(pad, keyboard_mode, buttons, axes, previous, previous_keyboard)
                previous = buttons
                if not client_states:
                    release_all(pad)
                    if previous_keyboard:
                        apply_keyboard_state(set(), previous_keyboard)
                        previous_keyboard.clear()
                    previous.clear()
                    print("\nTodos los teléfonos desconectados: controles liberados.")
            if data.get("type") == "hello":
                source_ip = address[0]
                if not pairing_limiter.allowed(source_ip, now):
                    continue
                if data.get("code") != pairing_code:
                    pairing_limiter.record_failure(source_ip, now)
                    continue
                pairing_limiter.record_success(source_ip)
                client_id = address
                if client_id not in paired_clients:
                    if len(paired_clients) >= MAX_CLIENTS:
                        send_json(sock, address, {"type": "busy", "version": 1, "message": "Máximo de teléfonos conectados alcanzado"})
                        continue
                    paired_clients.add(client_id)
                    client_states[client_id] = (set(), {}, time.monotonic())
                    print("\nTeléfono emparejado:", address[0], "|", len(paired_clients), "de", MAX_CLIENTS)
                client_seen[client_id] = time.monotonic()
                with clients_lock:
                    client_addresses[client_id] = address
                send_json(sock, address, {"type": "hello_ack", "version": 1, "name": "Nexora Gamepad"})
                continue
            client_id = address
            if client_id not in paired_clients or data.get("code") != pairing_code:
                continue
            parsed = parse_input(data)
            if parsed is None:
                continue
            buttons, axes = parsed
            now = time.monotonic()
            client_states[client_id] = (buttons, axes, now)
            client_seen[client_id] = now
            with clients_lock:
                client_addresses[client_id] = address
            merged_buttons, merged_axes = merge_client_states(client_states)
            previous_keyboard = apply_controls(pad, keyboard_mode, merged_buttons, merged_axes, previous, previous_keyboard)
            previous = merged_buttons
            send_json(sock, address, {"type": "input_ack", "version": 1})
            now = time.monotonic()
            if now-last_notice > 2:
                print("Controles recibidos | teléfonos conectados:", len(paired_clients), "|", "XInput activo" if pad is not None else ("teclado PPSSPP activo" if keyboard_mode else "modo diagnóstico"))
                last_notice = now
    except KeyboardInterrupt:
        print("\nCerrando Nexora Gamepad...")
    finally:
        if rumble_callback is not None:
            try:
                pad.unregister_notification()
            except Exception:
                pass
        with clients_lock:
            client_addresses.clear()
        release_all(pad)
        if previous_keyboard:
            apply_keyboard_state(set(), previous_keyboard)
        sock.close()

if __name__ == "__main__":
    try:
        exit_code = main()
        if isinstance(exit_code, int):
            raise SystemExit(exit_code)
    except Exception as exc:
        print("ERROR FATAL al iniciar Nexora: " + repr(exc), flush=True)
        raise
