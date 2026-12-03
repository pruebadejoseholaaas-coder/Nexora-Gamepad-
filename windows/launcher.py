"""Nexora Gamepad Windows desktop launcher.

The UI owns the receiver process and displays its pairing code and network log.
No account, cloud service, or telemetry is used.
"""
import json
import os
import queue
import re
import socket
import subprocess
import sys
import threading
import time
import tempfile
import tkinter as tk
from tkinter import ttk


DEFAULT_INPUT_MODE = "keyboard"


def extract_pairing_code(line):
    """Return a six-digit pairing code from a receiver log line, if present."""
    if "emparejamiento" not in line.lower() or "código" not in line.lower():
        return None
    match = re.search(r"(?:^|\D)(\d{6})\s*$", line)
    return match.group(1) if match else None


class NexoraLauncher:
    def __init__(self, root):
        self.root = root
        self.root.title("Nexora Gamepad - Mando para PC")
        self.root.geometry("760x570")
        self.root.minsize(650, 480)
        self.root.configure(bg="#07152e")
        self.events = queue.Queue()
        self.process = None
        self.reader_thread = None
        self.server_ready = False
        self.start_time = None
        self.startup_timeout_seconds = 12
        local_app = os.environ.get("LOCALAPPDATA") or os.path.join(os.path.expanduser("~"), "AppData", "Local")
        self.log_dir = os.path.join(local_app, "NexoraGamepad", "logs")
        os.makedirs(self.log_dir, exist_ok=True)
        self.log_path = os.path.join(self.log_dir, "nexora-launcher.log")
        self.write_diagnostic("=== Nexora Gamepad iniciado ===")

        style = ttk.Style()
        try:
            style.theme_use("clam")
        except tk.TclError:
            pass
        style.configure("TFrame", background="#07152e")
        style.configure("TLabel", background="#07152e", foreground="#e5efff", font=("Segoe UI", 10))
        style.configure("Title.TLabel", font=("Segoe UI", 22, "bold"), foreground="#ffffff")
        style.configure("Muted.TLabel", foreground="#a9c5ec")
        style.configure("TButton", font=("Segoe UI", 10), padding=8)
        style.configure("TRadiobutton", background="#07152e", foreground="#e5efff")
        style.map("TRadiobutton", background=[("active", "#07152e")], foreground=[("active", "#ffffff")])

        outer = ttk.Frame(root, padding=20)
        outer.pack(fill="both", expand=True)
        ttk.Label(outer, text="NEXORA GAMEPAD", style="Title.TLabel").pack(anchor="w")
        ttk.Label(outer, text="Convierte tu teléfono en un mando para jugar en tu PC.", style="Muted.TLabel").pack(anchor="w", pady=(2, 16))

        mode_frame = ttk.LabelFrame(outer, text="Modo de control", padding=10)
        mode_frame.pack(fill="x")
        self.mode = tk.StringVar(value=DEFAULT_INPUT_MODE)
        ttk.Radiobutton(mode_frame, text="Automático (XInput experimental; requiere controlador virtual)", variable=self.mode, value="auto").pack(anchor="w")
        ttk.Radiobutton(mode_frame, text="Teclado (recomendado; no necesita controlador virtual)", variable=self.mode, value="keyboard").pack(anchor="w")
        ttk.Radiobutton(mode_frame, text="Diagnóstico (solo comprobar la conexión)", variable=self.mode, value="diagnostic").pack(anchor="w")

        actions = ttk.Frame(outer)
        actions.pack(fill="x", pady=12)
        self.start_button = ttk.Button(actions, text="Iniciar conexión", command=self.start_receiver)
        self.start_button.pack(side="left")
        self.stop_button = ttk.Button(actions, text="Detener conexión", command=self.stop_receiver, state="disabled")
        self.stop_button.pack(side="left", padx=8)
        self.status = ttk.Label(actions, text="● DESCONECTADO", foreground="#fca5a5")
        self.status.pack(side="right")
        diagnostic_actions = ttk.Frame(outer)
        diagnostic_actions.pack(fill="x", pady=(0, 8))
        ttk.Button(diagnostic_actions, text="Copiar diagnóstico", command=self.copy_diagnostic).pack(side="left")
        ttk.Button(diagnostic_actions, text="Abrir carpeta de registros", command=self.open_log_folder).pack(side="left", padx=8)

        pairing = ttk.Frame(outer)
        pairing.pack(fill="x", pady=(2, 12))
        ttk.Label(pairing, text="CÓDIGO PARA CONECTAR EL TELÉFONO", style="Muted.TLabel").pack(anchor="w")
        self.code = tk.StringVar(value="------")
        code_row = ttk.Frame(pairing)
        code_row.pack(anchor="w")
        ttk.Label(code_row, textvariable=self.code, font=("Consolas", 27, "bold"), foreground="#3b9cff", background="#111827").pack(side="left")
        self.copy_button = ttk.Button(code_row, text="Copiar código", command=self.copy_code, state="disabled")
        self.copy_button.pack(side="left", padx=14)
        ttk.Label(pairing, text="Abre Nexora en Android e introduce este código y la dirección IPv4 de esta PC.", style="Muted.TLabel").pack(anchor="w")

        ttk.Label(outer, text="Estado y direcciones de red").pack(anchor="w")
        log_frame = ttk.Frame(outer)
        log_frame.pack(fill="both", expand=True, pady=(6, 0))
        self.log = tk.Text(log_frame, height=12, bg="#030712", fg="#d1d5db", insertbackground="#ffffff",
                           relief="flat", wrap="word", font=("Consolas", 9), state="disabled")
        scrollbar = ttk.Scrollbar(log_frame, orient="vertical", command=self.log.yview)
        self.log.configure(yscrollcommand=scrollbar.set)
        self.log.pack(side="left", fill="both", expand=True)
        scrollbar.pack(side="right", fill="y")

        ttk.Label(outer, text="Conexión local directa. Sin cuentas, anuncios ni servicios en la nube.", style="Muted.TLabel").pack(anchor="w", pady=(10, 0))
        self.root.protocol("WM_DELETE_WINDOW", self.close)
        self.root.after(100, self.process_events)

    def write_diagnostic(self, line):
        try:
            with open(self.log_path, "a", encoding="utf-8") as handle:
                handle.write(time.strftime("%Y-%m-%d %H:%M:%S ") + str(line) + "\\n")
        except OSError:
            pass

    def copy_diagnostic(self):
        try:
            with open(self.log_path, "r", encoding="utf-8") as handle:
                contents = handle.read()[-50000:]
            self.root.clipboard_clear()
            self.root.clipboard_append(contents)
            self.append_log("Diagnóstico copiado. Puedes pegarlo en el chat.")
        except OSError as exc:
            self.append_log("No se pudo leer el registro: " + str(exc))

    def open_log_folder(self):
        try:
            os.startfile(self.log_dir)
        except OSError as exc:
            self.append_log("No se pudo abrir la carpeta de registros: " + str(exc))

    def append_log(self, line):
        self.write_diagnostic(line)
        self.log.configure(state="normal")
        self.log.insert("end", line + "\n")
        self.log.see("end")
        self.log.configure(state="disabled")
        # Accept the receiver's current and legacy Spanish log formats.
        if "emparejamiento" in line.lower() and "código" in line.lower():
            code = extract_pairing_code(line)
            if code and self.server_ready:
                self.code.set(code)
                self.copy_button.configure(state="normal")
                self.status.configure(text="● CÓDIGO LISTO", foreground="#86efac")
            else:
                self.code.set("ERROR")
                self.copy_button.configure(state="disabled")
                self.status.configure(text="● NO SE PUDO LEER EL CÓDIGO", foreground="#fca5a5")

    def copy_code(self):
        code = self.code.get()
        if len(code) == 6 and code.isdigit():
            self.root.clipboard_clear()
            self.root.clipboard_append(code)
            self.append_log("Código de emparejamiento copiado al portapapeles.")

    def receiver_command(self):
        mode = self.mode.get()
        if getattr(sys, "frozen", False):
            base = getattr(sys, "_MEIPASS", os.path.dirname(sys.executable))
            receiver = os.path.join(base, "NexoraReceiver.exe")
            return [receiver, "--mode", mode]
        receiver_script = os.path.join(os.path.dirname(os.path.abspath(__file__)), "main.py")
        return [sys.executable, receiver_script, "--mode", mode]

    def start_receiver(self):
        if self.process is not None and self.process.poll() is None:
            return
        command = self.receiver_command()
        if not os.path.isfile(command[0]):
            self.append_log("No se encontró el componente de conexión. Comprueba que el ZIP esté extraído por completo.")
            return
        env = os.environ.copy()
        env["PYTHONUNBUFFERED"] = "1"
        # Keep Spanish status/log messages readable through the Windows pipe.
        env["PYTHONIOENCODING"] = "utf-8"
        creationflags = getattr(subprocess, "CREATE_NO_WINDOW", 0)
        try:
            self.process = subprocess.Popen(
                command, stdin=subprocess.PIPE, stdout=subprocess.PIPE, stderr=subprocess.STDOUT,
                text=True, encoding="utf-8", errors="replace", bufsize=1,
                creationflags=creationflags, env=env
            )
        except OSError as exc:
            self.append_log("No se pudo iniciar la conexión: " + str(exc))
            self.process = None
            return
        self.code.set("------")
        self.server_ready = False
        self.start_time = time.monotonic()
        self.copy_button.configure(state="disabled")
        self.status.configure(text="● INICIANDO", foreground="#fcd34d")
        self.start_button.configure(state="disabled")
        self.stop_button.configure(state="normal")
        self.append_log("Iniciando receptor en modo: " + self.mode.get())
        self.append_log("Esperando el código de seis dígitos del receptor...")
        self.reader_thread = threading.Thread(target=self.read_output, args=(self.process,), daemon=True)
        self.reader_thread.start()

    def read_output(self, process):
        try:
            if process.stdout is not None:
                for line in process.stdout:
                    self.events.put(("line", line.rstrip()))
        finally:
            code = process.wait()
            self.events.put(("exit", (process, code)))

    def stop_receiver(self):
        process = self.process
        if process is None or process.poll() is not None:
            return
        self.status.configure(text="● CERRANDO", foreground="#fcd34d")
        self.stop_button.configure(state="disabled")
        threading.Thread(target=self.terminate_process, args=(process,), daemon=True).start()

    def terminate_process(self, process):
        try:
            if process.stdin is not None:
                process.stdin.write("quit\n")
                process.stdin.flush()
                process.stdin.close()
            process.wait(timeout=3)
        except subprocess.TimeoutExpired:
            process.kill()
            process.wait()
        except (OSError, BrokenPipeError):
            try:
                process.kill()
            except OSError:
                pass

    def process_events(self):
        try:
            while True:
                kind, payload = self.events.get_nowait()
                if kind == "line":
                    if "Nexora Gamepad escucha en UDP" in payload:
                        self.server_ready = True
                        self.append_log(payload)
                        self.status.configure(text="● ESPERANDO TELÉFONOS", foreground="#86efac")
                    else:
                        self.append_log(payload)
                        if payload.startswith("ERROR:"):
                            self.status.configure(text="● ERROR DE INICIO", foreground="#fca5a5")
                            self.code.set("------")
                            self.copy_button.configure(state="disabled")
                elif kind == "exit":
                    process, code = payload
                    if process is self.process:
                        self.process = None
                        self.start_button.configure(state="normal")
                        self.stop_button.configure(state="disabled")
                        self.status.configure(text="● DESCONECTADO", foreground="#fca5a5")
                        self.server_ready = False
                        self.code.set("------")
                        self.copy_button.configure(state="disabled")
                    self.append_log("Receptor finalizado (código " + str(code) + ").")
        except queue.Empty:
            pass
        if self.process is not None and self.process.poll() is None and not self.server_ready and self.start_time is not None:
            if time.monotonic() - self.start_time > self.startup_timeout_seconds:
                self.append_log("ERROR: el receptor no abrió UDP 26760 en 12 segundos.")
                self.append_log("Causa probable: bloqueo al cargar un componente, permisos de Windows o puerto ocupado. Copia el diagnóstico y envíalo.")
                self.status.configure(text="● INICIO FALLIDO", foreground="#fca5a5")
                self.code.set("------")
                self.copy_button.configure(state="disabled")
                process = self.process
                threading.Thread(target=self.terminate_process, args=(process,), daemon=True).start()
                self.start_time = None
        self.root.after(100, self.process_events)

    def close(self):
        process = self.process
        if process is not None and process.poll() is None:
            try:
                if process.stdin is not None:
                    process.stdin.write("quit\n")
                    process.stdin.flush()
                    process.stdin.close()
                process.wait(timeout=3)
            except Exception:
                try:
                    process.kill()
                except OSError:
                    pass
        self.root.destroy()


def packaged_self_test(receiver):
    """Run the bundled receiver EXE and verify real UDP readiness and failure paths."""
    env = os.environ.copy()
    env["PYTHONUNBUFFERED"] = "1"
    env["PYTHONIOENCODING"] = "utf-8"
    env["NEXORA_DISABLE_VGAMEPAD"] = "1"
    creationflags = getattr(subprocess, "CREATE_NO_WINDOW", 0)

    # Occupy the real port and verify a clear error from the frozen receiver.
    occupied = socket.socket(socket.AF_INET, socket.SOCK_DGRAM)
    occupied.bind(("127.0.0.1", 26760))
    try:
        conflict = subprocess.run(
            [receiver, "--mode", "keyboard"], capture_output=True, text=True,
            encoding="utf-8", errors="replace", timeout=8,
            creationflags=creationflags, env=env
        )
        conflict_output = (conflict.stdout or "") + (conflict.stderr or "")
        if conflict.returncode == 0 or "puerto UDP 26760 ya está ocupado" not in conflict_output:
            raise SystemExit("La prueba de puerto ocupado falló. Código: "
                             + str(conflict.returncode) + ". Salida: " + conflict_output[-2000:])
    finally:
        occupied.close()

    try:
        test_root = tk.Tk()
        test_root.withdraw()
        test_root.update_idletasks()
        test_root.destroy()
    except Exception as exc:
        raise SystemExit("No se pudo iniciar Tcl/Tk: " + str(exc))

    process = subprocess.Popen(
        [receiver, "--mode", "auto"], stdin=subprocess.PIPE, stdout=subprocess.PIPE,
        stderr=subprocess.STDOUT, text=True, encoding="utf-8", errors="replace",
        bufsize=1, creationflags=creationflags, env=env
    )
    output = queue.Queue()

    def collect_output():
        if process.stdout is not None:
            for line in process.stdout:
                output.put(line.rstrip())

    threading.Thread(target=collect_output, daemon=True).start()
    listening = False
    pairing_code = None
    fallback_seen = False
    deadline = time.monotonic() + 15
    clients = [socket.socket(socket.AF_INET, socket.SOCK_DGRAM) for _ in range(5)]
    for client_socket in clients:
        client_socket.settimeout(2)
    try:
        while time.monotonic() < deadline:
            try:
                line = output.get(timeout=0.25)
            except queue.Empty:
                if process.poll() is not None:
                    break
                continue
            if "Se activará automáticamente el modo teclado" in line:
                fallback_seen = True
            if "Nexora Gamepad escucha en UDP" in line:
                listening = True
            if "Código de emparejamiento" in line:
                candidate = line.rsplit(":", 1)[-1].strip()
                if len(candidate) == 6 and candidate.isdigit():
                    pairing_code = candidate
            if listening and pairing_code is not None and fallback_seen:
                break

        if not listening or pairing_code is None:
            raise SystemExit("El EXE receptor no abrió UDP 26760 o no generó un código de seis cifras.")
        if not fallback_seen:
            raise SystemExit("No se confirmó el modo teclado al simular la ausencia del controlador virtual.")

        endpoint = ("127.0.0.1", 26760)
        for index, client_socket in enumerate(clients[:4], start=1):
            client_socket.sendto(json.dumps({"type": "hello", "version": 1, "code": pairing_code}).encode("utf-8"), endpoint)
            response, _ = client_socket.recvfrom(4096)
            if json.loads(response.decode("utf-8")).get("type") != "hello_ack":
                raise SystemExit("Falló el emparejamiento UDP del cliente de prueba " + str(index) + ".")

        clients[4].sendto(json.dumps({"type": "hello", "version": 1, "code": pairing_code}).encode("utf-8"), endpoint)
        response, _ = clients[4].recvfrom(4096)
        if json.loads(response.decode("utf-8")).get("type") != "busy":
            raise SystemExit("El receptor no rechazó correctamente el quinto teléfono.")

        state = {"type": "input", "version": 1, "code": pairing_code,
                 "buttons": ["A"], "axes": {"leftX": 0.25, "leftY": -0.5}}
        clients[0].sendto(json.dumps(state).encode("utf-8"), endpoint)
        response, _ = clients[0].recvfrom(4096)
        if json.loads(response.decode("utf-8")).get("type") != "input_ack":
            raise SystemExit("El receptor no confirmó el paquete de controles.")

        if process.stdin is not None:
            process.stdin.write("quit\\n")
            process.stdin.flush()
            process.stdin.close()
        if process.wait(timeout=5) != 0:
            raise SystemExit("El receptor terminó con un código distinto de cero.")
    except (OSError, ValueError, json.JSONDecodeError, subprocess.TimeoutExpired) as exc:
        raise SystemExit("Falló la prueba real del EXE y UDP: " + str(exc))
    finally:
        for client_socket in clients:
            client_socket.close()
        if process.poll() is None:
            process.kill()
            process.wait()


def main():
    if "--self-test" in sys.argv:
        if getattr(sys, "frozen", False):
            base = getattr(sys, "_MEIPASS", os.path.dirname(sys.executable))
        else:
            base = os.path.dirname(os.path.abspath(__file__))
        receiver = os.path.join(base, "NexoraReceiver.exe")
        if not os.path.isfile(receiver):
            raise SystemExit("No se encontró NexoraReceiver.exe dentro del paquete.")
        packaged_self_test(receiver)
        return
    root = tk.Tk()
    NexoraLauncher(root)
    root.mainloop()


if __name__ == "__main__":
    main()
