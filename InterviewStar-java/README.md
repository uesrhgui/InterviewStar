# InterviewStar Server

Unified JDK 21 backend for InterviewStar. Phase 1 provides the application
skeleton, common response/exception conventions, tracing, request/audit AOP,
health endpoints, and local infrastructure configuration. Phase 2 adds Flyway
and MyBatis-Plus persistence. Phase 3 adds registration, login, current-user
lookup, BCrypt password storage, JWT authentication, account-state checks and
role-based authorization.

## Code conventions

Every Java class, interface, enum, record and annotation must have meaningful
Chinese Javadoc with `@author juntroy` and `了解我：www.junnote.cn`. Every
explicit method, constructor and annotation element must document its purpose,
with parameters, return values and exceptions described where applicable.
Private, overridden and test methods follow the same rule; Lombok-generated
methods are excluded.

## Requirements

- JDK 21
- Maven 3.9+
- MySQL 8 running locally
- Redis 7+ running locally
- Docker Desktop or a compatible Docker runtime for Milvus

Create the local MySQL database before starting the application:

```bash
mysql -u root -p < ../sql/interviewstar_init.sql
```

## Run tests

```bash
mvn test
```

On this macOS/Docker Desktop setup, if Testcontainers cannot discover the
Docker socket, use:

```bash
DOCKER_HOST=unix://$HOME/.docker/run/docker.sock \
DOCKER_API_VERSION=1.41 \
TESTCONTAINERS_RYUK_DISABLED=true \
mvn test
```

## Start local infrastructure

Make sure local MySQL and Redis are running first. Docker Compose starts only
Milvus, etcd, and MinIO.

```bash
make infra-up
```

Equivalent command:

```bash
docker compose up -d
```

## Authentication API

All endpoints use the `/api/v1` prefix and the standard `BaseResponse` envelope.

| Method | Path | Authentication | Purpose |
|--------|------|----------------|---------|
| POST | `/user/register` | Public | Register a `USER` account and return its ID |
| POST | `/user/login` | Public | Log in and issue a token with `LoginUserVO` |
| POST | `/user/logout` | Bearer JWT | Revoke the current token in Redis |
| GET | `/user/get/login` | Bearer JWT | Return the current `LoginUserVO` |
| POST | `/user/add` | `ADMIN` | Create a user with the legacy default password |
| POST | `/user/delete` | `ADMIN` | Logically delete a user |
| POST | `/user/update` | `ADMIN` | Update a user profile or role |
| POST | `/user/edit` | Bearer JWT | Edit the current user's detailed profile |
| GET | `/user/get` | `ADMIN` | Get a user without exposing password hashes |
| GET | `/user/get/vo` | `ADMIN` | Get a sanitized `UserVO` |
| POST | `/user/list/page` | `ADMIN` | Page users with current-schema filters |
| POST | `/user/list/page/vo` | `ADMIN` | Page sanitized user views |
| POST | `/user/update/my` | Bearer JWT | Update the current user's basic profile |
| POST | `/user/update/password` | Bearer JWT | Change the current user's password |
| POST | `/user/add/sign_in` | Bearer JWT | Record today's sign-in in Redis Bitmap |
| GET | `/user/get/sign_in` | Bearer JWT | Read the current user's annual sign-in days |

Registration accepts `userAccount`, `userPassword` and `checkPassword`; login
accepts only `userAccount` and `userPassword`. Accounts contain at least 4
characters. Passwords contain at least 8 characters and at most 72 UTF-8 bytes,
matching BCrypt's input boundary without truncation. `checkPassword` is required
and must match `userPassword`; a mismatch returns HTTP 400 and does not create a
user. Registration returns the new user ID without issuing a token. Login returns
`token`, `tokenType`, `expiresIn` and the other `LoginUserVO` fields. Send the
token as `Authorization: Bearer <token>`.

Admin-created users retain the legacy default password `12345678`, stored only as
a BCrypt hash. Logout stores a SHA-256 hash of the token in Redis until the token
expires, and each newly issued token includes a unique `jti`. The legacy
`unionId/mpOpenId` filters were explicitly removed with user approval because the
current `users` table does not contain those columns.

A JWT secret of at least 32 bytes is required through `JWT_SECRET`; the server
does not provide a shared development fallback. Banned, disabled or deleted
accounts cannot use previously issued tokens. `/api/v1/user/**` requires
authentication, with the documented admin-only paths requiring `ADMIN`; other
non-public endpoints are denied. Authentication and authorization failures use
JSON 401/403 responses with a `traceId`.

## Run application

Set the required environment variables from `.env.example`, including
`JWT_SECRET`, then:

```bash
make run
```

Health endpoint:

```text
GET http://localhost:9090/health
```

