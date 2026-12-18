# CarLink

A small demo: a phone-sized car app (`/cockpit`) and a dispatcher app with a city map (`/dispatch`),
connected through a Kotlin + Spring Boot backend.

## Run

Only Docker Desktop is needed. Java, Gradle, Node and Python run inside the build containers.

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

## Try the scenario

1. Open `/dispatch` on the computer and `/cockpit` on the phone
2. Set the number of other cars with the "Traffic" slider (0 to 50) and click a road to block it
3. Choose an algorithm on the dispatch page: BFS, DFS, A* or A* (traffic-aware)
4. Press "Simulate emergency" on the phone: the car stops, the eCall appears on the dispatch page, the ambulance with the better route drives there with blue lights
5. "Reset" puts everything back and removes the roadblocks

A roadblock on the route makes the ambulance search again with the same algorithm. If there is no
way, the dispatch page says so and searches again when a roadblock changes.

BFS, DFS and A* ignore other vehicles. The traffic-aware search makes busy lanes more expensive and
may change the route on the way. DFS often sends an ambulance a long way round: that is intended.

## Themes and cockpit

Both pages offer three themes: Dark, Light and Amber. The choice is kept in the browser.
The cockpit shows a speedometer, a rev counter, the gear (P/D), an SOS lamp, fuel and range.

## How driving works

The backend moves all vehicles about 20 times a second and the browser blends between the positions.
Every number for speed, acceleration, braking and turns is in
`backend/src/main/kotlin/com/carlink/DrivingConfig.kt`.

- A vehicle drives along curves in the right-hand lane and brakes before turns
- It keeps a gap to the vehicle in front and reserves an intersection before it enters
- An ambulance on call goes first: it claims the intersections up to 6 cells ahead, the others wait.
  A vehicle that is already inside, or too close to stop, drives on
- Against gridlock: after 3 s of standing a car tries another way, after 6 s it turns around,
  after 12 s a traffic car is moved to a free road

## Tests

Both run inside Docker:

```
docker build --target test ./pathfinding     # path search (pytest)
docker build --target backend-test .         # simulation and traffic (JUnit)
```

Add `--progress=plain --no-cache-filter=test` (or `=backend-test`) to see the output again.

## Project structure

- `backend/` — Kotlin, Spring Boot, Gradle. City map, simulation, WebSocket at `/ws`
- `pathfinding/` — Python, FastAPI. BFS, DFS and A* as plain functions in `algorithms.py`, HTTP wrapper in `main.py`. Called by the backend, not exposed to the host
- `frontend/` — React, TypeScript, Vite. Built into the backend jar as static files
- `Dockerfile` — multi-stage build: Node builds the frontend, Gradle + JDK 21 builds the jar, a JRE 21 image runs it
- `docker-compose.yml` — starts everything with one command

## Stages

1. Map, car and 2 patrolling ambulances — done
2. Cockpit, emergency, eCall, dispatch with A* route and blue lights — done
3. BFS and DFS, algorithm dropdown, metrics, unit tests — done
4. Roadblocks and rerouting — done
