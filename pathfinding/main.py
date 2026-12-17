"""
HTTP wrapper around algorithms.py. The Kotlin backend calls POST /path.

Run locally without Docker:  uvicorn main:app --port 8000
Interactive docs:            http://localhost:8000/docs
"""

import time
from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel

from algorithms import a_star, a_star_traffic, bfs, dfs

app = FastAPI(title="CarLink Pathfinding")

# The searches that ignore other vehicles
PLAIN_SEARCHES = {"bfs": bfs, "dfs": dfs, "astar": a_star}


class Point(BaseModel):
    x: int
    y: int


class Penalty(BaseModel):
    """Extra cost of entering cell (x, y) while driving in direction (dx, dy)."""

    x: int
    y: int
    dx: int
    dy: int
    cost: int


class PathRequest(BaseModel):
    algorithm: Literal["bfs", "dfs", "astar", "astar_traffic"] = "astar"
    rows: list[str]
    start: Point
    goal: Point
    penalties: list[Penalty] = []  # only used by astar_traffic


class PathResponse(BaseModel):
    path: list[Point] | None
    visited: int
    cost: int | None
    timeMs: float


@app.post("/path")
def find_path(request: PathRequest) -> PathResponse:
    start = (request.start.x, request.start.y)
    goal = (request.goal.x, request.goal.y)

    began = time.perf_counter()
    if request.algorithm == "astar_traffic":
        penalties = {((p.x, p.y), (p.dx, p.dy)): p.cost for p in request.penalties}
        result = a_star_traffic(request.rows, start, goal, penalties)
    else:
        result = PLAIN_SEARCHES[request.algorithm](request.rows, start, goal)
    time_ms = (time.perf_counter() - began) * 1000

    path = None if result.path is None else [Point(x=x, y=y) for x, y in result.path]
    return PathResponse(path=path, visited=result.visited, cost=result.cost, timeMs=time_ms)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}
