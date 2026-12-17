import pytest

from algorithms import a_star, a_star_traffic, bfs, dfs, manhattan

# Two ways from the left to the right: straight along the top, or a detour along the bottom
GRID = [
    ".......",
    ".#####.",
    ".#####.",
    ".......",
]
START = (0, 0)
GOAL = (6, 0)

# A wall between the two sides
BLOCKED = [
    "..#..",
    "..#..",
]


def traffic_without_jam(grid, start, goal):
    return a_star_traffic(grid, start, goal, penalties={})


ALL = [bfs, dfs, a_star, traffic_without_jam]


def assert_valid_path(grid, path, start, goal):
    assert path[0] == start and path[-1] == goal
    assert all(grid[y][x] == "." for x, y in path)
    assert all(manhattan(a, b) == 1 for a, b in zip(path, path[1:]))


@pytest.mark.parametrize("search", ALL)
def test_finds_a_path_along_roads(search):
    result = search(GRID, START, GOAL)
    assert_valid_path(GRID, result.path, START, GOAL)
    assert result.cost == len(result.path) - 1
    assert result.visited >= 1


@pytest.mark.parametrize("search", ALL)
def test_no_path(search):
    result = search(BLOCKED, (0, 0), (4, 0))
    assert result.path is None
    assert result.cost is None


@pytest.mark.parametrize("search", ALL)
def test_goal_in_a_building(search):
    assert search(GRID, START, (1, 1)).path is None


@pytest.mark.parametrize("search", ALL)
def test_start_is_goal(search):
    assert search(GRID, START, START).path == [START]


@pytest.mark.parametrize("search", [bfs, a_star, traffic_without_jam])
def test_shortest_path(search):
    assert search(GRID, START, GOAL).cost == 6


def test_dfs_may_take_a_longer_way():
    # It tries the neighbor it added last first and does not look for anything shorter
    open_square = ["...", "...", "..."]
    assert dfs(open_square, (0, 0), (0, 2)).cost > bfs(open_square, (0, 0), (0, 2)).cost


def test_traffic_aware_drives_around_a_jam():
    jam = {((3, 0), (1, 0)): 20}  # the top road, eastbound
    result = a_star_traffic(GRID, START, GOAL, jam)
    assert (3, 0) not in result.path
    assert (3, 3) in result.path
    assert result.cost == 12
    # The plain A* ignores the jam
    assert (3, 0) in a_star(GRID, START, GOAL).path


def test_traffic_on_the_oncoming_lane_does_not_matter():
    westbound = {((3, 0), (-1, 0)): 20}
    assert a_star_traffic(GRID, START, GOAL, westbound).cost == 6


def test_a_small_delay_is_cheaper_than_a_long_detour():
    result = a_star_traffic(GRID, START, GOAL, {((3, 0), (1, 0)): 3})
    assert (3, 0) in result.path
    assert result.cost == 9
