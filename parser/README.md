# Парсер розкладу деканату

Забирає розклад груп ФЕКТ з https://dekanat.lnu.edu.ua/cgi-bin/timetable.cgi і зберігає аудиторії та заняття в `schedule.json` у форматі `ParsedSchedule` бекенду (`rooms` + `meetings`).

## Запуск

```sh
python -m venv .venv
.venv/Scripts/pip install -r requirements.txt   # Linux/macOS: .venv/bin/pip
.venv/Scripts/python dekanat_parser.py --out schedule.json
```

Корисні параметри: `--days 14` (на скільки днів уперед), `--groups ФЕІ-21с,ФЕП-21с` (лише ці групи), `--max-groups 2` (для швидкої перевірки), `--buildings Б,Т` (корпуси факультету).

## API (FastAPI)

```sh
cp .env.example .env    # WEBHOOK_URL — куди відправити готовий розклад
.venv/Scripts/python -m uvicorn app:app --port 8001
```

- `POST /run?days=14&max_groups=2` — запустити (409, якщо вже працює);
- `GET /status` — прогрес: `groupsDone / groupsTotal`, `currentGroup`, `requestsMade`, результат, помилка, відповідь вебхука;
- `POST /stop` — зупинити (спрацює перед наступною групою);
- `GET /health`.

Після успішного запуску результат зберігається в `schedule.json` і відправляється `POST`-ом (JSON `{"rooms": [...], "meetings": [...]}`) на `WEBHOOK_URL`. Для інтеграції задай однаковий `PARSER_WEBHOOK_SECRET` у кореневому `.env` та сервісах parser/backend; парсер надішле його в заголовку `X-Parser-Token`. Мінімальна довжина секрету — 32 символи. HTTP-помилка вебхука записується в `webhook` та `error` у `/status`, запуск отримує статус `failed`. Документація — `http://localhost:8001/docs`.

## Щоб не покласти сайт

- запити йдуть по одному, пауза між ними не менше 2 с (`--delay`, мінімум 1 с);
- таймаут 15 с на запит;
- не більше 120 запитів за запуск;
- 429 або 503 — одразу зупинка; три помилки поспіль — зупинка;
- якщо верстка змінилась або запуск перервано, попередній `schedule.json` не перезаписується.

Повний запуск: 1 запит за списком груп + 1 запит на групу (≈ 65 груп ФЕКТ), тобто близько 2–3 хвилин. Запускати не частіше ніж раз на 15 хвилин.

## Тести

```sh
.venv/Scripts/python -m pytest
```

Тести не ходять у мережу. Вони перевіряють парсинг реального снапшота сторінки (`tests/fixtures`), нормалізацію кодів аудиторій (`N10/Б` → `№10/Б`), ідемпотентність, а також паузи, ліміт запитів і зупинку на збоях.
