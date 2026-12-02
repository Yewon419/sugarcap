"""iOS `Localizable.xcstrings`에서 Android `res/values*/strings.xml`을 만든다.

문구 원본은 xcstrings다(리포 CLAUDE.md). Android 리소스 이름은 식별자여야 해서
`android-strings.json`이 이름 → xcstrings 키(한국어 원문)를 잇는다. iOS에 없는 Android 전용
문구는 `android-extra-strings.json`에 언어별로 적는다. 결과 파일은 손으로 고치지 않는다.

    python tools/l10n/android_strings.py
"""

from __future__ import annotations

import json
import re
from dataclasses import dataclass
from pathlib import Path
from xml.sax.saxutils import escape

ROOT = Path(__file__).resolve().parents[2]
XCSTRINGS = ROOT / "SugarCap/Resources/Localizable.xcstrings"
MAPPING = Path(__file__).with_name("android-strings.json")
EXTRAS = Path(__file__).with_name("android-extra-strings.json")
RES = ROOT / "android/app/src/main/res"


@dataclass(frozen=True)
class Target:
    folder: str
    # 그 폴더 문구의 언어(`app_language`). 앱의 날짜·글꼴·조사가 이걸 따른다.
    tag: str


# xcstrings 언어 코드 → values 폴더. 한국어가 기본(iOS 개발 언어 ko).
LOCALES: dict[str, Target] = {
    "ko": Target("values", "ko-KR"),
    "en": Target("values-en", "en"),
    "zh-Hant": Target("values-b+zh+Hant", "zh-Hant"),
}
APP_LANGUAGE = "app_language"

# %@ · %lld · %d 와 번호 붙은 %1$@ · %2$lld. %%는 글자 %.
SPECIFIER = re.compile(r"%(?:(\d+)\$)?(@|lld|ld|d)|%%")
HEADER = (
    '<?xml version="1.0" encoding="utf-8"?>\n'
    "<!-- tools/l10n/android_strings.py가 만든 파일. 고치지 말고 xcstrings·매핑을 고친 뒤 다시 만든다. -->\n"
    "<resources>\n"
)


@dataclass(frozen=True)
class Plural:
    one: str | None
    other: str


@dataclass(frozen=True)
class Entry:
    name: str
    text: str | Plural


def android_format(text: str) -> tuple[str, bool]:
    """iOS 서식 지정자를 Android 번호 서식으로 바꾼다. 두 번째 값은 서식 인자가 있는지."""
    counter = 0
    has_args = False

    def replace(match: re.Match[str]) -> str:
        nonlocal counter, has_args
        if match.group(0) == "%%":
            return "%%"
        has_args = True
        counter += 1
        index = match.group(1) or str(counter)
        kind = "s" if match.group(2) == "@" else "d"
        return f"%{index}${kind}"

    converted = SPECIFIER.sub(replace, text)
    if not has_args:
        return text, False
    # 서식 문자열 안의 홀로 선 %(예: "10%")는 %%로 적어야 글자로 나온다.
    converted = re.sub(r"%(?!\d+\$[sd]|%)", "%%", converted)
    return converted, True


def xml_value(text: str) -> tuple[str, bool]:
    formatted, has_args = android_format(text)
    value = escape(formatted)
    value = (
        value.replace("\\", "\\\\")
        .replace("\n", "\\n")
        .replace("'", "\\'")
        .replace('"', '\\"')
    )
    if value.startswith(("@", "?")):
        value = "\\" + value
    plain_percent = not has_args and "%" in text
    return value, plain_percent


def unit_value(unit: dict[str, object], name: str) -> str:
    string_unit = unit.get("stringUnit")
    if not isinstance(string_unit, dict):
        raise ValueError(f"{name}: stringUnit이 없음: {unit}")
    value = string_unit.get("value")
    if not isinstance(value, str):
        raise ValueError(f"{name}: stringUnit.value가 문자열이 아님: {string_unit}")
    return value


def localized(
    key: str, record: dict[str, object], language: str, source: str, name: str
) -> str | Plural:
    localizations = record.get("localizations", {})
    if not isinstance(localizations, dict):
        raise ValueError(f"{name}: localizations 형식이 다름")
    unit = localizations.get(language)
    if unit is None:
        if language == source:
            return key
        raise ValueError(f"{name}: '{key}'에 {language} 번역이 없음")
    if not isinstance(unit, dict):
        raise ValueError(f"{name}: {language} 항목 형식이 다름")
    variations = unit.get("variations")
    if isinstance(variations, dict):
        return plural_cases(variations, name)
    substitutions = unit.get("substitutions")
    if isinstance(substitutions, dict):
        return substituted(unit_value(unit, name), substitutions, name)
    return unit_value(unit, name)


def plural_cases(variations: dict[str, object], name: str) -> Plural:
    plural = variations.get("plural")
    if not isinstance(plural, dict):
        raise ValueError(
            f"{name}: plural이 아닌 variations는 다루지 않음: {variations}"
        )
    one = plural.get("one")
    other = plural.get("other")
    if not isinstance(other, dict):
        raise ValueError(f"{name}: plural에 other가 없음")
    return Plural(
        unit_value(one, name) if isinstance(one, dict) else None,
        unit_value(other, name),
    )


def substituted(template: str, substitutions: dict[str, object], name: str) -> Plural:
    """`%#@arg2@` 치환 하나를 수량 문구로 펼친다. Android 문구 안에는 수량 구분을 넣을 수 없다."""
    if len(substitutions) != 1:
        raise ValueError(f"{name}: 치환은 하나만 다룸: {list(substitutions)}")
    [(key, substitution)] = substitutions.items()
    if not isinstance(substitution, dict):
        raise ValueError(f"{name}: 치환 {key} 형식이 다름")
    arg_num = substitution.get("argNum")
    specifier = substitution.get("formatSpecifier")
    variations = substitution.get("variations")
    if (
        not isinstance(arg_num, int)
        or not isinstance(specifier, str)
        or not isinstance(variations, dict)
    ):
        raise ValueError(
            f"{name}: 치환 {key}에 argNum·formatSpecifier·variations가 없음"
        )
    placeholder = f"%#@{key}@"
    if placeholder not in template:
        raise ValueError(f"{name}: 문구에 {placeholder}가 없음: {template!r}")
    cases = plural_cases(variations, name)

    def fill(case: str) -> str:
        return template.replace(
            placeholder, case.replace("%arg", f"%{arg_num}${specifier}")
        )

    return Plural(fill(cases.one) if cases.one is not None else None, fill(cases.other))


def is_plural_key(record: dict[str, object]) -> bool:
    localizations = record.get("localizations", {})
    if not isinstance(localizations, dict):
        return False
    return any(
        isinstance(unit, dict) and ("variations" in unit or "substitutions" in unit)
        for unit in localizations.values()
    )


def load_entries(language: str, tag: str) -> list[Entry]:
    catalog = json.loads(XCSTRINGS.read_text(encoding="utf-8"))
    source = catalog["sourceLanguage"]
    strings: dict[str, dict[str, object]] = catalog["strings"]
    mapping: dict[str, str] = json.loads(MAPPING.read_text(encoding="utf-8"))
    extras: dict[str, dict[str, str]] = json.loads(EXTRAS.read_text(encoding="utf-8"))

    entries: list[Entry] = []
    for name, key in mapping.items():
        record = strings.get(key)
        if record is None:
            raise ValueError(f"{name}: xcstrings에 키가 없음: {key!r}")
        text = localized(key, record, language, source, name)
        if is_plural_key(record) and isinstance(text, str):
            text = Plural(None, text)
        entries.append(Entry(name, text))
    for name, texts in extras.items():
        if name in mapping:
            raise ValueError(f"{name}: 매핑과 추가 문구에 둘 다 있음")
        if language not in texts:
            raise ValueError(f"{name}: 추가 문구에 {language}가 없음")
        entries.append(Entry(name, texts[language]))
    if APP_LANGUAGE in mapping or APP_LANGUAGE in extras:
        raise ValueError(f"{APP_LANGUAGE}: 생성기가 채우는 이름이라 쓸 수 없음")
    entries.append(Entry(APP_LANGUAGE, tag))
    return entries


def render(entries: list[Entry]) -> str:
    lines = [HEADER]
    for entry in entries:
        if isinstance(entry.text, Plural):
            lines.append(f'    <plurals name="{entry.name}">\n')
            if entry.text.one is not None:
                lines.append(
                    f'        <item quantity="one">{xml_value(entry.text.one)[0]}</item>\n'
                )
            lines.append(
                f'        <item quantity="other">{xml_value(entry.text.other)[0]}</item>\n'
            )
            lines.append("    </plurals>\n")
            continue
        value, plain_percent = xml_value(entry.text)
        attribute = ' formatted="false"' if plain_percent else ""
        lines.append(f'    <string name="{entry.name}"{attribute}>{value}</string>\n')
    lines.append("</resources>\n")
    return "".join(lines)


def main() -> None:
    for language, target in LOCALES.items():
        path = RES / target.folder / "strings.xml"
        path.parent.mkdir(parents=True, exist_ok=True)
        entries = load_entries(language, target.tag)
        path.write_text(render(entries), encoding="utf-8", newline="\n")
        print(f"{path.relative_to(ROOT)}")


if __name__ == "__main__":
    main()
