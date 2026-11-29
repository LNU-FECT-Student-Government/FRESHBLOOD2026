from datetime import date
from pathlib import Path

import pytest

from dekanat_parser import LayoutChanged, normalize_room, parse_group_page, sync

# Реальна сторінка групи ФЕІ-21с (24–28.11.2026) у кодуванні сайту (cp1251).
SNAPSHOT = (Path(__file__).parent / "fixtures" / "group_page.html").read_bytes().decode("cp1251")


@pytest.mark.parametrize(
    "raw, expected",
    [
        ("406/Т", ("406/Т", "Т", 4)),
        (" 1/Б", ("1/Б", "Б", None)),  # пробіл на початку, як на сайті
        ("N10/Б", ("№10/Б", "Б", None)),  # латинська N → №
        ("№5/Б", ("№5/Б", "Б", None)),  # лабораторія №5 — не те саме, що аудиторія 5/Б
        ("129а/Т", ("129а/Т", "Т", 1)),  # літера після номера
        ("", None),
        ("Спортзал", None),
    ],
)
def test_normalize_room(raw, expected):
    assert normalize_room(raw) == expected


def test_parses_real_snapshot():
    lessons = parse_group_page(SNAPSHOT)

    assert len(lessons) == 16
    rooms = {lesson["room"][0] for lesson in lessons}
    assert rooms == {"406/Т", "5/Б", "129а/Т", "305/І", "201/А", "№10/Б", "№11/Б", "218/Т", "№5/Б", "1/Б", "321/Е"}


def test_one_cell_with_several_lessons():
    """Вт 24.11, 2 пара: три збірні групи англійської в трьох різних аудиторіях."""
    lessons = [l for l in parse_group_page(SNAPSHOT) if l["date"] == date(2026, 11, 24) and l["start"] == "10:10"]
    assert sorted(l["room"][0] for l in lessons) == ["129а/Т", "406/Т", "5/Б"]
    assert all(l["title"] == "Іноземна мова (ПрС)" for l in lessons)


def test_lessons_without_room_are_skipped():
    titles = " ".join(l["title"] for l in parse_group_page(SNAPSHOT))
    assert "Основи національного спротиву" not in titles  # окремий тип запису без аудиторії
    assert "Візуалізація даних" not in titles  # заняття без room_name


def test_empty_result_page():
    assert parse_group_page("<html>За вашим запитом записів не знайдено.</html>") == []


def test_changed_layout_is_detected():
    with pytest.raises(LayoutChanged):
        parse_group_page("<html><body>Технічні роботи</body></html>")


class StaticClient:
    """Клієнт, що завжди віддає снапшот (без мережі)."""

    def fetch(self, method, params=None, form=None):
        return SNAPSHOT


def test_stream_is_not_duplicated_across_groups():
    """Лекція потоку є в розкладі кожної групи — у результаті вона має бути один раз."""
    one = sync(StaticClient(), ["ФЕІ-21с"], date(2026, 11, 24), 5, buildings=set())
    two = sync(StaticClient(), ["ФЕІ-21с", "ФЕІ-22с"], date(2026, 11, 24), 5, buildings=set())
    assert len(two["meetings"]) == len(one["meetings"])


def test_sync_is_idempotent():
    first = sync(StaticClient(), ["ФЕІ-21с"], date(2026, 11, 24), 5, buildings={"Б", "Т"})
    second = sync(StaticClient(), ["ФЕІ-21с"], date(2026, 11, 24), 5, buildings={"Б", "Т"})
    assert first == second


def test_only_faculty_buildings_and_utc_times():
    result = sync(StaticClient(), ["ФЕІ-21с"], date(2026, 11, 24), 5, buildings={"Б", "Т"})
    assert {r["building"] for r in result["rooms"]} == {"Б", "Т"}
    # 08:30 за Києвом (UTC+2 взимку) = 06:30 UTC
    lecture = next(m for m in result["meetings"] if m["sourceKey"] == "1/Б|2026-11-26|08:30")
    assert lecture["startsAt"] == "2026-11-26T06:30:00Z"
    assert lecture["endsAt"] == "2026-11-26T07:50:00Z"
