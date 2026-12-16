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
from dataclasses import dataclass

Cell = tuple[int, int]


@dataclass
class SearchResult:
    path: list[Cell] | None  # from start to goal, both included; None if there is no route
    visited: int  # how many cells the algorithm took out of its queue and looked at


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


def a_star(grid: list[str], start: Cell, goal: Cell) -> SearchResult:
    """
    A* search. Always looks next at the cell with the smallest
    f = g (steps from start so far) + h (Manhattan estimate to the goal).
    Manhattan never overestimates on a 4-neighbour grid, so the path is a shortest one.
    """
    if not is_road(grid, start) or not is_road(grid, goal):
        return SearchResult(path=None, visited=0)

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
            return SearchResult(path=_rebuild_path(came_from, goal), visited=len(closed))

        for neighbor in road_neighbors(grid, current):
            g = best_g[current] + 1
            if g < best_g.get(neighbor, g + 1):
                best_g[neighbor] = g
                came_from[neighbor] = current
                order += 1
                heapq.heappush(open_queue, (g + manhattan(neighbor, goal), order, neighbor))

    return SearchResult(path=None, visited=len(closed))


def _rebuild_path(came_from: dict[Cell, Cell], goal: Cell) -> list[Cell]:
    """Walks back from the goal to the start and turns the list around."""
    path = [goal]
    while path[-1] in came_from:
        path.append(came_from[path[-1]])
    path.reverse()
    return path
