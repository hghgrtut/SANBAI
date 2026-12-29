# SANBAI Team — сервер синхронизации (этап 1): развёртывание

Сервер принимает тренировки, отрезки, вес и исходные файлы FIT/CSV/FITPACK, отдаёт данные
спортсмену и привязанным к нему тренерам (read-only для тренера). Один сервер = один клуб.
Клиент работает offline-first; удаления на этапе 1 локальные и между устройствами не
синхронизируются.

Реализация: Kotlin/JVM 21, Ktor 3 (CIO), SQLite (`sqlite-jdbc`), bcrypt, Logback.
Сборка — Gradle `application` (`installDist`), без fat JAR. Общий контракт DTO лежит в
`core:sync-api`, сервер — в `server`.

## 1. Что понадобится

- Linux-ноутбук.
- JDK 21 для сборки (или собрать на машине разработчика и принести готовый `installDist`).
  Для запуска достаточно JRE 21.
- Tailscale с включённым Funnel для публичного HTTPS-доступа из интернета.
- Для скриптов: `bash`, `curl`, `python3` (стандартная библиотека, без сторонних пакетов).

## 2. Сборка

Из корня репозитория:

```bash
./gradlew :core:sync-api:jvmTest :server:test
./gradlew :server:installDist
```

Готовый дистрибутив:

```text
server/build/install/sanbai-server/
├── bin/sanbai-server
└── lib/*.jar
```

Запуск локально для проверки:

```bash
SANBAI_DATA_DIR=./sanbai-data \
SANBAI_HOST=127.0.0.1 \
SANBAI_PORT=8080 \
server/build/install/sanbai-server/bin/sanbai-server
```

В другом терминале:

```bash
curl -fsS http://127.0.0.1:8080/health
# {"status":"ok"}
```

## 3. Переменные окружения

| Переменная | По умолчанию | Назначение |
|---|---|---|
| `SANBAI_HOST` | `127.0.0.1` | адрес прослушивания; наружу не открывать, использовать туннель |
| `SANBAI_PORT` | `8080` | локальный порт HTTP |
| `SANBAI_DATA_DIR` | `sanbai-data` | каталог данных: `sanbai.db`, `sanbai.db-wal`, `sanbai.db-shm`, `files/` |
| `SANBAI_MAX_PUSH_BYTES` | `33554432` (32 МиБ) | максимальный размер тела запроса; больше — `413 payload_too_large` |
| `SANBAI_BCRYPT_COST` | `12` | стоимость bcrypt, допустимо `4..16` (меньше — только для тестов) |

Сервер сам создаёт каталог данных и применяет миграции SQLite при старте. Файлы исходников
хранятся в `files/<sha256>`; имя файла клиента не используется. Старые файлы после замены
остаются сиротами (автоочистки на этапе 1 нет).

## 4. Установка на Linux (systemd)

Пример ниже использует `/opt/sanbai` для программы и `/var/lib/sanbai` для данных.
Подставьте своего пользователя/пути при необходимости.

```bash
sudo useradd --system --home /var/lib/sanbai --shell /usr/sbin/nologin sanbai
sudo mkdir -p /opt/sanbai /var/lib/sanbai
sudo cp -a server/build/install/sanbai-server/. /opt/sanbai/
sudo mkdir -p /etc/sanbai
sudo tee /etc/sanbai/server.env >/dev/null <<'EOF'
SANBAI_HOST=127.0.0.1
SANBAI_PORT=8080
SANBAI_DATA_DIR=/var/lib/sanbai
SANBAI_MAX_PUSH_BYTES=33554432
SANBAI_BCRYPT_COST=12
EOF
sudo chown -R sanbai:sanbai /var/lib/sanbai
sudo chown root:root /etc/sanbai/server.env
sudo chmod 600 /etc/sanbai/server.env
```

Проверьте, что `java` версии 21 доступна сервисному пользователю (например,
`java -version` или укажите полный путь в `Environment=JAVA_HOME=...`).

`/etc/systemd/system/sanbai.service`:

```ini
[Unit]
Description=SANBAI Team sync server
After=network-online.target
Wants=network-online.target

[Service]
Type=simple
User=sanbai
Group=sanbai
WorkingDirectory=/var/lib/sanbai
EnvironmentFile=/etc/sanbai/server.env
ExecStart=/opt/sanbai/bin/sanbai-server
Restart=on-failure
RestartSec=3
NoNewPrivileges=true
PrivateTmp=true
ProtectSystem=strict
ProtectHome=true
ReadWritePaths=/var/lib/sanbai

[Install]
WantedBy=multi-user.target
```

Запуск и проверка:

```bash
sudo systemctl daemon-reload
sudo systemctl enable --now sanbai
sudo systemctl status sanbai --no-pager
curl -fsS http://127.0.0.1:8080/health
sudo journalctl -u sanbai -n 100 --no-pager
```

Логи идут в stdout/journald, стектрейсы исключений не отдаются клиенту (только JSON
`{"error":"internal_error","message":"Internal server error"}`).

## 5. Публикация через Tailscale Funnel

Сервер слушает только `127.0.0.1`. Наружу его публикует Tailscale Funnel по HTTPS.

```bash
# на машине-сервере
sudo tailscale up
sudo tailscale funnel --bg 8080
sudo tailscale funnel status
```

Команда покажет публичный URL вида `https://<имя-узла>.<tailnet>.ts.net`.
Проверка снаружи (с телефона/другой сети):

```bash
curl -fsS https://<имя-узла>.<tailnet>.ts.net/health
```

Важно:

- HTTPS/Funnel должны быть разрешены в админке tailnet (и включён HTTPS-сертификат для
  tailnet). Если `tailscale funnel` ругается на права/недоступную функцию — проверьте
  `tailscale status`, настройки DNS/HTTPS и ACL в консоли Tailscale.
- Порт `8080` в примере — локальный; Funnel проксирует его на HTTPS 443.
- Не открывайте `8080` на роутере напрямую: без TLS токены и пароли пойдут открытым текстом.
- Если Funnel недоступен в вашей сети/тарифе, это инфраструктурный блокер: код сервера не
  зависит от способа туннеля. Можно использовать другой HTTPS-туннель/reverse proxy с TLS
  перед `127.0.0.1:8080`, но это отдельная настройка.

## 6. Smoke-проверка

```bash
SANBAI_URL=https://<имя-узла>.<tailnet>.ts.net scripts/backend/smoke.sh
```

Скрипт создаёт двух пользователей (спортсмена и тренера), привязывает спортсмена
к тренеру, делает push с весом, тренировкой и файлом, проверяет pull и скачивание файла,
затем проверяет logout. Для локальной проверки: `SANBAI_URL=http://127.0.0.1:8080`.

Учтите: endpoint удаления пользователей нет, поэтому `smoke_athlete_*` и
`smoke_trainer_*` остаются в БД после каждого прогона. На боевом инстансе запускайте
скрипт редко (действует rate limit на `/auth/register`) либо используйте отдельный
инстанс со своим `SANBAI_DATA_DIR`; при необходимости удалите тестовые аккаунты вручную.

## 7. Резервное копирование

Скрипт делает согласованный online-снимок SQLite через `sqlite3.backup` (Python) и копию
каталога `files/`:

```bash
sudo -u sanbai SANBAI_DATA_DIR=/var/lib/sanbai BACKUP_DIR=/var/backups/sanbai \
  scripts/backend/backup.sh
```

Результат — каталог `/var/backups/sanbai/sanbai-YYYYmmdd-HHMMSS` с `sanbai.db`, `files/`,
`manifest.txt` и `SHA256SUMS` (если есть `sha256sum`). Порядок «сначала снимок БД, потом
файлы» выбран намеренно: сервер записывает файл на диск до коммита транзакции, а файлы не
удаляет, поэтому копия `files/` после снимка содержит все файлы, на которые ссылается БД.

Пример cron (ежедневно в 03:30, хранение 14 дней):

```cron
30 3 * * * sanbai SANBAI_DATA_DIR=/var/lib/sanbai BACKUP_DIR=/var/backups/sanbai /opt/sanbai-backup.sh >> /var/log/sanbai-backup.log 2>&1
```

Скопируйте `scripts/backend/backup.sh` в `/opt/sanbai-backup.sh` и не забудьте
`chmod +x`. Ротацию можно делать так:

```bash
find /var/backups/sanbai -mindepth 1 -maxdepth 1 -type d -name 'sanbai-*' -mtime +14 -exec rm -rf {} +
```

### Восстановление

1. Остановите сервис: `sudo systemctl stop sanbai`.
2. Сохраните текущий каталог данных на всякий случай.
3. Скопируйте `sanbai.db` и `files/` из выбранной копии в `/var/lib/sanbai/`.
4. Удалите старые `sanbai.db-wal` и `sanbai.db-shm` из `/var/lib/sanbai/` (они относятся к
   старой БД; SQLite пересоздаст их при старте).
5. Выставьте владельца: `sudo chown -R sanbai:sanbai /var/lib/sanbai`.
6. Запустите сервис: `sudo systemctl start sanbai`, проверьте `/health` и smoke-скрипт.

## 8. Обновление сервера

```bash
./gradlew :core:sync-api:jvmTest :server:test
./gradlew :server:installDist
# сделать резервную копию
sudo systemctl stop sanbai
sudo rm -rf /opt/sanbai/*
sudo cp -a server/build/install/sanbai-server/. /opt/sanbai/
sudo systemctl start sanbai
```

Миграции схемы применяются автоматически при старте и идемпотентны (`PRAGMA user_version`).
Перед обновлением всегда делайте резервную копию.

## 9. Кратко об API (этап 1)

Базовый путь `/api/v1`, ошибки — JSON `{"error":"код","message":"..."}`. Инварианты
контракта и границы ответственности клиента/бэкенда описаны в
[`SYNC_CONTRACT.md`](SYNC_CONTRACT.md); коды ошибок лежат в `ApiErrorCodes` из
`:core:sync-api`.

| Метод | Путь | Аутентификация | Назначение |
|---|---|---|---|
| `GET` | `/health` | нет | проверка живости |
| `POST` | `/auth/register` | нет | регистрация (`username`, `password`) → `token`, `me` |
| `POST` | `/auth/login` | нет | вход → новый `token`, `me` |
| `POST` | `/auth/logout` | Bearer | удалить текущую сессию |
| `GET` | `/me` | Bearer | `userId`, `username`, `inviteCode` |
| `POST` | `/links` | Bearer | спортсмен вводит `inviteCode` тренера |
| `POST` | `/sync/push` | Bearer | атомарный upsert спортсменов, веса, тренировок, отрезков и файла |
| `GET` | `/sync/pull?since=N` | Bearer | данные с `revision > N` для себя и привязанных тренеру спортсменов |
| `GET` | `/files/{trainingId}` | Bearer | исходный файл тренировки (владелец или привязанный тренер; иначе `404`) |

Особенности этапа 1:

- `username`: 3–32 символа `[a-z0-9_-]` после приведения к нижнему регистру; пароль: 8–72
  байта UTF-8; bcrypt cost 12.
- `type` тренировки — одно из значений `SyncTrainingType` (совпадает с клиентским
  `TrainingPieceType`); ID спортсменов и тренировок нормализуются к нижнему регистру.
- `/auth/register`, `/auth/login` и `/links` ограничены по частоте (по умолчанию 10 запросов
  в минуту на IP+логин, 100 запросов в минуту на IP для register/login и 10 запросов в минуту
  на аккаунт для `/links`), при превышении — `429 too_many_requests`. Заголовки
  `X-Forwarded-For` не доверяются: ключ берётся из адреса TCP-соединения.
- Ответы `/api/v1` содержат `Cache-Control: no-store`; неизвестные маршруты и методы
  возвращают JSON-ошибку.
- Bearer-токен — 32 случайных байта; в БД хранится только SHA-256 токена. Сессия не имеет
  срока жизни и удаляется только при logout/удалении пользователя.
- Код тренера — 10 символов без `0/O/1/I`; регистр и разделители при вводе игнорируются.
- При новой привязке все строки спортсмена получают новый `server_revision`, чтобы тренер с
  уже большим курсором получил ранее загруженные данные.
- Push выполняется одной транзакцией: ошибка в любой строке откатывает весь запрос.
  Чужие ID → `403`, неизвестный спортсмен → `400 unknown_athlete`.
- `sourceFileBase64` передаётся только в push; pull возвращает `sourceFileSha256` и
  `sourceFileSizeBytes`. Если у существующей тренировки в push нет base64, файл и его
  метаданные сохраняются.
- Удаления, PB, фильтры и настройки в этапе 1 не синхронизируются.

## 10. Частые проблемы

| Симптом | Что проверить |
|---|---|
| `systemctl status` показывает `failed` | `journalctl -u sanbai -n 200`; чаще всего нет Java 21, нет прав на `/var/lib/sanbai` или занят порт |
| `curl 127.0.0.1:8080/health` не отвечает | сервис запущен? `ss -ltnp | grep 8080`; совпадает ли `SANBAI_PORT` |
| Funnel отдаёт ошибку/недоступен | `sudo tailscale funnel status`, `tailscale status`, HTTPS/Funnel в админке tailnet |
| Клиент получает `413 payload_too_large` | увеличьте `SANBAI_MAX_PUSH_BYTES` (в разумных пределах) и перезапустите сервис |
| `database is locked` | не должно случаться при одном процессе; проверьте, не запущено ли два экземпляра на одном `SANBAI_DATA_DIR` |
| После восстановления нет данных/файлов | проверьте владельца `/var/lib/sanbai`, удалены ли старые `-wal`/`-shm`, совпадают ли `sanbai.db` и `files/` из одной копии |
