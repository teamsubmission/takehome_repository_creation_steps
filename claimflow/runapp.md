# How to run ClaimFlow on any machine

This guide gets ClaimFlow running on **macOS, Windows or Linux**. There are two ways:

| | Option A: Docker only (recommended) | Option B: developer mode |
|---|---|---|
| For | Trying, demoing or testing the app | Changing the code with live reload |
| You install | **Docker** (plus Git) | Docker **+ Java 17 + Node.js 24** |
| Start command | `docker compose up --build -d` | Docker for the database etc., then the backend and frontend in two terminals |
| First start | ~5–10 min (downloads and builds) | ~5 min |

If you only want to run and test the app, use **Option A** and skip the rest.

---

## 1. What the application is made of

You **don't** install most of these yourself. With Option A, Docker downloads and runs all of them.

| Part | Technology | Runs in | Port on your machine |
|---|---|---|---|
| Web app (UI) | Angular 22, served by nginx | Docker container `frontend` | **4200** |
| API (backend) | Java 17, Spring Boot 3.5 | Docker container `claims-service` | **8080** |
| Database | PostgreSQL 16 | Docker container `postgres` | 5432 |
| Message broker | Apache Kafka 3.9 (KRaft mode, no ZooKeeper) | Docker container `kafka` | 29092 |
| Cache | Redis 7 | Docker container `redis` | 6379 |
| Kafka UI (optional) | kafka-ui | Docker container `kafka-ui` | 8081 |

---

## 2. Machine requirements

| | Minimum | Recommended |
|---|---|---|
| RAM | 8 GB total, with **4 GB given to Docker** | 16 GB, with 5–6 GB for Docker |
| CPU | 2 cores for Docker | 4 cores for Docker |
| Free disk | 6 GB (images and build cache) | 10 GB |
| Internet | Needed for the **first** start, to download images and libraries | |
| CPU type | Intel/AMD (x86-64) or ARM (Apple silicon, ARM Linux). All images support both. | |

When it's running, the whole stack uses about **1.2 GB of RAM**: API ~600 MB, Kafka ~400 MB, Postgres ~100 MB, plus small amounts for the rest.

**These ports must be free:** 4200, 8080, 5432, 6379 and 29092. If another program (for example a local PostgreSQL) already uses one, see [Troubleshooting](#7-troubleshooting).

---

## 3. Install the tools

### Option A needs only Git and Docker

**Git** (to download the code):
- **macOS:** run `git --version`. If Git is missing, macOS offers to install it.
- **Windows:** install from https://git-scm.com/download/win
- **Linux:** `sudo apt install git` (Debian/Ubuntu) or `sudo dnf install git` (Fedora)

**Docker:** you need Docker Engine and Docker Compose v2 (the command is `docker compose`, with a space). Pick one way for your system:

| System | Easiest way |
|---|---|
| **macOS** | **Docker Desktop**: https://www.docker.com/products/docker-desktop/ <br>Or, with no admin rights and no GUI, use Homebrew and Colima: <br>`brew install colima docker docker-compose` <br>`colima start --cpu 4 --memory 5` |
| **Windows 10/11** | **Docker Desktop** with the WSL 2 backend: https://www.docker.com/products/docker-desktop/ (the installer sets up WSL 2). Reboot when asked. |
| **Linux** | Docker Engine and the Compose plugin: https://docs.docker.com/engine/install/ <br>Then run `sudo usermod -aG docker $USER`, log out and log back in, so you can run `docker` without `sudo`. |

**Docker memory:** Docker Desktop has a memory setting under *Settings → Resources*. Set it to **at least 4 GB**. Colima's memory is set by `--memory 5` above.

**If you used Colima on macOS, one more step:** the Compose plugin needs registering once. Add this to `~/.docker/config.json`, creating the file if needed:
```json
{ "cliPluginsExtraDirs": ["/opt/homebrew/lib/docker/cli-plugins"] }
```

**Check that Docker works:**
```bash
docker --version          # Docker version 2x.x
docker compose version    # Docker Compose version v2.x or later
docker run --rm hello-world
```

### Option B also needs Java 17 and Node.js 24

Install these only if you want developer mode.

| Tool | Version | Get it |
|---|---|---|
| Java JDK | **17 or newer** (17 is the target; 21 also works) | https://adoptium.net (Temurin) <br>macOS: `brew install --cask temurin@17` |
| Node.js | **24** (22 LTS or newer also works), with npm | https://nodejs.org <br>macOS: `brew install node` |
| Maven | not needed | the project includes `mvnw`, a Maven wrapper that downloads Maven itself |
| make | optional | preinstalled on macOS and Linux. On Windows, use the plain commands shown alongside. |

Check:
```bash
java -version    # 17 or newer
node -v          # v24.x (or v22+)
npm -v
```

---

## 4. Get the code

```bash
git clone <repository-url> claimflow
cd claimflow
```
(If you received a zip, unzip it and `cd` into the folder.)

> **Windows users:** clone **inside WSL** (e.g. `\\wsl$\Ubuntu\home\you\claimflow`), or at least use Git's default settings. The repository's `.gitattributes` keeps Linux line endings on the scripts that run inside containers, so a plain Windows clone also works.

---

## 5. Option A: run everything with Docker (recommended)

From the `claimflow` folder:

```bash
docker compose up --build -d
```
(`make up` does the same on macOS and Linux.)

What happens:
1. Docker downloads Postgres, Kafka and Redis, and builds the API and web app images. This takes several minutes the first time and seconds afterwards.
2. Containers start in order. The API waits until the database, Kafka and Redis report healthy.
3. On first start, the API creates the database tables (Flyway) and loads **demo data**:
   - 50 policies across six markets
   - about 500 claims
   - demo users

**Wait until everything is healthy** (usually 1–2 minutes after the build):
```bash
docker compose ps
```
All five services should show `(healthy)`. You can also open http://localhost:8080/actuator/health/readiness, which should say `{"status":"UP"}`.

### Open the app

| What | URL |
|---|---|
| **Web app** | **http://localhost:4200** |
| API docs (Swagger UI: try every endpoint in the browser) | http://localhost:8080/swagger-ui.html |
| Health check | http://localhost:8080/actuator/health/readiness |
| Metrics | http://localhost:8080/actuator/prometheus |
| Kafka UI (optional) | first run `docker compose --profile tools up -d kafka-ui`, then open http://localhost:8081 |

### Sign in

There's no password. On the sign-in page, **pick a demo user**:

| Role | Users to try | What they can do |
|---|---|---|
| Claimant | **Tan Wei Ming** (SG), Olivia Bennett (AU) | See their policies and claims, report a claim, answer questions, read updates |
| Claims handler | **Daniel Ong**, Farah Ismail (SG), Kelvin Ho (HK) | Work the queue: pick up, request information, change the reserve, approve or reject, settle |
| Claims manager | **Grace Teo** (SG) | Exposure and team-workload dashboards for their market |
| Regional manager | **Catherine Yeo** | Dashboards across all six APAC markets |

A step-by-step test script is in the [README](README.md#five-minute-demo-script).

### Everyday commands

| Task | Command | With make (macOS/Linux) |
|---|---|---|
| Start (or rebuild after code changes) | `docker compose up --build -d` | `make up` |
| See status | `docker compose ps` | |
| Follow API logs | `docker compose logs -f claims-service` | `make logs` |
| Stop (keeps data) | `docker compose down` | `make down` |
| Stop and **delete all data** (fresh demo data on the next start) | `docker compose down -v` | `make reset` |
| API walkthrough in the terminal (needs `curl` and `jq`) | `./scripts/api-demo.sh` | `make demo` |
| Performance test | see [docs/performance.md](docs/performance.md) | `make perf-full` |

**After a reboot:**
- **Docker Desktop:** start it, then run `docker compose up -d`.
- **Colima:** run `colima start` first, then `docker compose up -d`.

---

## 6. Option B: developer mode (code changes reload)

Here Docker runs only the infrastructure (database, Kafka, Redis). The backend and frontend run directly on your machine, so code changes apply without rebuilding images. You need the Option B tools from section 3.

Run each part in its own terminal, from the `claimflow` folder:

**Terminal 1: infrastructure**
```bash
docker compose up -d postgres kafka redis
```

**Terminal 2: backend API on http://localhost:8080**
```bash
make backend-run
```
Without `make`, on macOS or Linux:
```bash
cd backend
SPRING_PROFILES_ACTIVE=local DB_PASSWORD=claimflow KAFKA_BOOTSTRAP_SERVERS=localhost:29092 ./mvnw spring-boot:run
```
On Windows (PowerShell):
```powershell
cd backend
$env:SPRING_PROFILES_ACTIVE="local"; $env:DB_PASSWORD="claimflow"; $env:KAFKA_BOOTSTRAP_SERVERS="localhost:29092"
.\mvnw.cmd spring-boot:run
```
The first run downloads the Java libraries, which takes a few minutes. The API is ready when the log shows `Started ClaimFlowApplication`.

**Terminal 3: web app on http://localhost:4200**
```bash
cd frontend
npm ci        # first time only: installs packages
npm start     # Angular dev server; forwards /api calls to localhost:8080
```
Open **http://localhost:4200**. Saving a frontend file reloads the page. For a backend change, stop it with Ctrl+C and run it again.

> **Don't run Option A and Option B at the same time.** Both use ports 8080 and 4200. If the full Docker stack is running, first run `docker compose stop claims-service frontend`.

**Running the tests:**
```bash
cd backend && ./mvnw test      # 125 unit and architecture tests, no Docker needed
cd backend && ./mvnw verify    # + 8 integration tests (needs Docker running)
cd frontend && npm test        # Angular tests
```
On macOS with Colima, run `make verify` instead of `./mvnw verify`. It points the tests at Colima's Docker socket for you.

**Configuration** comes from environment variables (defaults in `backend/src/main/resources/application.yml`):

| Variable | Default (local) | Meaning |
|---|---|---|
| `SPRING_PROFILES_ACTIVE` | `local` | `local` turns on demo data and the demo sign-in |
| `DB_URL` / `DB_USERNAME` / `DB_PASSWORD` | `jdbc:postgresql://localhost:5432/claimflow` / `claimflow` / `claimflow` | Database connection (a local demo password, not a secret) |
| `KAFKA_BOOTSTRAP_SERVERS` | `localhost:29092` from your machine, `kafka:9092` inside Docker | Kafka address |
| `REDIS_HOST` / `REDIS_PORT` | `localhost` / `6379` | Redis address |
| `JWT_ISSUER_URI` | not set | For production: your identity provider (Keycloak, Entra ID). Not needed locally. |

---

## 7. Troubleshooting

| Problem | Cause and fix |
|---|---|
| `Cannot connect to the Docker daemon` | Docker isn't running. Start Docker Desktop, or run `colima start`. On Linux: `sudo systemctl start docker`. |
| `docker: 'compose' is not a docker command` | Compose v2 isn't installed or registered. Install Docker Desktop, or the `docker-compose-plugin` package on Linux. With Colima, see the `config.json` step in section 3. |
| `port is already allocated` / `address already in use` | Something else uses that port. Find it with `lsof -i :5432` (macOS/Linux) or `netstat -ano \| findstr 5432` (Windows), then stop it. For example, stop a local PostgreSQL service or another project's containers. |
| `claims-service` keeps restarting or never becomes healthy | Check the reason with `docker compose logs claims-service`. The usual cause is too little memory, so give Docker at least 4 GB. To start again with clean data: `docker compose down -v && docker compose up --build -d`. |
| Web app shows "Cannot reach the server" | The API isn't up yet. Wait until `docker compose ps` shows `claims-service ... (healthy)`. |
| Build fails while downloading packages | Network or proxy problem. Check your internet connection and corporate proxy, then rerun `docker compose up --build -d`. Builds resume from cache. |
| Windows: `/bin/sh^M: bad interpreter` | Scripts were checked out with Windows line endings. Re-clone inside WSL, or run `git config --global core.autocrlf input` and re-clone. |
| Dashboards look empty right after start | Demo claims flow through Kafka into the dashboards. Wait 5–10 seconds and refresh. |
| You want to start completely fresh | `docker compose down -v` deletes all data, then `docker compose up --build -d`. |

---

## 8. Where to go next

- [README.md](README.md): overview, demo script, test results
- [docs/code-walkthrough.md](docs/code-walkthrough.md): how the code works, for newcomers
- [docs/architecture.md](docs/architecture.md): architecture diagrams
- [docs/performance.md](docs/performance.md): response times and how to load-test
