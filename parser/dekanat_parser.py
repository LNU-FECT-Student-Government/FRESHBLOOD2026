"""Парсер розкладу з dekanat.lnu.edu.ua (ПС-Розклад) для ФЕКТ.

Сайт крихкий, тому клієнт навмисно повільний: один запит за раз, пауза між запитами,
ліміт запитів на запуск і зупинка, якщо сайт почав відповідати помилками.

Результат — JSON у форматі ParsedSchedule з бекенду: {"rooms": [...], "meetings": [...]}.
"""

import argparse
import json
import os
import re
import sys
import time
from datetime import date, datetime, timedelta
from urllib.parse import urlencode
from zoneinfo import ZoneInfo

import requests
from bs4 import BeautifulSoup

URL = "https://dekanat.lnu.edu.ua/cgi-bin/timetable.cgi"
FACULTY_ID = "1005"  # Факультет електроніки та комп'ютерних технологій
KYIV = ZoneInfo("Europe/Kyiv")
ENCODING = "cp1251"  # сайт працює у windows-1251


class SourceUnavailable(Exception):
    """Сайт недоступний або просить зупинитись — синхронізацію перериваємо, старі дані лишаються."""


class LayoutChanged(Exception):
    """Сторінка не схожа на розклад — верстка змінилась."""


# ---------------------------------------------------------------- HTTP-клієнт


class PoliteClient:
    """Послідовні запити з паузою між ними, лімітом на запуск і зупинкою після серії збоїв."""

    def __init__(self, delay=2.0, timeout=15, max_requests=120, max_failures=3, session=None, sleep=time.sleep, clock=time.monotonic):
        self.delay = delay
        self.timeout = timeout
        self.max_requests = max_requests
        self.max_failures = max_failures
        self.session = session or requests.Session()
        self.session.headers["User-Agent"] = "campus-booking-parser/1.0 (student project; 1 request per few seconds)"
        self.sleep = sleep
        self.clock = clock
        self.requests_made = 0
        self.failures_in_row = 0
        self.last_request_at = None

    def fetch(self, method, params=None, form=None):
        if self.requests_made >= self.max_requests:
            raise SourceUnavailable(f"Досягнуто ліміт {self.max_requests} запитів за запуск")

        if self.last_request_at is not None:
            wait = self.delay - (self.clock() - self.last_request_at)
            if wait > 0:
                self.sleep(wait)

        self.requests_made += 1
        try:
            response = self.session.request(
                method,
                URL,
                params=urlencode(params or {}, encoding=ENCODING),
                data=urlencode(form, encoding=ENCODING) if form else None,
                headers={"Content-Type": "application/x-www-form-urlencoded"} if form else None,
                timeout=self.timeout,
            )
        except requests.RequestException as error:
            return self._fail(f"Мережева помилка: {error}")
        finally:
            self.last_request_at = self.clock()

        # Сайт прямо просить зачекати — одразу зупиняємось.
        if response.status_code in (429, 503):
            raise SourceUnavailable(f"Сайт відповів {response.status_code}, зупиняємось")
        if response.status_code >= 500:
            return self._fail(f"Сайт відповів {response.status_code}")

        self.failures_in_row = 0
        return response.content.decode(ENCODING, errors="replace")

    def _fail(self, message):
        self.failures_in_row += 1
        if self.failures_in_row >= self.max_failures:
            raise SourceUnavailable(f"{message}. {self.failures_in_row} збої поспіль — зупиняємось")
        return None


# ---------------------------------------------------------------- Парсинг


def normalize_room(raw):
    """' 1/Б' → '1/Б', 'N10/Б' → '№10/Б'. Повертає (код, корпус, поверх) або None."""
    code = re.sub(r"\s+", "", raw or "")
    code = re.sub(r"^[NН№]", "№", code)
    match = re.fullmatch(r"(№?)(\d+)([а-яіїє]?)/([А-ЯІЇЄ])", code)
    if not match:
        return None
    number, building = match.group(2), match.group(4)
    floor = int(number[0]) if len(number) >= 3 and not match.group(1) else None
    return code, building, floor


def parse_group_page(html):
    """Сторінка розкладу групи → список занять, що займають аудиторію."""
    if "За вашим запитом записів не знайдено" in html:
        return []
    soup = BeautifulSoup(html, "html.parser")
    days = [h4 for h4 in soup.find_all("h4") if re.match(r"\d{2}\.\d{2}\.\d{4}", h4.get_text(strip=True))]
    if not days and "rozklad-cell-text" not in html:
        raise LayoutChanged("На сторінці немає ні розкладу, ні повідомлення «записів не знайдено»")

    lessons = []
    for h4 in days:
        day = datetime.strptime(h4.get_text(strip=True)[:10], "%d.%m.%Y").date()
        table = h4.find_next("table")
        for row in table.find_all("tr"):
            cells = row.find_all("td")
            if len(cells) < 3:
                continue
            times = re.findall(r"\d{2}:\d{2}", cells[1].get_text(" "))
            if len(times) != 2:
                continue
            # Одна клітинка може містити кілька занять (підгрупи, збірні групи): нове заняття починається з p_name.
            current = None
            for span in cells[2].find_all("span"):
                kind = (span.get("class") or [""])[0]
                text = " ".join(span.get_text().split())
                if kind == "p_name":
                    current = {"subject": text, "type": "", "room": None}
                    lessons.append((day, times, current))
                elif current and kind == "p_type_name":
                    current["type"] = text
                elif current and kind == "room_name":
                    current["room"] = text

    result = []
    for day, (start, end), lesson in lessons:
        room = normalize_room(lesson["room"])
        if not room:
            continue  # без аудиторії (напр. «Основи національного спротиву») — нічого не займає
        result.append({"date": day, "start": start, "end": end, "room": room, "title": f"{lesson['subject']} ({lesson['type']})".replace(" ()", "")})
    return result


def to_instant(day, hhmm):
    local = datetime.combine(day, datetime.strptime(hhmm, "%H:%M").time(), tzinfo=KYIV)
    return local.astimezone(ZoneInfo("UTC")).strftime("%Y-%m-%dT%H:%M:%SZ")


# ---------------------------------------------------------------- Синхронізація


def fetch_groups(client, prefix):
    raw = client.fetch("GET", params={"n": "701", "lev": "142", "faculty": FACULTY_ID, "course": "0", "query": prefix})
    if raw is None:
        raise SourceUnavailable("Не вдалось отримати список груп")
    try:
        suggestions = json.loads(raw)["suggestions"]
    except (ValueError, KeyError) as error:
        raise LayoutChanged(f"Список груп має неочікуваний формат: {error}") from error
    return sorted(g for g in suggestions if g.upper().startswith(prefix.upper()))


def sync(client, groups, start, days, buildings, progress=None):
    """progress(done, group) викликається перед кожною групою; щоб зупинити синхронізацію, він може кинути виняток."""
    sdate, edate = start.strftime("%d.%m.%Y"), (start + timedelta(days=days - 1)).strftime("%d.%m.%Y")
    rooms, meetings = {}, {}

    for done, group in enumerate(groups):
        if progress:
            progress(done, group)
        html = client.fetch("POST", params={"n": "700"}, form={"faculty": FACULTY_ID, "teacher": "", "course": "0", "group": group, "sdate": sdate, "edate": edate, "n": "700"})
        if html is None:
            print(f"  {group}: пропущено (помилка)", file=sys.stderr)
            continue
        found = parse_group_page(html)
        print(f"  {group}: {len(found)} занять", file=sys.stderr)

        for lesson in found:
            code, building, floor = lesson["room"]
            if buildings and building not in buildings:
                continue
            rooms[code] = {"sourceKey": code, "name": code, "building": building, "floor": floor}
            # Потік бачать усі його групи — одна аудиторія в один час = одне заняття.
            key = f"{code}|{lesson['date'].isoformat()}|{lesson['start']}"
            meeting = meetings.setdefault(
                key,
                {
                    "sourceKey": key,
                    "roomSourceKey": code,
                    "startsAt": to_instant(lesson["date"], lesson["start"]),
                    "endsAt": to_instant(lesson["date"], lesson["end"]),
                    "weekType": "BOTH",  # дати конкретні, чисельник/знаменник уже враховано сайтом
                    "title": lesson["title"],
                },
            )
            if lesson["title"] not in meeting["title"]:
                meeting["title"] += f" / {lesson['title']}"

    return {"rooms": sorted(rooms.values(), key=lambda r: r["name"]), "meetings": sorted(meetings.values(), key=lambda m: m["sourceKey"])}


def save_json(result, path):
    """Пишемо через тимчасовий файл, щоб не лишити напівзаписаний JSON."""
    tmp = f"{path}.tmp"
    with open(tmp, "w", encoding="utf-8") as f:
        json.dump(result, f, ensure_ascii=False, indent=2)
    os.replace(tmp, path)


def main():
    parser = argparse.ArgumentParser(description="Обережний парсер розкладу ФЕКТ з dekanat.lnu.edu.ua")
    parser.add_argument("--out", default="schedule.json")
    parser.add_argument("--days", type=int, default=14, help="на скільки днів уперед брати розклад")
    parser.add_argument("--delay", type=float, default=2.0, help="мінімальна пауза між запитами, с (не менше 1)")
    parser.add_argument("--prefix", default="ФЕ", help="префікс груп факультету")
    parser.add_argument("--groups", help="конкретні групи через кому (тоді список груп не запитуємо)")
    parser.add_argument("--max-groups", type=int, help="обмежити кількість груп (для перевірки)")
    parser.add_argument("--buildings", default="Б,Т", help="корпуси факультету; порожньо — усі")
    args = parser.parse_args()

    client = PoliteClient(delay=max(args.delay, 1.0))
    try:
        groups = args.groups.split(",") if args.groups else fetch_groups(client, args.prefix)
        groups = groups[: args.max_groups] if args.max_groups else groups
        print(f"Груп: {len(groups)}, запитів буде ~{len(groups) + (0 if args.groups else 1)}", file=sys.stderr)
        result = sync(client, groups, date.today(), args.days, set(filter(None, args.buildings.split(","))))
    except (SourceUnavailable, LayoutChanged) as error:
        print(f"Синхронізацію перервано: {error}. Попередній {args.out} не змінено.", file=sys.stderr)
        return 1

    save_json(result, args.out)
    print(f"Готово: {len(result['rooms'])} аудиторій, {len(result['meetings'])} занять, {client.requests_made} запитів → {args.out}", file=sys.stderr)
    return 0


if __name__ == "__main__":
    sys.exit(main())
