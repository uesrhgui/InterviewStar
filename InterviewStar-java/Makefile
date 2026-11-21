.PHONY: run test build package infra-up infra-down infra-status clean

# Run the application from this directory so spring-dotenv can load .env.
run:
	mvn spring-boot:run

test:
	mvn test

build:
	mvn compile

package:
	mvn package -DskipTests

infra-up:
	# Starts Milvus/etcd/MinIO only. MySQL and Redis use local services.
	docker compose up -d

infra-down:
	docker compose down

infra-status:
	docker compose ps

clean:
	mvn clean
