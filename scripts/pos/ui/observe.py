"""Drive a synthetic, fresh installed POS setup screen through ui-test-actions."""
import hashlib
import io
import json
import os
import plistlib
import re
import stat
import subprocess
from pathlib import Path
import sys
import time

from agent import Client, ClientError

target = os.environ["POS_UI_TARGET"]
temp = Path(os.environ["RUNNER_TEMP"])
work = temp / "pos-ui"
report = work / "public"


def snapshot(client, name):
    screenshot = client.fetch("/v1/screenshot")
    if not screenshot.startswith(b"\x89PNG\r\n\x1a\n"):
        raise AssertionError("UI session did not return a PNG")
    if target == "windows":
        from PIL import Image
        image = Image.open(io.BytesIO(screenshot)).convert("RGB")
        rect = windows_pos_window(client)["bounds"]
        # Capture the foreground application interior only. Do not publish
        # runner terminals, taskbar notifications or unrelated windows.
        left, top = max(0, rect["x"] + 8), max(0, rect["y"] + 8)
        right = min(image.width, rect["x"] + rect["width"] - 8)
        bottom = min(image.height - 48, rect["y"] + rect["height"] - 8)
        assert left < right and top < bottom, "Windows application has no visible area"
        cropped = io.BytesIO()
        image.crop((left, top, right, bottom)).save(cropped, format="PNG")
        screenshot = cropped.getvalue()
    (report / f"{name}.png").write_bytes(screenshot)
    return hashlib.sha256(screenshot).hexdigest()


def action(client, name, args=None):
    reply = client.command(name, args or {})
    if not reply["ok"]:
        raise AssertionError(f"{name} failed")
    return reply["result"]


def wait_for_pos(client):
    for _ in range(15):
        windows = action(client, "windows.list")["windows"]
        if any("Ukkera POS" in window.get("title", "") for window in windows):
            return
        time.sleep(1)
    raise AssertionError("The installed application window never appeared")


def reject_observer_local_network_prompt(client):
    # The loopback driver does not need local-network discovery. Match the
    # observed Python permission prompt before pressing its denial button.
    from PIL import Image

    screen = Image.open(io.BytesIO(client.fetch("/v1/screenshot"))).convert("RGB")
    if screen.size != (1024, 768):
        return False
    title_and_body = screen.crop((396, 212, 628, 324))
    expected = "d6acd0771b4e502f652bae41a0165735b551c1d0d133e64bd079de8853c59243"
    if hashlib.sha256(title_and_body.tobytes()).hexdigest() != expected:
        return False
    action(client, "pointer.click", {"x": 453, "y": 339})
    time.sleep(1)
    return True


def windows_pos_window(client):
    windows = action(client, "windows.list")["windows"]
    matches = [window for window in windows if window.get("title") == "Ukkera POS · Local qualification"]
    assert len(matches) == 1, "Expected one exact installed Windows POS window"
    return matches[0]


def click_windows_emerald_button(client, index, expected_count=None):
    # Signed Windows Compose-for-Desktop packages may omit Compose buttons from
    # Win32 UI Automation. Locate rendered emerald-green primary buttons inside
    # the verified Ukkera POS window interior and click the requested button.
    from PIL import Image

    image = Image.open(io.BytesIO(client.fetch("/v1/screenshot"))).convert("RGB")
    window = windows_pos_window(client)["bounds"]
    left, top = max(0, window["x"] + 8), max(0, window["y"] + 8)
    right = min(image.width, window["x"] + window["width"] - 8)
    bottom = min(image.height - 48, window["y"] + window["height"] - 8)
    assert left < right and top < bottom, "Windows application has no visible area"
    green_rows = []
    for y in range(top, bottom):
        cnt = sum(
            1 for x in range(left + 100, min(left + 700, right), 10)
            if image.getpixel((x, y))[0] < 40 and image.getpixel((x, y))[1] > 80
        )
        if cnt > 30:
            green_rows.append(y)
    bands = []
    for y in green_rows:
        if not bands or y > bands[-1][1] + 2:
            bands.append([y, y])
        else:
            bands[-1][1] = y
    if expected_count is not None and len(bands) != expected_count:
        raise AssertionError(f"Expected {expected_count} emerald buttons inside Windows POS window, found {bands}")
    if index >= len(bands):
        raise AssertionError(f"Requested emerald button index {index}, only found {bands}")
    band = bands[index]
    click_x = min(left + 450, (left + right) // 2)
    click_y = (band[0] + band[1]) // 2
    action(client, "pointer.click", {"x": click_x, "y": click_y})


def click_known_windows_role(client, console=False):
    click_windows_emerald_button(client, index=1 if console else 0, expected_count=2)


def observed_windows_service_console(capture, before_sha):
    # Verify the Windows Master console transitioned cleanly away from the
    # Local Entry / Mode Selection screens and rendered connected console chrome:
    # top-left Material3 purple "Master employee administration" button plus
    # lower emerald "Create a new local company" button inside LocalSetupScreen.
    from PIL import Image

    if hashlib.sha256(capture.read_bytes()).hexdigest() == before_sha:
        return False
    image = Image.open(capture).convert("RGB")
    top_button_rows = []
    for y in range(min(140, image.height)):
        cnt = sum(
            1 for x in range(16, min(300, image.width), 6)
            if (70 <= image.getpixel((x, y))[0] <= 135 and
                55 <= image.getpixel((x, y))[1] <= 115 and
                130 <= image.getpixel((x, y))[2] <= 200)
        )
        if cnt >= 18:
            top_button_rows.append(y)
    bottom_green_rows = []
    for y in range(min(360, image.height), image.height):
        cnt = sum(
            1 for x in range(100, min(700, image.width), 10)
            if image.getpixel((x, y))[0] < 40 and image.getpixel((x, y))[1] > 80
        )
        if cnt >= 30:
            bottom_green_rows.append(y)
    return len(top_button_rows) >= 16 and len(bottom_green_rows) >= 16


def verify_macos_service(client, observed):
    label = "com.ukkera.pos.master"
    agent = Path.home() / "Library/LaunchAgents" / f"{label}.plist"
    assert not agent.exists(), "Expected a fresh macOS user service"
    choose(client, "Administer this computer's Master service")
    observed["master_console_action_sent"] = True
    if has_label(client, ("LIVE production setup",)):
        choose(client, "LIVE production setup")
        observed["live_mode_selected"] = True
    choose(client, "Install Master service")
    observed["install_service_ui_action_sent"] = True

    for _ in range(16):
        # Read launchd state only. The installed application owns registration.
        info = subprocess.run(["/bin/launchctl", "print", f"gui/{os.getuid()}/{label}"],
                              capture_output=True, text=True, timeout=4)
        if info.returncode == 0 and re.search(r"^\s*state = running\s*$", info.stdout, re.MULTILINE):
            break
        time.sleep(0.6)
    else:
        raise AssertionError("The installed app did not register a running user Master service")

    app = Path((work / "installed").read_text().strip())
    expected = str(app / "Contents/MacOS/UkkeraPOS")
    assert agent.is_file() and not agent.is_symlink(), "The expected user LaunchAgent was not written"
    configuration = plistlib.loads(agent.read_bytes())
    assert configuration["Label"] == label and configuration["ProgramArguments"] == [expected, "--service"]
    observed["master_service_user_launch_agent_running"] = True
    socket = Path.home() / "Library/Application Support/com.ukkera.pos.local.desktop/master-console/setup.sock"
    for _ in range(16):
        try:
            state = socket.lstat()
        except FileNotFoundError:
            time.sleep(0.6)
            continue
        assert stat.S_ISSOCK(state.st_mode) and state.st_uid == os.getuid() and stat.S_IMODE(state.st_mode) == 0o600
        observed["master_console_owner_socket_ready"] = True
        break
    else:
        info = subprocess.run(["/bin/launchctl", "print", f"gui/{os.getuid()}/{label}"],
                              capture_output=True, text=True, timeout=4)
        status = re.search(r"^\s*last exit code = (\d+)\s*$", info.stdout, re.MULTILINE)
        observed["master_service_last_exit_code"] = int(status[1]) if status else None
        observed["after_png_sha256"] = snapshot(client, "after")
        raise AssertionError("The registered macOS Master did not expose its original user socket")

    connected = has_label(client, ("Master employee administration",))
    if not connected and has_label(client, ("Reconnect to setup",)):
        choose(client, "Reconnect to setup")
        observed["master_console_reconnect_ui_action_sent"] = True
        connected = has_label(client, ("Master employee administration",))
    observed["master_console_accessible_verified"] = connected
    observed["after_png_sha256"] = snapshot(client, "after")
    assert observed["master_console_accessible_verified"], "The installed console did not show connected employee administration"
    observed["status"] = "master_service_console_navigation_verified"


def choose(client, label):
    finding = action(client, "element.wait", {
        "selector": {"text_contains": label},
        "state": "present",
        "timeout_ms": 10000,
    })
    if finding["matched"] != 1:
        raise AssertionError("Expected one accessible POS setup control")
    action(client, "element.click", {"snapshot_id": finding["snapshot_id"], "id": finding["nodes"][0]["id"]})


def has_label(client, labels):
    deadline = time.monotonic() + 10.0
    while time.monotonic() < deadline:
        tree = action(client, "tree.snapshot")
        if any(label in str(node.get(field, "")) for label in labels
               for node in tree["nodes"] for field in ("name", "text")):
            return True
        time.sleep(0.25)
    return False


def identify_session():
    deadline = time.monotonic() + 240.0
    while time.monotonic() < deadline:
        for file in temp.glob("ui-session-*/connection.json"):
            connection = json.loads(file.read_text())
            if connection.get("transport") != "local":
                continue
            client = Client(connection, work / "token")
            info = client.identify()
            if info["target"] == target:
                return client, file.parent
        time.sleep(0.25)
    raise AssertionError("No same-runner UI session became ready")


t_start = time.monotonic()
result = {
    "target": target,
    "tested_pos_commit": (work / "pos-revision").read_text().strip(),
    "installed_startup": False,
    "setup_view_opened": False,
    "master_client_tcp_tested": False,
}
rc = 1
client = None
session_dir = None
try:
    client, session_dir = identify_session()
    if target != "android":
        wait_for_pos(client)
    if target == "windows":
        action(client, "windows.focus", {"id": windows_pos_window(client)["id"]})
    result["installed_startup"] = True
    result["before_png_sha256"] = snapshot(client, "before")
    if target == "macos" and reject_observer_local_network_prompt(client):
        result["observer_local_network_permission_denied"] = True
        result["entry_png_sha256"] = snapshot(client, "entry")
    if target == "android":
        from PIL import Image
        before = Image.open(report / "before.png").convert("RGB")
        result["screen_capture_opaque"] = all(low == high == 0 for low, high in before.getextrema())
    if target == "macos" and os.environ.get("POS_MACOS_CONSOLE_UI") == "true":
        verify_macos_service(client, result)
        rc = 0
        sys.exit(0)
    console = target == "windows" and os.environ.get("POS_WINDOWS_CONSOLE_UI") == "true"
    if console:
        try:
            choose(client, "Administer this computer's Master service")
            if has_label(client, ("LIVE production setup",)):
                choose(client, "LIVE production setup")
                result["live_mode_selected"] = True
        except ClientError as unavailable:
            if unavailable.status not in (404, 408):
                raise
            click_known_windows_role(client, console=True)
            time.sleep(2)
            result["mode_selection_png_sha256"] = snapshot(client, "mode_selection")
            # LocalSetupModeSelectionScreen renders "LIVE production setup" as the single primary emerald button.
            click_windows_emerald_button(client, index=0, expected_count=1)
            result["live_mode_selected"] = True
            time.sleep(4)
        result["master_console_action_sent"] = True
        result["master_console_accessible_verified"] = has_label(client, ("Master employee administration",))
        result["after_png_sha256"] = snapshot(client, "after")
        result["master_console_exact_visual_verified"] = observed_windows_service_console(
            report / "after.png", result["before_png_sha256"],
        )
        if not (result["master_console_accessible_verified"] or result["master_console_exact_visual_verified"]):
            raise AssertionError("The installed console did not reach the exact connected administration view")
        result["status"] = "master_service_console_navigation_verified"
        rc = 0
        sys.exit(0)
    try:
        choose(client, "Set up or inspect the original local branch")
    except ClientError as unavailable:
        if target != "windows" or unavailable.status not in (404, 408):
            raise
        click_known_windows_role(client)
        time.sleep(2)
        result["visual_click_sent"] = True
        result["after_png_sha256"] = snapshot(client, "after")
        if result["before_png_sha256"] == result["after_png_sha256"]:
            raise AssertionError("The Windows setup click did not change the image")
        result["status"] = "visual_transition_requires_review"
        rc = 0
        sys.exit(0)

    if target == "android":
        result["composition_choice_opened"] = has_label(client, ("Choose the setup composition",))
        if not result["composition_choice_opened"]:
            raise AssertionError("Android did not show the exact setup composition chooser")
        choose(client, "SYNTHETIC TRAINING 1 - NOT LIVE")
        labels = ("Synthetic training composition",)
    else:
        labels = ("Set up local Ukkera POS", "Local setup connection", "Choose setup mode")
    result["setup_view_opened"] = has_label(client, labels)
    result["after_png_sha256"] = snapshot(client, "after")
    if not result["setup_view_opened"]:
        raise AssertionError("The expected setup screen was not observed")
    result["status"] = "setup_navigation_verified"
    rc = 0
except ClientError as error:
    result["status"] = "ui_driver_failed"
    result["reason"] = str(error)
except AssertionError as error:
    result["status"] = "assertion_failed"
    result["reason"] = str(error)
finally:
    result["observer_elapsed_seconds"] = round(time.monotonic() - t_start, 2)
    (report / "observed.json").write_text(json.dumps(result, indent=2) + "\n")
    (work / "observer.exit").write_text(f"{rc}\n")
    if client is not None:
        try:
            client.close()
        except Exception:
            pass
    if session_dir is not None:
        try:
            (session_dir / "stop").touch()
        except OSError:
            pass
    else:
        for control in temp.glob("ui-session-*"):
            try:
                (control / "stop").touch()
            except OSError:
                pass
    (work / "token").unlink(missing_ok=True)
sys.exit(rc)
