package com.carlink

/** The searches the dispatcher can choose from. "id" is the name the Python service uses. */
enum class Algorithm(val id: String, val label: String) {
    BFS("bfs", "BFS"),
    DFS("dfs", "DFS"),
    A_STAR("astar", "A*"),
    A_STAR_TRAFFIC("astar_traffic", "A* (traffic-aware)"),
}
