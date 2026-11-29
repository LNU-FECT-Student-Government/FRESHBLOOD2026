"""API парсера: запуск, прогрес, зупинка, вебхук. Мережа і сайт підмінені."""

import json
import time

import pytest
from fastapi.testclient import TestClient

import app as parser_app
from dekanat_parser import PoliteClient

GROUPS_JSON = json.dumps({"suggestions": [f"ФЕІ-{i}1с" for i in range(1, 31)]}, ensure_ascii=False).encode("cp1251")
EMPTY_PAGE = "<html>За вашим запитом записів не знайдено.</html>".encode("cp1251")


class FakeResponse:
    def __init__(self, content):
        self.status_code = 200
        self.content = content


class SlowSession:
    """Кожен запит триває `pause` секунд — щоб встигнути натиснути «стоп»."""

    def __init__(self, pause):
        self.pause = pause
        self.headers = {}
        self.calls = 0

    def request(self, method, url, **kwargs):
        self.calls += 1
        time.sleep(self.pause)
        return FakeResponse(GROUPS_JSON if "701" in kwargs["params"] else EMPTY_PAGE)


@pytest.fixture
def api(monkeypatch, tmp_path):
    session = SlowSession(pause=0.0)
    monkeypatch.setattr(parser_app, "make_client", lambda: PoliteClient(delay=0, session=session))
    monkeypatch.setattr(parser_app, "OUT_FILE", str(tmp_path / "schedule.json"))
    monkeypatch.setattr(parser_app, "WEBHOOK_URL", "")
    parser_app._state.clear()
    parser_app._state["status"] = "idle"
    return TestClient(parser_app.app), session


def wait_finished(client, timeout=5):
    deadline = time.time() + timeout
    while time.time() < deadline:
        state = client.get("/status").json()
        if state["status"] not in ("running", "stopping"):
            return state
        time.sleep(0.02)
    raise AssertionError("парсер не завершився вчасно")


def test_full_run_saves_file_and_calls_webhook(api, monkeypatch, tmp_path):
    client, session = api
    sent = []
    monkeypatch.setattr(parser_app, "WEBHOOK_URL", "http://backend/hook")
    monkeypatch.setattr(parser_app, "post_webhook", lambda result: sent.append(result) or 200)

    assert client.post("/run", params={"max_groups": 3}).json()["status"] == "running"
    state = wait_finished(client)

    assert state["status"] == "done"
    assert state["groupsTotal"] == 3 and state["groupsDone"] == 3
    assert state["webhook"] == "HTTP 200"
    assert sent == [{"rooms": [], "meetings": []}]
    assert (tmp_path / "schedule.json").exists()
    assert session.calls == 4  # список груп + 3 групи


def test_webhook_sends_shared_token(api, monkeypatch):
    client, _ = api
    seen = {}

    class Response:
        status_code = 200

        def raise_for_status(self):
            pass

    def post(url, **kwargs):
        seen["url"] = url
        seen.update(kwargs)
        return Response()

    monkeypatch.setattr(parser_app, "WEBHOOK_URL", "http://backend/api/schedule/import")
    monkeypatch.setattr(parser_app, "WEBHOOK_TOKEN", "shared-parser-secret")
    monkeypatch.setattr(parser_app.requests, "post", post)

    assert parser_app.post_webhook({"rooms": [], "meetings": []}) == 200
    assert seen["headers"] == {"X-Parser-Token": "shared-parser-secret"}
    assert seen["json"] == {"rooms": [], "meetings": []}


def test_run_fails_when_backend_rejects_webhook(api, monkeypatch):
    client, _ = api

    def reject(_result):
        raise parser_app.requests.HTTPError("backend unavailable")

    monkeypatch.setattr(parser_app, "WEBHOOK_URL", "http://backend/api/schedule/import")
    monkeypatch.setattr(parser_app, "post_webhook", reject)
    client.post("/run", params={"max_groups": 1})

    state = wait_finished(client)
    assert state["status"] == "failed"
    assert "backend unavailable" in state["webhook"]


def test_stop_interrupts_run(api):
    client, session = api
    session.pause = 0.05

    client.post("/run")
    time.sleep(0.2)
    assert client.post("/stop").json()["status"] == "stopping"
    state = wait_finished(client)

    assert state["status"] == "stopped"
    assert session.calls < 31  # не дійшли до кінця 30 груп


def test_cannot_start_twice(api):
    client, session = api
    session.pause = 0.05
    client.post("/run")
    assert client.post("/run").status_code == 409
    client.post("/stop")
    wait_finished(client)


def test_stop_when_idle_is_rejected(api):
    client, _ = api
    assert client.post("/stop").status_code == 409
