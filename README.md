# CarLink

A small demo: a phone-sized car app (`/cockpit`) and a dispatcher app with a city map (`/dispatch`),
connected through a Kotlin + Spring Boot backend.

## Run

Only Docker Desktop is needed. Java, Gradle and Node run inside the build containers.

```
docker compose up --build
```

Then open:

- http://localhost:8080/dispatch — the city map
- http://localhost:8080/cockpit — the car app

Stop with `Ctrl+C`, or `docker compose down` if it runs in the background (`-d`).

## Open the cockpit on a phone

1. Phone and computer must be in the same Wi-Fi
2. Find the computer's IP address: run `ipconfig` and look for "IPv4 Address" of the Wi-Fi adapter, e.g. `192.168.0.42`
3. On the phone open `http://192.168.0.42:8080/cockpit`
4. If it does not load, Windows Firewall is blocking port 8080. Allow it once (PowerShell as administrator):
   `New-NetFirewallRule -DisplayName "CarLink 8080" -Direction Inbound -Protocol TCP -LocalPort 8080 -Action Allow -Profile Private`
   and make sure the Wi-Fi network is set to "Private" in Windows settings

## Project structure

- `backend/` — Kotlin, Spring Boot, Gradle. City map, simulation, WebSocket at `/ws`
- `frontend/` — React, TypeScript, Vite. Built into the backend jar as static files
- `Dockerfile` — multi-stage build: Node builds the frontend, Gradle + JDK 21 builds the jar, a JRE 21 image runs it
- `docker-compose.yml` — starts everything with one command

## Stages

1. Map, car and 2 patrolling ambulances — done
2. Cockpit, emergency, eCall, dispatch with A* route and blue lights
3. BFS and DFS, algorithm dropdown, metrics, unit tests
4. Roadblocks and rerouting
