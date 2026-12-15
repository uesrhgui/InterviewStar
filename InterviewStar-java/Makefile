.PHONY: run run-core gateway-run test gateway-test contracts-test build gateway-build package infra-up infra-down infra-status clean

# Run the application from this directory so spring-dotenv can load .env.
run:
	mvn spring-boot:run

# Run the core monolith behind Gateway on the migration port.
run-core:
	SERVER_PORT=9100 mvn spring-boot:run

gateway-run:
	mvn -f gateway-service/pom.xml spring-boot:run

test:
	mvn test

gateway-test:
	mvn -f gateway-service/pom.xml test

contracts-test:
	mvn -f contracts/pom.xml test

build:
	mvn compile

gateway-build:
	mvn -f gateway-service/pom.xml compile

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
