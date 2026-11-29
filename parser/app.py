"""HTTP-обгортка над парсером: запустити, дивитись прогрес, зупинити.

    uvicorn app:app --port 8001

Після успішного запуску результат зберігається в schedule.json і відправляється POST-ом на WEBHOOK_URL (з .env).
"""

import os
import threading
from datetime import date, datetime, timezone

import requests
from dotenv import load_dotenv
from fastapi import FastAPI, HTTPException

from dekanat_parser import LayoutChanged, PoliteClient, SourceUnavailable, fetch_groups, save_json, sync

load_dotenv()

WEBHOOK_URL = os.getenv("WEBHOOK_URL", "")
WEBHOOK_TOKEN = os.getenv("WEBHOOK_TOKEN", "")
OUT_FILE = os.getenv("OUT_FILE", "schedule.json")

app = FastAPI(title="Dekanat parser")

_lock = threading.Lock()
_stop = threading.Event()
_state = {"status": "idle"}


class Stopped(Exception):
    pass


def _now():
    return datetime.now(timezone.utc).isoformat(timespec="seconds")


def _update(**fields):
    with _lock:
        _state.update(fields)


def make_client():
    return PoliteClient(delay=2.0)


def post_webhook(result):
    response = requests.post(WEBHOOK_URL, json=result, headers={"X-Parser-Token": WEBHOOK_TOKEN}, timeout=30)
    response.raise_for_status()
    return response.status_code


def _run(days, max_groups):
    client = make_client()

    def progress(done, group):
        if _stop.is_set():
            raise Stopped()
        _update(groupsDone=done, currentGroup=group, requestsMade=client.requests_made)

    try:
        groups = fetch_groups(client, "ФЕ")[:max_groups]
        _update(groupsTotal=len(groups), requestsMade=client.requests_made)
        result = sync(client, groups, date.today(), days, {"Б", "Т"}, progress=progress)
        save_json(result, OUT_FILE)
        _update(groupsDone=len(groups), currentGroup=None, requestsMade=client.requests_made, rooms=len(result["rooms"]), meetings=len(result["meetings"]))

        if WEBHOOK_URL:
            try:
                _update(webhook=f"HTTP {post_webhook(result)}")
            except requests.RequestException as error:
                message = f"помилка вебхука: {error}"
                _update(status="failed", webhook=message, error=message, finishedAt=_now())
                return
        _update(status="done", finishedAt=_now())
    except Stopped:
        _update(status="stopped", currentGroup=None, requestsMade=client.requests_made, finishedAt=_now())
    except (SourceUnavailable, LayoutChanged) as error:
        _update(status="failed", error=str(error), requestsMade=client.requests_made, finishedAt=_now())
    except Exception as error:  # noqa: BLE001 — будь-яка інша помилка не має вбити сервіс
        _update(status="failed", error=f"{type(error).__name__}: {error}", finishedAt=_now())


@app.get("/health")
def health():
    return {"status": "UP"}


@app.get("/status")
def status():
    with _lock:
        return dict(_state)


@app.post("/run")
def run(days: int = 14, max_groups: int | None = None):
    with _lock:
        if _state["status"] in ("running", "stopping"):
            raise HTTPException(409, "Парсер уже працює")
        _stop.clear()
        _state.clear()
        _state.update(status="running", startedAt=_now(), finishedAt=None, groupsTotal=None, groupsDone=0, currentGroup=None, requestsMade=0, rooms=None, meetings=None, error=None, webhook=None)
    threading.Thread(target=_run, args=(days, max_groups), daemon=True).start()
    return status()


@app.post("/stop")
def stop():
    with _lock:
        if _state["status"] != "running":
            raise HTTPException(409, "Парсер не запущений")
        _state["status"] = "stopping"
    # Зупинка — перед наступною групою, тобто не пізніше ніж через один запит.
    _stop.set()
    return status()
