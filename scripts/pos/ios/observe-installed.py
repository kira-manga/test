"""Exercise the installed POS training quote and app lifecycle on iOS."""
import hashlib
import json
import os
from pathlib import Path
import sys
import time

from agent import ClientError
from ui_sdk import LiveUI

BUNDLE = "com.ukkera.pos.local"
TRAINING = "Open training workspace"
QUOTE = "Review, before you collect"
SELL = "A good day starts here"
TRAINING_BANNER = "Sample data. Nothing is charged"
REVIEW = "Review training total"
FAMILY = os.environ["POS_IOS_FAMILY"]
DEVICE = os.environ["POS_IOS_SIMULATOR"]
TEMP = Path(os.environ["RUNNER_TEMP"])
WORK = TEMP / "pos-ios-ui"
REPORT = Path("ipad-smoke-output")
observed = {"family": FAMILY, "status": "failed", "transitions": []}


def connect():
    deadline = time.monotonic() + 240
    while time.monotonic() < deadline:
        for path in TEMP.glob("ui-session-*/connection.json"):
            connection = json.loads(path.read_text())
            if connection.get("transport") == "local":
                client = LiveUI.open(path, WORK / "token")
                assert client.identify()["target"] == "ios"
                return client
        time.sleep(0.25)
    raise AssertionError("The local iOS UI session did not start")


def execute(client, command, **parameters):
    observed["last_command"] = command
    reply = client.action(command, parameters)
    assert reply["ok"], f"{command} failed"
    return reply["result"]


def expect(client, label, state="visible", timeout_ms=10000, role=None):
    selector = {"label_contains": label, "visible": True}
    if role is not None:
        selector["role"] = role
    observed["last_assertion"] = {"selector": selector, "state": state}
    return client.wait(selector, state=state, timeout_ms=timeout_ms)["result"]


def find_visible(client, label, viewport, state, role=None):
    for attempt in range(5):
        try:
            finding = expect(client, label, state=state, timeout_ms=1300, role=role)
        except ClientError as failure:
            missing = failure.code in {"element_not_found", "condition_timeout"}
            if not missing or viewport is None or attempt == 4:
                raise
        else:
            if viewport is None or state != "actionable":
                return finding
            # Compose can describe an actionable button as soon as its top
            # border enters the viewport. Scroll the control clear of the
            # simulator's bottom safe area before clicking.
            height = viewport["height"]
            bounds = [node.get("bounds", {}) for node in finding["nodes"]]
            if any(rect.get("height", 0) >= 24 and
                   rect.get("y", height) + rect["height"] <= height * 0.92 for rect in bounds):
                return finding
            observed["partially_visible_controls"] = observed.get("partially_visible_controls", 0) + 1
            if attempt == 4:
                raise AssertionError(f"The visible {label} control is clipped")
        width, height = viewport["width"], viewport["height"]
        execute(client, "pointer.swipe", x=width // 3, y=height * 72 // 100,
                end_x=width // 3, end_y=height * 35 // 100, settle="fast")


def choose(client, label, viewport=None, role="button"):
    observed["expected_control"] = label
    for attempt in range(2):
        observed["control_phase"] = "locate"
        finding = find_visible(client, label, viewport, "actionable", role)
        eligible = [node for node in finding["nodes"] if node.get("enabled") and node.get("visible")]
        observed["matching_control_roles"] = [node.get("role") for node in eligible]
        assert len(eligible) == 1, f"Expected one actionable {label} control"
        try:
            observed["control_phase"] = "click"
            observed["last_command"] = "element.click"
            action = client.click(id=eligible[0]["id"], snapshot_id=finding["snapshot_id"],
                                  settle="fast", return_diff=True)["result"]
        except ClientError as failure:
            if failure.code not in {"stale_snapshot", "element_not_found"} or attempt != 0:
                raise
        else:
            diff = action.get("diff")
            if not isinstance(diff, dict):
                observed["click_returned_success_without_diff"] = True
                observed["post_action_diff_error"] = driver_diagnostics(action.get("diff_error"))
                observed["post_action_settle_error"] = driver_diagnostics(action.get("settle_error"))
                raise AssertionError("The successful click did not return the requested structural diff")
            observed["transitions"].append({"control": label, "mode": diff["mode"]})
            return


def driver_diagnostics(fields):
    if not isinstance(fields, dict):
        return {}
    safe = {}
    for key in ("code", "phase", "failed_stage", "budget_ms", "retryable", "dispatched"):
        if isinstance(fields.get(key), (str, int, bool)):
            safe[key] = fields[key]
    stages = fields.get("stages_ms")
    if isinstance(stages, dict):
        safe["stages_ms"] = {key: value for key, value in stages.items() if isinstance(value, (float, int))}
    if isinstance(fields.get("details"), dict):
        safe.update(driver_diagnostics(fields["details"]))
    return safe


def capture(client, name):
    result = client.screenshot(bind_snapshot=True)
    assert result["snapshot_id"], "Screenshot has no associated snapshot"
    data = result["png"]
    (REPORT / f"{name}.png").write_bytes(data)
    observed[f"{name}_png_sha256"] = hashlib.sha256(data).hexdigest()


def renew_owned_device(client):
    observed["last_command"] = "device.heartbeat"
    reply = client.heartbeat_device(device_key=f"ios:{DEVICE}")
    assert reply["ok"], "Could not renew the current simulator lease"
    observed["device_lease_renewals"] = observed.get("device_lease_renewals", 0) + 1


def exercise(client):
    renew_owned_device(client)
    observed["last_command"] = "device.info"
    info = client.device_info()["result"]
    assert info["device_id"] == DEVICE and info["form_factor_hardware"] == "simulator"
    assert info["window_size_class"]["layout_class"] == ("tablet" if FAMILY == "ipad" else "phone")
    observed["device"] = {key: info[key] for key in ("os_version", "window_size_class", "driver")}
    viewport = info["viewport"]

    initial_pid = int((REPORT / "launch-pid.txt").read_text())
    observed["expected_control"] = "initial foreground app"
    state = execute(client, "app.status", id=BUNDLE)
    assert state["foreground"] and state["pid"] == initial_pid, "The launched process was not foreground"
    observed["initial_pid"] = initial_pid
    initial = client.inspect(format="compact", visible_only=True, force_refresh=True)["result"]
    observed["accessibility_engine"] = initial["performance"]["engine"]
    assert observed["accessibility_engine"] == "axe_serve", "The persistent native AXe backend did not start"

    choose(client, TRAINING, viewport)
    expect(client, SELL)
    expect(client, TRAINING_BANNER)
    choose(client, "Add Fresh milk", viewport, role=None)
    choose(client, REVIEW)
    quote_labels = (QUOTE, "Training calculation", "42.50")
    observed["last_command"] = "quote assertions"
    quote = client.batch([
        {"step_id": f"quote-{index}", "command": "element.wait",
         "params": {"selector": {"label_contains": label, "visible": True},
                    "state": "visible", "timeout_ms": 10_000}}
        for index, label in enumerate(quote_labels)
    ], timeout_ms=30_000)
    assert quote["ok"] and quote["completed"] == len(quote_labels), "The native training quote was incomplete"
    find_visible(client, "Live checkout unavailable", viewport, "disabled")
    observed["quote_verified"] = True
    capture(client, "quote")

    renew_owned_device(client)
    background = execute(client, "app.background", id=BUNDLE)
    observed["background"] = {key: background.get(key) for key in ("pid", "state", "backgrounded")}
    if not background["backgrounded"] or background["pid"] != initial_pid:
        capture(client, "background-observation")
        raise AssertionError("The background command did not confirm the original process")
    foreground = execute(client, "app.foreground", id=BUNDLE)
    observed["foreground"] = {key: foreground.get(key) for key in ("pid", "ready")}
    assert foreground["ready"] and foreground["pid"] == initial_pid, "The original app did not return to foreground"
    find_visible(client, "Local access is locked and private views are cleared", viewport, "visible")
    observed["background_lock_verified"] = True

    terminated = execute(client, "app.kill", id=BUNDLE, preserve_state=True)
    observed["termination"] = {key: terminated.get(key) for key in ("previous_pid", "terminated")}
    assert terminated["terminated"] and terminated["previous_pid"] == initial_pid, "The original app did not terminate"
    reopened = execute(client, "app.launch", id=BUNDLE)
    observed["relaunch"] = {key: reopened.get(key) for key in ("pid", "ready")}
    assert reopened["ready"] and reopened["pid"] != initial_pid, "No new foreground process was observed"
    observed["reopened_pid"] = reopened["pid"]
    choose(client, TRAINING, viewport)
    expect(client, SELL)
    expect(client, REVIEW, state="disabled", role="button")
    observed["reopened_basket_empty_verified"] = True
    capture(client, "reopened")
    assert any(step["mode"] == "diff" for step in observed["transitions"]), "No structural diff was returned"
    observed["application_quote_and_lifecycle_verified"] = True
    observed["status"] = "training_quote_and_lifecycle_verified"


client = None
try:
    client = connect()
    exercise(client)
except ClientError as failure:
    observed.update(driver_error_code=failure.code, driver_http_status=failure.status)
    observed["driver_diagnostics"] = driver_diagnostics(failure.details)
    if isinstance(failure.details, dict) and "dispatched" in failure.details:
        observed["rejected_before_dispatch"] = failure.details["dispatched"] == "no"
    selector = observed.get("last_assertion", {}).get("selector", {})
    label = selector.get("label") or selector.get("label_contains")
    if client is not None and label and failure.code in {"element_not_found", "condition_timeout"}:
        try:
            tree = client.inspect(format="compact", visible_only=True, force_refresh=True)["result"]
            markers = {label, TRAINING, SELL, TRAINING_BANNER, REVIEW, QUOTE}
            observed["visible_markers"] = {
                marker: [node.get("role") for node in tree["nodes"]
                         if any(marker in str(node.get(field, "")) for field in ("label", "value"))]
                for marker in sorted(markers)
            }
            capture(client, "blocked")
        except ClientError as diagnostic:
            observed["compact_diagnostic_error"] = diagnostic.code
except (AssertionError, KeyError, OSError, ValueError) as failure:
    observed["reason"] = str(failure)
finally:
    (REPORT / "installed-ui.json").write_text(json.dumps(observed, indent=2) + "\n")
    exit_code = 0 if observed["status"] == "training_quote_and_lifecycle_verified" else 1
    (WORK / "observer.exit").write_text(f"{exit_code}\n")
    if client is not None:
        try:
            client.close_session()
        except ClientError:
            pass
    (WORK / "token").unlink(missing_ok=True)
sys.exit(exit_code)
