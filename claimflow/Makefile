.PHONY: up down reset logs test it verify perf perf-full demo backend-run frontend-run

# Testcontainers needs to find the Docker socket. Docker Desktop puts it at /var/run/docker.sock;
# Colima (a lightweight Docker engine for macOS) puts it under ~/.colima, so point Testcontainers there.
COLIMA_SOCK := $(HOME)/.colima/default/docker.sock
ifneq ($(wildcard $(COLIMA_SOCK)),)
export DOCKER_HOST ?= unix://$(COLIMA_SOCK)
export TESTCONTAINERS_DOCKER_SOCKET_OVERRIDE ?= /var/run/docker.sock
endif

up:            ## Build and start the whole stack (API :8080, UI :4200)
	docker compose up --build -d
	@echo "UI:      http://localhost:4200"
	@echo "API:     http://localhost:8080/swagger-ui.html"

down:          ## Stop the stack, keep data
	docker compose down

reset:         ## Stop the stack and delete data (re-seeds on next up)
	docker compose down -v

demo:          ## Walk one claim through its whole lifecycle via the API, printing input/output
	./scripts/api-demo.sh

logs:          ## Follow service logs
	docker compose logs -f claims-service

test:          ## Unit, slice and architecture tests (no Docker needed)
	cd backend && ./mvnw -B test

it:            ## Integration tests against Testcontainers (needs Docker)
	cd backend && ./mvnw -B test-compile failsafe:integration-test failsafe:verify

verify:        ## Everything: unit + integration + coverage gate
	cd backend && ./mvnw -B verify

perf:          ## k6 load test (50 VUs) against the running stack
	docker run --rm -i --network claimflow_default -e BASE_URL=http://claims-service:8080 \
		grafana/k6:latest run - < perf/claims-load.js

MODE ?= load
perf-full:     ## k6 on every endpoint incl. writes. MODE=baseline|load|stress (see perf/full-load.js)
	docker run --rm -i --network claimflow_default -e BASE_URL=http://claims-service:8080 -e MODE=$(MODE) \
		grafana/k6:latest run - < perf/full-load.js

backend-run:   ## Run the API on the host against compose infrastructure
	cd backend && SPRING_PROFILES_ACTIVE=local DB_PASSWORD=$${DB_PASSWORD:-claimflow} KAFKA_BOOTSTRAP_SERVERS=localhost:29092 ./mvnw spring-boot:run

frontend-run:  ## Angular dev server on :4200 (proxies /api to :8080)
	cd frontend && npm start
