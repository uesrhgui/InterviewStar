.PHONY: run run-core gateway-run admin-run rag-run interview-run billing-run identity-run content-run test gateway-test admin-test rag-test interview-test billing-test identity-test content-test contracts-test contracts-install build gateway-build admin-build rag-build interview-build billing-build identity-build content-build admin-package rag-package interview-package billing-package identity-package content-package package infra-up infra-down infra-status clean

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

admin-run: contracts-install
	mvn -f admin-service/pom.xml spring-boot:run

rag-run: contracts-install
	mvn -f rag-service/pom.xml spring-boot:run

interview-run: contracts-install
	mvn -f interview-service/pom.xml spring-boot:run

billing-run: contracts-install
	mvn -f billing-service/pom.xml spring-boot:run

identity-run: contracts-install
	mvn -f identity-service/pom.xml spring-boot:run

content-run: contracts-install
	mvn -f content-service/pom.xml spring-boot:run

test:
	mvn test

gateway-test:
	mvn -f gateway-service/pom.xml test

admin-test: contracts-install
	mvn -f admin-service/pom.xml test

rag-test: contracts-install
	mvn -f rag-service/pom.xml test

interview-test: contracts-install
	mvn -f interview-service/pom.xml test

billing-test: contracts-install
	mvn -f billing-service/pom.xml test

identity-test: contracts-install
	mvn -f identity-service/pom.xml test

content-test: contracts-install
	mvn -f content-service/pom.xml test

contracts-test:
	mvn -f contracts/pom.xml test

build:
	mvn compile

gateway-build:
	mvn -f gateway-service/pom.xml compile

admin-build: contracts-install
	mvn -f admin-service/pom.xml compile

rag-build: contracts-install
	mvn -f rag-service/pom.xml compile

interview-build: contracts-install
	mvn -f interview-service/pom.xml compile

billing-build: contracts-install
	mvn -f billing-service/pom.xml compile

identity-build: contracts-install
	mvn -f identity-service/pom.xml compile

content-build: contracts-install
	mvn -f content-service/pom.xml compile

admin-package: contracts-install
	mvn -f admin-service/pom.xml package -DskipTests

rag-package: contracts-install
	mvn -f rag-service/pom.xml package -DskipTests

interview-package: contracts-install
	mvn -f interview-service/pom.xml package -DskipTests

billing-package: contracts-install
	mvn -f billing-service/pom.xml package -DskipTests

identity-package: contracts-install
	mvn -f identity-service/pom.xml package -DskipTests

content-package: contracts-install
	mvn -f content-service/pom.xml package -DskipTests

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
