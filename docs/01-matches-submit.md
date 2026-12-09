# Activity Diagram: `POST /api/v1/matches/submit`

Діаграма показує успішний сценарій і помилкові гілки, які мають HTTP-контракт: авторизацію, перевірку стану ростеру, розрахунок рейтингу, архівацію, транзакційний запис і компенсаційне розархівування.

![Activity diagram for match submission](01-matches-submit.png)

## Код діаграми

```mermaid
flowchart LR
    subgraph SPA["Frontend SPA"]
        direction TB
        start([Гравець надсилає результат]) --> prepare["Зібрати статистику, Bearer token<br/>і _links.submit_match"]
        prepare --> submit["POST /api/v1/matches/submit"]
        result{{"Відповідь Analytics"}}
        successUI["Показати результат<br/>оновити ростер"]
        conflictUI["Показати: матч уже подано"]
        errorUI["Показати помилку"]
        done([Завершити])
        submit --> result
        result -->|"200: matchId, deltaRR, tierStatus"| successUI --> done
        result -->|409| conflictUI --> done
        result -->|"400 / 401 / 403 / 500 / 502 / 503"| errorUI --> done
    end

    subgraph MA["match-analytics-service"]
        direction TB
        controller["MatchController: прийняти запит"] --> header{{"Заголовок Bearer присутній?"}}
        missingAuth["401 MISSING_TOKEN"]
        header -->|Ні| missingAuth --> result
        header -->|Так| getRoster["GET /api/v1/rosters/{id}<br/>передати Authorization"]
        getRoster --> rosterReply{{"Відповідь GET ростеру"}}
        rosterReply -->|"200: статус ростеру"| status{{"Статус ростеру?"}}
        rosterReply -->|404| rosterMissing["400 ROSTER_NOT_FOUND"]
        rosterReply -->|401| invalidToken["401 UNAUTHORIZED"]
        rosterReply -->|403| forbiddenRead["403 FORBIDDEN"]
        rosterReply -->|"5xx / некоректна відповідь"| rosterFailure["502 UPSTREAM_FAILURE"]
        rosterReply -->|"немає з'єднання"| rosterUnavailable["503 UPSTREAM_UNAVAILABLE"]
        status -->|ARCHIVED| alreadySubmitted["409 MATCH_ALREADY_SUBMITTED"]
        status -->|"DRAFT / інший стан"| notLocked["400 ROSTER_NOT_LOCKED"]
        status -->|LOCKED| calculate["POST /internal/v1/calculate-rating"]
        calculate --> ratingReply{{"Розрахунок успішний?"}}
        ratingReply -->|Так| archive["POST /api/v1/rosters/{id}/archive"]
        ratingReply -->|"4xx / 5xx від сервісу"| ratingFailure["502 UPSTREAM_FAILURE"]
        ratingReply -->|"немає з'єднання"| ratingUnavailable["503 UPSTREAM_UNAVAILABLE"]
        archive --> archiveReply{{"Результат архівації"}}
        archiveReply -->|204| save["MatchRepository.save(match)"]
        archiveReply -->|409| alreadySubmitted
        archiveReply -->|401| invalidToken
        archiveReply -->|403| forbiddenWrite["403 FORBIDDEN"]
        archiveReply -->|404| rosterMissing
        archiveReply -->|"5xx / інша помилка"| archiveFailure["502 UPSTREAM_FAILURE"]
        archiveReply -->|"немає з'єднання"| rosterUnavailable
        save --> dbTx{{"Транзакція БД"}}
        dbTx -->|COMMIT| saved["Повернути matchId, deltaRR, tierStatus"]
        dbTx -->|"SQL error: ROLLBACK"| compensate["Спробувати POST unarchive<br/>записати помилку в лог"]
        compensate --> compensationReply{{"Компенсація вдалася?"}}
        compensationReply -->|Так| persistError["500 PERSISTENCE_FAILURE"]
        compensationReply -->|Ні| persistError
    end

    subgraph RS["roster-service"]
        direction TB
        tokenCheck{{"Mock token має формат jwt-token-for-*?"}}
        tokenCheck -->|Ні| auth401["401: токен відсутній або невалідний"]
        tokenCheck -->|Так| rosterFind["Знайти ростер"]
        rosterFind -->|"знайдено: повернути статус"| roster200["200 RosterResponse"]
        rosterFind -->|"не знайдено"| roster404["404 ErrorDto"]
        archiveAuth["Перевірити токен і право капітана"] --> archiveWrite{{"Архівацію дозволено?"}}
        archiveWrite -->|Ні: токен| auth401
        archiveWrite -->|Ні: не капітан| auth403["403 ErrorDto"]
        archiveWrite -->|Так| archived["204: статус ARCHIVED"]
        compensateAuth["Перевірити токен і повернути DRAFT"] --> compWrite{{"Розархівацію виконано?"}}
        compWrite -->|Так| unarchived["204: статус DRAFT"]
        compWrite -->|Ні| compFailed["помилка ErrorDto"]
    end

    subgraph RC["rank-calculator-service"]
        direction TB
        rankRequest["Перевірити статистику<br/>та застосувати RatingPolicy"] --> rankResponse["200: deltaRR, tierStatus"]
        rankRequest -->|"помилка / сервіс недоступний"| rankError["4xx / 5xx або помилка з'єднання"]
    end

    subgraph DB["analytics db"]
        direction TB
        txStart["Почати транзакцію"] --> matches["INSERT matches"] --> players["INSERT match_players"]
        players --> commit["COMMIT"]
        players --> rollback["SQL помилка: ROLLBACK"]
    end

    submit --> controller
    getRoster --> tokenCheck
    roster200 --> rosterReply
    roster404 --> rosterReply
    auth401 --> rosterReply
    auth403 --> archiveReply
    calculate --> rankRequest
    rankResponse --> ratingReply
    rankError --> ratingReply
    archive --> archiveAuth
    archived --> archiveReply
    save --> txStart
    commit --> dbTx
    rollback --> dbTx
    compensate --> compensateAuth
    unarchived --> compensationReply
    compFailed --> compensationReply
    saved --> result
    alreadySubmitted --> result
    notLocked --> result
    rosterMissing --> result
    invalidToken --> result
    forbiddenRead --> result
    forbiddenWrite --> result
    rosterFailure --> result
    rosterUnavailable --> result
    ratingFailure --> result
    ratingUnavailable --> result
    archiveFailure --> result
    persistError --> result

    classDef client fill:#e0efff,stroke:#2563eb,color:#172554
    classDef service fill:#f1f5f9,stroke:#475569,color:#0f172a
    classDef decision fill:#fffbeb,stroke:#d97706,color:#78350f
    classDef error fill:#fff1f2,stroke:#be123c,color:#881337
    classDef success fill:#ecfdf5,stroke:#047857,color:#064e3b
    class start,prepare,submit,result,successUI,conflictUI,errorUI,done client
    class controller,getRoster,calculate,archive,save,compensate,saved,persistError,rosterFind,roster200,roster404,archiveAuth,archived,compensateAuth,unarchived,compFailed,rankRequest,rankResponse,txStart,matches,players,commit,rollback service
    class header,rosterReply,status,ratingReply,archiveReply,tokenCheck,archiveWrite,compensationReply,dbTx decision
    class missingAuth,alreadySubmitted,notLocked,rosterMissing,invalidToken,forbiddenRead,forbiddenWrite,rosterFailure,rosterUnavailable,ratingFailure,ratingUnavailable,archiveFailure,auth401,auth403,rankError error
    class saved,archived,unarchived,rankResponse,commit success
```

## Відповідність коду та контракту

- `MatchController` перевіряє, що заголовок починається з `Bearer `, і передає його до `roster-service`. Сам `roster-service` перевіряє навчальний mock-токен формату `jwt-token-for-*`; це не криптографічний JWT. Право капітана перевіряється під час архівації.
- `DRAFT` та відсутній ростер дають `400`; вже `ARCHIVED` або гонка під час архівації — `409`; помилки авторизації зберігають `401/403`.
- Помилки залежних сервісів більше не повертаються як помилковий `400` і не розкривають текст внутрішнього винятку: відповідь — `502` для відповіді залежності з помилкою та `503` для недоступності.
- Якщо запис матчу не проходить, Analytics намагається розархівувати ростер. Результат компенсації пишеться в журнал, клієнт отримує безпечну відповідь `500 PERSISTENCE_FAILURE`.

Діаграма показує поточну логіку після виправлення; Cloud Run для перевірки локального потоку не потрібен.
