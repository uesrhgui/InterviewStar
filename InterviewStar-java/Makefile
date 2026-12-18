.PHONY: run run-core gateway-run rag-run test gateway-test rag-test contracts-test contracts-install build gateway-build rag-build rag-package package infra-up infra-down infra-status clean

# Run the application from this directory so spring-dotenv can load .env.
run:
	mvn spring-boot:run

# Run the core monolith behind Gateway on the migration port.
run-core:
	SERVER_PORT=9100 mvn spring-boot:run

gateway-run:
	mvn -f gateway-service/pom.xml spring-boot:run

contracts-install:
	mvn -f contracts/pom.xml install -DskipTests

rag-run: contracts-install
	mvn -f rag-service/pom.xml spring-boot:run

test:
	mvn test

gateway-test:
	mvn -f gateway-service/pom.xml test

rag-test: contracts-install
	mvn -f rag-service/pom.xml test

contracts-test:
	mvn -f contracts/pom.xml test

build:
	mvn compile

gateway-build:
	mvn -f gateway-service/pom.xml compile

rag-build: contracts-install
	mvn -f rag-service/pom.xml compile

rag-package: contracts-install
	mvn -f rag-service/pom.xml package -DskipTests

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
