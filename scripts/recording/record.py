#!/usr/bin/env python3
"""Records the Java SDK's showcase, java-service.gif (1100x619), from a real session.

    scripts/recording/record.py             capture, then render
    scripts/recording/record.py --render    render again from the last capture

Capture publishes the SDK into build/m2, starts the contract's stub read API
unless one is running, copies examples/maven-service to a scratch folder and
runs exactly what the recording shows:

  1. a build refused because the saved release lacks a Russian translation,
     a pull of the complete release, and a build that passes;
  2. the service answering in Russian for Accept-Language: ru-RU, and in
     Azerbaijani for a user whose stored language is AZ;
  3. a wording fix released on the stub (its patch scenario) reaching the
     running service, with no redeploy.

Every line drawn is output of that session. Maven's is filtered to the lines
shown and the scratch folder is cut from paths; nothing is typed in by hand.
The key is drawn as an ellipsis. The service runs with a one-second refresh
interval against the stub, which the commands drawn leave out.

Needs JDK 17 to 24 as JAVA_HOME, Dart for the stub, curl, Pillow and ffmpeg.
Writes build/recording/transcript.json and build/recording/java-service.gif.
"""
import json
import os
import pathlib
import re
import shutil
import signal
import subprocess
import sys
import tempfile
import time
import urllib.request

ROOT = pathlib.Path(__file__).resolve().parents[2]
OUT = ROOT / "build" / "recording"
CONTRACT = ROOT / "contract"
STUB = "http://127.0.0.1:" + os.environ.get("LOCALAZE_STUB_PORT", "8787")
PORT = 8080
KEY = "demo-key"  # the stub's; drawn as an ellipsis

# ---- Capture ------------------------------------------------------------------------------------


def reachable(url: str) -> bool:
    try:
        with urllib.request.urlopen(url, timeout=2):
            return True
    except OSError:
        return False


def wait_for(url: str, seconds: int) -> None:
    for _ in range(seconds):
        if reachable(url):
            return
        time.sleep(1)
    sys.exit(f"{url} did not answer in {seconds}s")


def run(command: list[str], cwd: pathlib.Path, env: dict | None = None, ok: bool = True) -> str:
    result = subprocess.run(command, cwd=cwd, env={**os.environ, **(env or {})}, capture_output=True, text=True)
    output = result.stdout + result.stderr
    if ok != (result.returncode == 0):
        sys.exit(f"{' '.join(command)} {'failed' if ok else 'passed, and was meant to fail'}:\n{output[-4000:]}")
    return output


def curl(*arguments: str) -> str:
    return subprocess.run(["curl", "-sS", *arguments], capture_output=True, text=True, check=True).stdout


def capture() -> dict:
    print("Publishing the SDK into build/m2")
    run(["./gradlew", "publishAllPublicationsToBuildRepository", "mavenPlugin", "-q", "--console=plain"], ROOT)

    stub = None
    if not reachable(STUB + "/control/scenarios"):
        print("Starting the stub read API")
        stub = subprocess.Popen(["dart", "run", "serve.dart", "--port", STUB.rsplit(":", 1)[1]],
                                cwd=CONTRACT / "stub-server", stdout=subprocess.DEVNULL, stderr=subprocess.STDOUT)
        wait_for(STUB + "/control/scenarios", 60)
    if reachable(f"http://127.0.0.1:{PORT}/"):
        sys.exit(f"Port {PORT} is in use; the recording shows localhost:{PORT}")
    curl("-o", "/dev/null", STUB + "/control/serve/base")

    scratch = pathlib.Path(tempfile.mkdtemp(prefix="localaze-recording-"))
    service = scratch / "maven-service"
    shutil.copytree(ROOT / "examples" / "maven-service", service, ignore=shutil.ignore_patterns("target"))
    pom = service / "pom.xml"
    pom.write_text(pom.read_text().replace("${project.basedir}/../../build/m2", str(ROOT / "build" / "m2")))

    # The saved release loses a translation, as a hand-edited or half-merged one might.
    ru = service / "src/main/localaze/catalogs/ru.json"
    catalog = json.loads(ru.read_text(encoding="utf-8"))
    del catalog["messages"]["auth.sign_out"]
    catalog["count"] = len(catalog["messages"])
    ru.write_text(json.dumps(catalog, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    session = {"scratch": str(service)}
    print("Building, refused")
    session["build_refused"] = run(["./mvnw", "-B", "-ntp", "-U", "package"], service, ok=False)
    print("Pulling")
    session["pull"] = run(["./mvnw", "-B", "-ntp", "localaze:pull", "-Dlocalaze.baseUrl=" + STUB], service,
                          {"LOCALAZE_KEY": KEY})
    print("Building")
    session["build"] = run(["./mvnw", "-B", "-ntp", "package"], service)

    print("Running the service")
    log = open(scratch / "service.log", "w", encoding="utf-8")
    app = subprocess.Popen(["java", "-jar", "target/maven-service-1.0.0.jar"], cwd=service, stdout=log,
                           stderr=subprocess.STDOUT, env={**os.environ, "LOCALAZE_KEY": KEY, "LOCALAZE_BASE_URL": STUB,
                                                          "LOCALAZE_REFRESH_INTERVAL": "1s", "SERVER_PORT": str(PORT)})
    try:
        home = f"localhost:{PORT}/api/v1/home"
        wait_for(f"http://127.0.0.1:{PORT}/actuator/health", 90)
        session["started"] = (scratch / "service.log").read_text(encoding="utf-8")
        session["ru"] = curl("-H", "Accept-Language: ru-RU", home)
        session["ayan"] = curl("-H", "X-User: ayan", "-H", "Accept-Language: ru-RU", home)
        curl("-o", "/dev/null", STUB + "/control/serve/patch")
        for _ in range(30):
            session["ru_fixed"] = curl("-H", "Accept-Language: ru-RU", home)
            if "Выйти" in session["ru_fixed"]:
                break
            time.sleep(1)
        else:
            sys.exit("The wording fix did not arrive in 30s")
        session["info"] = curl(f"localhost:{PORT}/actuator/info")
    finally:
        app.send_signal(signal.SIGTERM)
        app.wait(30)
        curl("-o", "/dev/null", STUB + "/control/serve/base")
        if stub:
            stub.terminate()
    return session


# ---- What is drawn ------------------------------------------------------------------------------


def pick(output: str, patterns: list[str], scratch: str) -> list[str]:
    """The first line matching each pattern, in order, with the scratch folder cut from paths."""
    # Longest first: on macOS /var is /private/var, and the shorter is inside the longer.
    for folder in sorted({scratch, os.path.realpath(scratch)}, key=len, reverse=True):
        output = output.replace(folder + "/", "")
    lines = output.splitlines()
    picked = []
    for pattern in patterns:
        found = next((line for line in lines if re.search(pattern, line)), None)
        if found is None:
            sys.exit(f"No line matches {pattern!r} in:\n{output[-3000:]}")
        picked.append(found)
    return picked


def script(s: dict) -> list[dict]:
    """The three steps: which file the editor shows, and what the terminal shows."""
    scratch = s["scratch"]
    started = re.search(r"Started ServiceApplication in .*", s["started"]).group(0)
    home = f"localhost:{PORT}/api/v1/home"
    ru = f"curl -H 'Accept-Language: ru-RU' {home}"
    return [
        {"title": "A missing translation stops the build",
         "file": ("src/main/java/com/example/service/HomeController.java", 19, 28),
         "terminal": [
             ("comment", "# the saved release lacks auth.sign_out in Russian"),
             ("command", "./mvnw package"),
             ("output", pick(s["build_refused"], [r"--- localaze:.*:generate", r"^\[ERROR\] auth\.sign_out is missing in ru\.",
                                                  r"BUILD FAILURE"], scratch)),
             ("command", "LOCALAZE_KEY=… ./mvnw localaze:pull"),
             ("output", pick(s["pull"], [r"translated \(ru\)", r"Saved .* Commit it"], scratch)),
             ("command", "./mvnw package"),
             ("output", pick(s["build"], [r"Generated com\.example\.localaze\.Localaze", r"Tests run: \d+, Failures: 0, Errors: 0, Skipped: 0$",
                                          r"BUILD SUCCESS"], scratch)),
         ]},
        {"title": "Each request in its own language",
         "file": ("src/main/java/com/example/service/LanguageConfiguration.java", 7, 17),
         "terminal": [
             ("command", "LOCALAZE_KEY=… java -jar target/maven-service-1.0.0.jar &"),
             ("output", [started]),
             ("command", ru),
             ("output", s["ru"].splitlines()),
             ("comment", "# ayan's language is stored as AZ"),
             ("command", f"curl -H 'X-User: ayan' -H 'Accept-Language: ru-RU' {home}"),
             ("output", s["ayan"].splitlines()),
         ]},
        {"title": "A wording fix, no redeploy",
         "file": ("src/main/resources/application.yml", 6, 14),
         "terminal": [
             ("command", ru),
             ("output", s["ru"].splitlines()),
             ("comment", "# Выход reworded to Выйти in Localaze, released as 1.0.1"),
             ("command", ru),
             ("output", s["ru_fixed"].splitlines()),
             ("command", f"curl localhost:{PORT}/actuator/info"),
             ("output", [s["info"].strip()]),
         ]},
    ]


# ---- Drawing ------------------------------------------------------------------------------------

W, H = 1100, 619
FPS = 15
BG, PANEL, BORDER, RULE, DOTS = "#0c0a10", "#131018", "#26232b", "#1f1c25", "#292730"
TEXT, DIM, LINE_NO, COMMENT = "#edebf1", "#98959f", "#4b4852", "#716f77"
KEYWORD, CALL, STRING, NUMBER = "#e092da", "#71d8ff", "#97d589", "#ec817d"
GREEN, RED, VIOLET, VIOLET_DIM, PILL_ON = "#63c984", "#ef5f5b", "#b799f0", "#7a5a8b", "#272035"
PANEL_X0, PANEL_X1 = 107, 993
EDITOR_Y0, EDITOR_Y1 = 66, 322
TERMINAL_Y0, TERMINAL_Y1 = 334, 598

JAVA_KEYWORDS = {"public", "private", "final", "class", "return", "new", "static", "package", "import", "void",
                 "if", "null", "false", "true", "this"}


def fonts():
    from PIL import ImageFont
    sans = ImageFont.truetype("/System/Library/Fonts/SFNS.ttf", 15)
    sans.set_variation_by_name("Regular")
    return {
        "sans": sans,
        "code": ImageFont.truetype("/System/Library/Fonts/SFNSMono.ttf", 14),
        "term": ImageFont.truetype("/System/Library/Fonts/SFNSMono.ttf", 12),
        "small": ImageFont.truetype("/System/Library/Fonts/SFNSMono.ttf", 12),
        "digit": ImageFont.truetype("/System/Library/Fonts/SFNS.ttf", 11),
    }


def highlight(line: str, yaml: bool) -> list[tuple[str, str]]:
    """Colour runs for one source line: enough to read as an editor, not a full lexer."""
    if yaml:
        match = re.match(r"^(\s*)(#.*)$", line)
        if match:
            return [(match.group(1), TEXT), (match.group(2), COMMENT)]
        match = re.match(r"^(\s*)([\w.-]+)(:)(.*)$", line)
        if match:
            value = match.group(4)
            return [(match.group(1), TEXT), (match.group(2), KEYWORD), (":", TEXT),
                    (value, STRING if "${" in value else TEXT)]
        return [(line, TEXT)]
    runs = []
    token = re.compile(r'//.*|"(?:\\.|[^"])*"|@\w+|\b\d+\b|\b\w+\b(?=\()|\b\w+\b|.')
    for match in token.finditer(line):
        text = match.group(0)
        if text.startswith("//"):
            colour = COMMENT
        elif text.startswith('"'):
            colour = STRING
        elif text.startswith("@") or text in JAVA_KEYWORDS:
            colour = KEYWORD
        elif text.isdigit():
            colour = NUMBER
        elif re.fullmatch(r"\w+", text) and line[match.end():match.end() + 1] == "(":
            colour = CALL
        else:
            colour = TEXT
        runs.append((text, colour))
    return runs


def draw_frame(state: dict, steps: list[dict], f: dict, wordmark):
    from PIL import Image, ImageDraw
    image = Image.new("RGB", (W, H), BG)
    d = ImageDraw.Draw(image)
    image.paste(wordmark, (0, 0))

    # The step pills, centred.
    widths = [d.textlength(step["title"], font=f["sans"]) + 54 for step in steps]
    x = (W - (sum(widths) + 10 * (len(widths) - 1))) / 2
    for index, (step, width) in enumerate(zip(steps, widths)):
        active, done = index == state["step"], index < state["step"]
        d.rounded_rectangle((x, 12, x + width, 43), radius=15.5, fill=PILL_ON if active else BG,
                            outline="#9c81ce" if active else BORDER)
        circle = VIOLET if active else VIOLET_DIM if done else "#2a2731"
        d.ellipse((x + 13, 18.5, x + 31, 36.5), fill=circle)
        d.text((x + 22, 27.5), str(index + 1), font=f["digit"], anchor="mm", fill="#1a1522" if active else TEXT if done else DIM)
        d.text((x + 40, 27.5), step["title"], font=f["sans"], anchor="lm", fill=TEXT if active else DIM)
        x += width + 10

    def panel(y0, y1, title):
        d.rounded_rectangle((PANEL_X0, y0, PANEL_X1, y1), radius=8, fill=PANEL, outline=BORDER)
        d.line((PANEL_X0 + 1, y0 + 29, PANEL_X1 - 1, y0 + 29), fill=RULE)
        for i in range(3):
            cx = PANEL_X0 + 15 + i * 15
            d.ellipse((cx - 4.5, y0 + 10, cx + 4.5, y0 + 19), fill=DOTS)
        d.text((PANEL_X0 + 64, y0 + 14.5), title, font=f["small"], anchor="lm", fill=DIM)

    # The editor.
    path, first, last = state["file"]
    panel(EDITOR_Y0, EDITOR_Y1, path.rsplit("/", 1)[-1])
    source = (state["source_root"] / path).read_text(encoding="utf-8").splitlines()
    for row, number in enumerate(range(first, last + 1)):
        y = EDITOR_Y0 + 48 + row * 19.7
        d.text((PANEL_X0 + 39, y), str(number), font=f["code"], anchor="rm", fill=LINE_NO)
        cx = PANEL_X0 + 52
        for text, colour in highlight(source[number - 1], path.endswith(".yml")):
            d.text((cx, y), text, font=f["code"], anchor="lm", fill=colour)
            cx += d.textlength(text, font=f["code"])

    # The terminal.
    panel(TERMINAL_Y0, TERMINAL_Y1, "Terminal")
    for row, (kind, text) in enumerate(state["terminal"]):
        y = TERMINAL_Y0 + 44 + row * 17.4
        if kind == "command":
            d.text((PANEL_X0 + 14, y), "$", font=f["term"], anchor="lm", fill=GREEN)
            d.text((PANEL_X0 + 14 + d.textlength("$ ", font=f["term"]), y), text, font=f["term"], anchor="lm", fill=TEXT)
        else:
            colour = {"comment": COMMENT, "error": RED, "success": GREEN}.get(kind, "#c3c1c7")
            d.text((PANEL_X0 + 14, y), text, font=f["term"], anchor="lm", fill=colour)
    return image


def kind_of(line: str) -> str:
    if "[ERROR]" in line or "BUILD FAILURE" in line:
        return "error"
    if "BUILD SUCCESS" in line or line.startswith("[INFO] Generated") or line == "Выйти":
        return "success"
    return "output"


def frames(steps: list[dict]):
    """Every frame, in order: each command typed, its output, a pause."""
    for index, step in enumerate(steps):
        state = {"step": index, "file": step["file"], "terminal": []}
        yield from [dict(state)] * 8
        for kind, value in step["terminal"]:
            if kind == "comment":
                state["terminal"] = state["terminal"] + [("comment", value)]
                yield from [dict(state)] * 9
            elif kind == "command":
                for typed in range(4, len(value) + 4, 4):
                    yield dict(state, terminal=state["terminal"] + [("command", value[:typed])])
                state["terminal"] = state["terminal"] + [("command", value)]
                yield from [dict(state)] * 4
            else:
                state["terminal"] = state["terminal"] + [(kind_of(line), line) for line in value]
                yield from [dict(state)] * 12
        yield from [dict(state)] * 30


def render(session: dict) -> None:
    from PIL import Image
    steps = script(session)
    f = fonts()
    first = Image.open(CONTRACT / "assets" / "type-safety.gif").convert("RGB")
    wordmark = first.crop((0, 0, 130, 56))  # the same mark the other recordings carry
    frames_dir = OUT / "frames"
    shutil.rmtree(frames_dir, ignore_errors=True)
    frames_dir.mkdir(parents=True)
    source_root = ROOT / "examples" / "maven-service"
    count = 0
    for count, state in enumerate(frames(steps), start=1):
        state["source_root"] = source_root
        draw_frame(state, steps, f, wordmark).save(frames_dir / f"{count:04d}.png")
    gif = OUT / "java-service.gif"
    subprocess.run(["ffmpeg", "-v", "error", "-y", "-framerate", str(FPS), "-i", str(frames_dir / "%04d.png"),
                    "-vf", "split[a][b];[a]palettegen=max_colors=96:stats_mode=diff[p];"
                           "[b][p]paletteuse=dither=none:diff_mode=rectangle",
                    "-loop", "0", str(gif)], check=True)
    print(f"{gif}: {count} frames, {count / FPS:.1f}s, {gif.stat().st_size // 1024} KB")


def main() -> None:
    OUT.mkdir(parents=True, exist_ok=True)
    transcript = OUT / "transcript.json"
    if "--render" in sys.argv:
        session = json.loads(transcript.read_text(encoding="utf-8"))
    else:
        session = capture()
        transcript.write_text(json.dumps(session, ensure_ascii=False, indent=2), encoding="utf-8")
    render(session)


if __name__ == "__main__":
    main()
