"""Перевіряємо, що парсер не може «покласти» сайт деканату: паузи, ліміти, зупинка на збоях."""

from datetime import date

import pytest
import requests

from dekanat_parser import PoliteClient, SourceUnavailable, sync

OK_PAGE = "<html>За вашим запитом записів не знайдено.</html>".encode("cp1251")


class FakeClock:
    def __init__(self):
        self.now = 0.0

    def __call__(self):
        return self.now

    def sleep(self, seconds):
        self.now += seconds


class FakeResponse:
    def __init__(self, status_code=200, content=OK_PAGE):
        self.status_code = status_code
        self.content = content


class FakeSession:
    """Записує момент кожного запиту; відповідає за сценарієм (статус або виняток)."""

    def __init__(self, clock, script=None):
        self.clock = clock
        self.script = list(script or [])
        self.headers = {}
        self.calls = []

    def request(self, method, url, **kwargs):
        self.calls.append({"at": self.clock(), **kwargs})
        step = self.script.pop(0) if self.script else 200
        if isinstance(step, Exception):
            raise step
        return FakeResponse(step)


def make_client(script=None, **options):
    clock = FakeClock()
    session = FakeSession(clock, script)
    client = PoliteClient(session=session, sleep=clock.sleep, clock=clock, **options)
    return client, session


def test_requests_are_spaced_by_delay():
    client, session = make_client(delay=2.0)
    for _ in range(5):
        client.fetch("GET")
    moments = [call["at"] for call in session.calls]
    assert all(later - earlier >= 2.0 for earlier, later in zip(moments, moments[1:]))


def test_every_request_has_timeout():
    client, session = make_client(timeout=15)
    client.fetch("GET")
    assert session.calls[0]["timeout"] == 15


def test_request_limit_per_run():
    client, session = make_client(max_requests=3)
    for _ in range(3):
        client.fetch("GET")
    with pytest.raises(SourceUnavailable):
        client.fetch("GET")
    assert len(session.calls) == 3


@pytest.mark.parametrize("status", [429, 503])
def test_stops_immediately_when_site_asks_to_slow_down(status):
    client, session = make_client(script=[status])
    with pytest.raises(SourceUnavailable):
        sync(client, ["ФЕІ-11с", "ФЕІ-21с", "ФЕІ-31с"], date(2026, 12, 1), 7, buildings=set())
    assert len(session.calls) == 1


def test_stops_after_three_failures_in_a_row():
    client, session = make_client(script=[500] * 100)
    groups = [f"ФЕІ-{i}1с" for i in range(1, 10)]
    with pytest.raises(SourceUnavailable):
        sync(client, groups, date(2026, 12, 1), 7, buildings=set())
    assert len(session.calls) == 3  # не довбемо лежачий сайт усіма 9 групами


def test_timeouts_count_as_failures():
    client, session = make_client(script=[requests.Timeout()] * 10)
    with pytest.raises(SourceUnavailable):
        sync(client, ["A", "B", "C", "D"], date(2026, 12, 1), 7, buildings=set())
    assert len(session.calls) == 3


def test_single_failure_skips_group_and_continues():
    client, session = make_client(script=[500, 200, 200])
    result = sync(client, ["A", "B", "C"], date(2026, 12, 1), 7, buildings=set())
    assert len(session.calls) == 3
    assert result == {"rooms": [], "meetings": []}


def test_failure_counter_resets_after_success():
    client, session = make_client(script=[500, 500, 200, 500, 500, 200])
    sync(client, list("ABCDEF"), date(2026, 12, 1), 7, buildings=set())
    assert len(session.calls) == 6
