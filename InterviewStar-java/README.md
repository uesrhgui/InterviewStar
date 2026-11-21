# InterviewStar Server

Unified JDK 21 backend for InterviewStar. Phase 1 provides the application
skeleton, common response/exception conventions, tracing, request/audit AOP,
health endpoints, and local infrastructure configuration.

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

## Run application

Set the required environment variables from `.env.example`, then:

```bash
make run
```

Health endpoint:

```text
GET http://localhost:9090/health
```

