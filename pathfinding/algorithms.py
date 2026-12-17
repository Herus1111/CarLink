"""
Path search on the city grid.

Plain functions without any web code, so this module can also be imported
into a Jupyter notebook:

    from algorithms import a_star
    a_star(["...", ".#.", "..."], (0, 0), (2, 2))

The grid is a list of strings: '.' is a road, every other character is a building.
A cell is an (x, y) tuple: x is the column, y is the row.
"""

import heapq
from collections import deque
from dataclasses import dataclass

Cell = tuple[int, int]
# Extra cost of entering a cell while driving in a direction, e.g. {((3, 1), (1, 0)): 5}
Penalties = dict[tuple[Cell, tuple[int, int]], int]


@dataclass
class SearchResult:
    path: list[Cell] | None  # from start to goal, both included; None if there is no route
    visited: int  # how many cells the algorithm took out of its queue and looked at
    cost: int | None  # steps, plus traffic penalties for the traffic-aware search


def is_road(grid: list[str], cell: Cell) -> bool:
    x, y = cell
    return 0 <= y < len(grid) and 0 <= x < len(grid[y]) and grid[y][x] == "."


def road_neighbors(grid: list[str], cell: Cell) -> list[Cell]:
    """Road cells directly up, down, left and right (no diagonals)."""
    x, y = cell
    candidates = [(x, y - 1), (x, y + 1), (x - 1, y), (x + 1, y)]
    return [c for c in candidates if is_road(grid, c)]


def manhattan(a: Cell, b: Cell) -> int:
    """Distance if you could only drive along the grid and nothing was in the way."""
    return abs(a[0] - b[0]) + abs(a[1] - b[1])


def bfs(grid: list[str], start: Cell, goal: Cell) -> SearchResult:
    """
    Breadth-first search: looks at the cells in the order of their distance from the start
    (first all 1 step away, then 2 steps, ...), so the path it finds is a shortest one.
    """
    if not is_road(grid, start) or not is_road(grid, goal):
        return _no_path(visited=0)

    queue = deque([start])  # first in, first out
    came_from: dict[Cell, Cell] = {}
    seen = {start}
    visited = 0

    while queue:
        current = queue.popleft()
        visited += 1
        if current == goal:
            return _found(came_from, goal, visited)

        for neighbor in road_neighbors(grid, current):
            if neighbor not in seen:
                seen.add(neighbor)
                came_from[neighbor] = current
                queue.append(neighbor)

    return _no_path(visited)


def dfs(grid: list[str], start: Cell, goal: Cell) -> SearchResult:
    """
    Depth-first search: follows one road as far as possible before it tries another one.
    It finds a path if there is one, but usually not a shortest one.
    """
    if not is_road(grid, start) or not is_road(grid, goal):
        return _no_path(visited=0)

    stack: list[tuple[Cell, Cell | None]] = [(start, None)]  # last in, first out: (cell, where from)
    came_from: dict[Cell, Cell] = {}
    closed: set[Cell] = set()

    while stack:
        current, parent = stack.pop()
        if current in closed:
            continue
        closed.add(current)
        if parent is not None:
            came_from[current] = parent
        if current == goal:
            return _found(came_from, goal, len(closed))

        for neighbor in road_neighbors(grid, current):
            if neighbor not in closed:
                stack.append((neighbor, current))

    return _no_path(len(closed))


def a_star(grid: list[str], start: Cell, goal: Cell) -> SearchResult:
    """A* search for a shortest path. It does not know about other vehicles."""
    return a_star_traffic(grid, start, goal, penalties={})


def a_star_traffic(grid: list[str], start: Cell, goal: Cell, penalties: Penalties) -> SearchResult:
    """
    A* search for the cheapest path. Always looks next at the cell with the smallest
    f = g (cost from the start so far) + h (Manhattan estimate to the goal).

    A step costs 1, plus the penalty of the lane it enters (busy or slow road).
    Manhattan never overestimates because no step costs less than 1.
    """
    if not is_road(grid, start) or not is_road(grid, goal):
        return _no_path(visited=0)

    # Priority queue of (f, order, cell). "order" breaks ties so cells are never compared.
    order = 0
    open_queue: list[tuple[int, int, Cell]] = [(manhattan(start, goal), order, start)]
    came_from: dict[Cell, Cell] = {}
    best_g: dict[Cell, int] = {start: 0}
    closed: set[Cell] = set()

    while open_queue:
        _, _, current = heapq.heappop(open_queue)
        if current in closed:
            continue  # an older, worse entry for a cell we already finished
        closed.add(current)

        if current == goal:
            return _found(came_from, goal, len(closed), cost=best_g[goal])

        for neighbor in road_neighbors(grid, current):
            direction = (neighbor[0] - current[0], neighbor[1] - current[1])
            g = best_g[current] + 1 + penalties.get((neighbor, direction), 0)
            if g < best_g.get(neighbor, g + 1):
                best_g[neighbor] = g
                came_from[neighbor] = current
                order += 1
                heapq.heappush(open_queue, (g + manhattan(neighbor, goal), order, neighbor))

    return _no_path(len(closed))


def _no_path(visited: int) -> SearchResult:
    return SearchResult(path=None, visited=visited, cost=None)


def _found(came_from: dict[Cell, Cell], goal: Cell, visited: int, cost: int | None = None) -> SearchResult:
    """Without a cost of its own, a path costs one per step."""
    path = _rebuild_path(came_from, goal)
    return SearchResult(path=path, visited=visited, cost=len(path) - 1 if cost is None else cost)


def _rebuild_path(came_from: dict[Cell, Cell], goal: Cell) -> list[Cell]:
    """Walks back from the goal to the start and turns the list around."""
    path = [goal]
    while path[-1] in came_from:
        path.append(came_from[path[-1]])
    path.reverse()
    return path
