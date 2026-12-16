"""
HTTP wrapper around algorithms.py. The Kotlin backend calls POST /path.

Run locally without Docker:  uvicorn main:app --port 8000
Interactive docs:            http://localhost:8000/docs
"""

from typing import Literal

from fastapi import FastAPI
from pydantic import BaseModel

from algorithms import a_star

app = FastAPI(title="CarLink Pathfinding")


class Point(BaseModel):
    x: int
    y: int


class PathRequest(BaseModel):
    algorithm: Literal["astar"] = "astar"  # BFS and DFS follow in stage 3
    rows: list[str]
    start: Point
    goal: Point


class PathResponse(BaseModel):
    path: list[Point] | None
    visited: int


@app.post("/path")
def find_path(request: PathRequest) -> PathResponse:
    result = a_star(request.rows, (request.start.x, request.start.y), (request.goal.x, request.goal.y))
    path = None if result.path is None else [Point(x=x, y=y) for x, y in result.path]
    return PathResponse(path=path, visited=result.visited)


@app.get("/health")
def health() -> dict[str, str]:
    return {"status": "ok"}
