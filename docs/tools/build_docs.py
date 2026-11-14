# -*- coding: utf-8 -*-
"""Собирает user stories (.feature), user flows (.puml + .png) и TRACEABILITY.md из docs/tools/stories.py.

Запуск из корня репозитория:  python3 docs/tools/build_docs.py
Нужен PlantUML в PATH (brew install plantuml) — иначе .png не обновятся, а .puml и .feature соберутся.
Перед записью проверяет, что все ссылки «файл:строка» существуют.
"""
import os
import re
import shutil
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from stories import STORIES  # noqa: E402

SRC = os.path.join(ROOT, "app/src/main/java/ru/lanwash")
US_DIR = os.path.join(ROOT, "docs/user-stories")
UF_DIR = os.path.join(ROOT, "docs/user-flows")

STYLE = """skinparam defaultFontName Arial
skinparam backgroundColor white
skinparam shadowing false
skinparam ActivityBackgroundColor #EEF3FD
skinparam ActivityBorderColor #2364E4
skinparam ActivityDiamondBackgroundColor #FFF6E5
skinparam ActivityDiamondBorderColor #C77800
skinparam SwimlaneTitleFontStyle bold
skinparam NoteBackgroundColor #F5F6F8
skinparam NoteBorderColor #9AA3B2"""


def resolve(ref):
    """«data/X.kt:12 текст» → (путь, строка). Пути от SRC; app/… и .github — от корня."""
    m = re.match(r"([\w./-]+\.(?:kt|kts|xml|json)):(\d+)", ref)
    if not m:
        return None
    path, line = m.group(1), int(m.group(2))
    full = os.path.join(ROOT, path) if path.startswith("app/") else os.path.join(SRC, path)
    return full, line


def check_refs():
    bad = []
    for s in STORIES:
        for ref in s["screens"] + s["rules"]:
            r = resolve(ref)
            if r is None:
                continue
            full, line = r
            if not os.path.isfile(full):
                bad.append(f"US-{s['n']}: нет файла {ref}")
                continue
            with open(full, encoding="utf-8") as f:
                count = sum(1 for _ in f)
            if line > count:
                bad.append(f"US-{s['n']}: строка {line} > {count} в {ref}")
    if bad:
        sys.exit("Ссылки на код устарели:\n" + "\n".join(bad))


def preconditions(story):
    steps = story["scenarios"][0][1].strip().splitlines()
    pre = []
    for step in steps:
        step = step.strip()
        if step.startswith("Когда"):
            break
        pre.append(re.sub(r"^(Дано|И)\s+", "", step))
    return pre


def feature(story):
    n = story["n"]
    lines = ["# language: ru", f"# US-{n}. Сгенерировано docs/tools/build_docs.py из docs/tools/stories.py — правьте источник.",
             f"Функционал: US-{n} · {story['title']}",
             f"  Как {story['role']}, я хочу {story['want']}, чтобы {story['value']}.", "",
             f"  INVEST: {story['invest']}",
             f"  Потоки: " + ", ".join(f"UF-{n}.{i + 1}" for i in range(len(story["flows"]))), "",
             "  Правила из кода (app/src/main/java/ru/lanwash/…; «сервер:» — LanWash-Backend):"]
    lines += [f"    • {r}" for r in story["rules"]]
    for i, (name, body) in enumerate(story["scenarios"]):
        lines += ["", "  @happy-path" if i == 0 else "  @alternative", f"  Сценарий: {name}"]
        lines += [step.rstrip() for step in body.strip("\n").splitlines()]
    return "\n".join(lines) + "\n"


def with_note(body, pre):
    """Заметка с предусловиями сразу после первого start — до него PlantUML её не рисует."""
    return body.replace("start\n", "start\nfloating note left: **Предусловия**\\n" + pre + "\n", 1)


def puml(story, index, slug, body):
    n = story["n"]
    name = f"UF-{n}.{index}-{slug}"
    pre = "\\n".join(f"• {p}" for p in preconditions(story)) if index == 1 else "см. US-%d" % n
    text = f"""@startuml {name}
' Сгенерировано docs/tools/build_docs.py из docs/tools/stories.py — правьте источник.
{STYLE}
title UF-{n}.{index} · {story['title']}
{with_note(body.strip(), pre)}
@enduml
"""
    return name, text


def main():
    check_refs()
    for d in (US_DIR, UF_DIR):
        if os.path.isdir(d):
            shutil.rmtree(d)
        os.makedirs(d)
    rows = []
    for s in STORIES:
        n = s["n"]
        us_file = f"US-{n}-{s['slug']}.feature"
        with open(os.path.join(US_DIR, us_file), "w", encoding="utf-8") as f:
            f.write(feature(s))
        flows = []
        for i, (slug, body) in enumerate(s["flows"], start=1):
            name, text = puml(s, i, slug, body)
            with open(os.path.join(UF_DIR, name + ".puml"), "w", encoding="utf-8") as f:
                f.write(text)
            flows.append(name)
        rows.append((s, us_file, flows))

    if shutil.which("plantuml"):
        subprocess.run(["plantuml", "-tpng", "-charset", "UTF-8", os.path.join(UF_DIR, "*.puml")], check=True)
    else:
        print("plantuml не найден — .png не обновлены", file=sys.stderr)

    out = ["# Трассировка требований", "",
           "US → критерии приёмки → UF → экран/класс в коде → тип проверки. Пути — от `app/src/main/java/ru/lanwash/`,",
           "если не указано иное. Таблица генерируется `docs/tools/build_docs.py` — не правьте её вручную.", "",
           "| US | История | Критерии приёмки (сценарии Gherkin) | User flow | Экран / класс | Проверка |",
           "| --- | --- | --- | --- | --- | --- |"]
    for s, us_file, flows in rows:
        scen = "<br>".join(f"{'✅' if i == 0 else '↪'} {name}" for i, (name, _) in enumerate(s["scenarios"]))
        uf = "<br>".join(f"[{f.split('-')[0]}-{f.split('-')[1]}](user-flows/{f}.png)" for f in flows)
        screens = "<br>".join(f"`{x}`" for x in s["screens"])
        out.append(f"| [US-{s['n']}](user-stories/{us_file}) | {s['title']} | {scen} | {uf} | {screens} | {s['checks']} |")
    out += ["", "✅ — основной сценарий (happy path), ↪ — альтернативные сценарии.", "",
            f"Всего: {len(rows)} историй, {sum(len(s['scenarios']) for s, _, _ in rows)} сценариев, "
            f"{sum(len(f) for _, _, f in rows)} потоков."]
    with open(os.path.join(ROOT, "docs/TRACEABILITY.md"), "w", encoding="utf-8") as f:
        f.write("\n".join(out) + "\n")
    print(f"OK: {len(rows)} US, {sum(len(f) for _, _, f in rows)} UF")


if __name__ == "__main__":
    main()
