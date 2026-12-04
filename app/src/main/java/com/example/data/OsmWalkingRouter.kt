package com.example.data

import com.example.hal.GeoMath
import com.example.hal.LatLonBounds
import org.json.JSONArray
import org.json.JSONObject
import java.util.PriorityQueue
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

data class RouteCoord(
    val lat: Double,
    val lon: Double,
    val label: String? = null,
)

data class OsmGraphNode(
    val id: Long,
    val lat: Double,
    val lon: Double,
)

data class OsmGraphEdge(
    val fromId: Long,
    val toId: Long,
    val distanceMeters: Double,
    val costMultiplier: Double,
    val highwayType: String,
    val name: String? = null,
) {
    val weightedCost: Double
        get() = distanceMeters * costMultiplier
}

data class OsmRoadGraph(
    val nodes: Map<Long, OsmGraphNode>,
    val adjacency: Map<Long, List<OsmGraphEdge>>,
    val bounds: LatLonBounds? = null,
    val downloadedAtMs: Long = System.currentTimeMillis(),
) {
    val nodeCount: Int get() = nodes.size
    val edgeCount: Int get() = adjacency.values.sumOf { it.size }

    fun toStorageJson(): String {
        val root = JSONObject()
        bounds?.let { b ->
            root.put(
                "bounds",
                JSONObject().apply {
                    put("minLat", b.minLat)
                    put("maxLat", b.maxLat)
                    put("minLon", b.minLon)
                    put("maxLon", b.maxLon)
                },
            )
        }
        root.put("downloadedAtMs", downloadedAtMs)

        val nodesArr = JSONArray()
        nodes.values.forEach { n ->
            nodesArr.put(JSONArray().put(n.id).put(n.lat).put(n.lon))
        }
        root.put("nodes", nodesArr)

        val edgesArr = JSONArray()
        adjacency.values.forEach { list ->
            list.forEach { e ->
                edgesArr.put(
                    JSONArray()
                        .put(e.fromId)
                        .put(e.toId)
                        .put(e.distanceMeters)
                        .put(e.costMultiplier)
                        .put(e.highwayType)
                        .put(e.name ?: ""),
                )
            }
        }
        root.put("edges", edgesArr)
        return root.toString()
    }

    companion object {
        fun fromStorageJson(json: String): OsmRoadGraph? {
            return runCatching {
                val root = JSONObject(json)
                val bounds = root.optJSONObject("bounds")?.let { b ->
                    LatLonBounds(
                        minLat = b.getDouble("minLat"),
                        maxLat = b.getDouble("maxLat"),
                        minLon = b.getDouble("minLon"),
                        maxLon = b.getDouble("maxLon"),
                    )
                }
                val downloadedAtMs = root.optLong("downloadedAtMs", System.currentTimeMillis())

                val nodesMap = HashMap<Long, OsmGraphNode>()
                val nodesArr = root.getJSONArray("nodes")
                for (i in 0 until nodesArr.length()) {
                    val item = nodesArr.getJSONArray(i)
                    val id = item.getLong(0)
                    nodesMap[id] = OsmGraphNode(
                        id = id,
                        lat = item.getDouble(1),
                        lon = item.getDouble(2),
                    )
                }

                val adjMap = HashMap<Long, MutableList<OsmGraphEdge>>()
                val edgesArr = root.getJSONArray("edges")
                for (i in 0 until edgesArr.length()) {
                    val item = edgesArr.getJSONArray(i)
                    val fromId = item.getLong(0)
                    val toId = item.getLong(1)
                    if (!nodesMap.containsKey(fromId) || !nodesMap.containsKey(toId)) continue
                    val edge = OsmGraphEdge(
                        fromId = fromId,
                        toId = toId,
                        distanceMeters = item.getDouble(2),
                        costMultiplier = item.getDouble(3),
                        highwayType = item.getString(4),
                        name = item.optString(5).takeIf { it.isNotBlank() },
                    )
                    adjMap.getOrPut(fromId) { mutableListOf() }.add(edge)
                }
                OsmRoadGraph(nodesMap, adjMap, bounds, downloadedAtMs)
            }.getOrNull()
        }

        fun merge(graphs: List<OsmRoadGraph>): OsmRoadGraph {
            if (graphs.isEmpty()) return OsmRoadGraph(emptyMap(), emptyMap())
            if (graphs.size == 1) return graphs.first()

            val mergedNodes = HashMap<Long, OsmGraphNode>()
            val mergedAdj = HashMap<Long, MutableList<OsmGraphEdge>>()
            val seenDirected = HashSet<Long>()

            graphs.forEach { g ->
                mergedNodes.putAll(g.nodes)
                g.adjacency.values.forEach { edges ->
                    edges.forEach { e ->
                        val edgeKey = (e.fromId * 1_000_003L) xor e.toId
                        if (seenDirected.add(edgeKey)) {
                            mergedAdj.getOrPut(e.fromId) { mutableListOf() }.add(e)
                        }
                    }
                }
            }
            return OsmRoadGraph(
                nodes = mergedNodes,
                adjacency = mergedAdj,
                bounds = graphs.firstOrNull { it.bounds != null }?.bounds,
                downloadedAtMs = graphs.maxOf { it.downloadedAtMs },
            )
        }
    }
}

data class WalkingRoute(
    val startPoint: RouteCoord,
    val endPoint: RouteCoord,
    val points: List<RouteCoord>,
    val distanceMeters: Double,
    val estimatedDurationSeconds: Long,
    val exploredNodes: Int,
    val streetNames: List<String>,
    val usedOfflineCache: Boolean,
)

sealed interface OsmRouteResult {
    data class Success(val route: WalkingRoute) : OsmRouteResult
    data class NoCoveringGraph(val reason: String) : OsmRouteResult
    data class NoPathFound(val reason: String) : OsmRouteResult
}

object OsmOverpassParser {
    private const val MIN_COST_MULTIPLIER = 0.95

    fun minCostMultiplier(): Double = MIN_COST_MULTIPLIER

    fun walkabilityCostMultiplier(highway: String, tags: JSONObject?): Double? {
        val hw = highway.lowercase()
        val access = tags?.optString("access")?.lowercase().orEmpty()
        val foot = tags?.optString("foot")?.lowercase().orEmpty()

        if (foot == "no" || foot == "private") return null
        if ((access == "no" || access == "private") && foot !in setOf("yes", "designated", "permissive")) {
            return null
        }

        return when (hw) {
            "footway", "pedestrian", "path" -> 0.95
            "cycleway" -> if (foot in setOf("yes", "designated", "permissive", "")) 0.98 else null
            "living_street", "residential", "track", "service", "unclassified" -> 1.0
            "tertiary", "tertiary_link", "secondary", "secondary_link" -> 1.12
            "primary", "primary_link" -> 1.25
            "steps" -> 1.35
            "trunk", "trunk_link" -> if (foot in setOf("yes", "designated")) 1.40 else null
            else -> null
        }
    }

    fun parseOverpassJson(json: String, bounds: LatLonBounds? = null): OsmRoadGraph {
        val root = JSONObject(json)
        val elements = root.optJSONArray("elements") ?: return OsmRoadGraph(emptyMap(), emptyMap(), bounds)

        val nodes = HashMap<Long, OsmGraphNode>()
        val ways = mutableListOf<JSONObject>()

        for (i in 0 until elements.length()) {
            val el = elements.optJSONObject(i) ?: continue
            when (el.optString("type")) {
                "node" -> {
                    val id = el.optLong("id", Long.MIN_VALUE)
                    val lat = el.optDouble("lat", Double.NaN)
                    val lon = el.optDouble("lon", Double.NaN)
                    if (id != Long.MIN_VALUE && !lat.isNaN() && !lon.isNaN()) {
                        nodes[id] = OsmGraphNode(id, lat, lon)
                    }
                }
                "way" -> ways.add(el)
            }
        }

        val adjacency = HashMap<Long, MutableList<OsmGraphEdge>>()
        ways.forEach { way ->
            val tags = way.optJSONObject("tags")
            val highway = tags?.optString("highway")?.trim().orEmpty()
            val multiplier = walkabilityCostMultiplier(highway, tags) ?: return@forEach
            val wayName = tags?.optString("name")?.trim()?.takeIf { it.isNotEmpty() }
            val onewayFoot = tags?.optString("oneway:foot")?.lowercase().orEmpty()
            val allowForward = onewayFoot != "-1"
            val allowReverse = onewayFoot != "yes" && onewayFoot != "true" && onewayFoot != "1"

            val ndIds = way.optJSONArray("nodes") ?: return@forEach
            for (i in 0 until ndIds.length() - 1) {
                val uId = ndIds.optLong(i, Long.MIN_VALUE)
                val vId = ndIds.optLong(i + 1, Long.MIN_VALUE)
                if (uId == vId) continue
                val u = nodes[uId] ?: continue
                val v = nodes[vId] ?: continue
                val dist = GeoMath.haversineDistanceMeters(u.lat, u.lon, v.lat, v.lon)
                if (dist <= 0.01) continue

                if (allowForward) {
                    adjacency.getOrPut(uId) { mutableListOf() }.add(
                        OsmGraphEdge(
                            fromId = uId,
                            toId = vId,
                            distanceMeters = dist,
                            costMultiplier = multiplier,
                            highwayType = highway,
                            name = wayName,
                        ),
                    )
                }
                if (allowReverse) {
                    adjacency.getOrPut(vId) { mutableListOf() }.add(
                        OsmGraphEdge(
                            fromId = vId,
                            toId = uId,
                            distanceMeters = dist,
                            costMultiplier = multiplier,
                            highwayType = highway,
                            name = wayName,
                        ),
                    )
                }
            }
        }

        // Retain only connected nodes referenced by navigable edges
        val usedNodeIds = HashSet<Long>()
        adjacency.forEach { (fromId, list) ->
            usedNodeIds.add(fromId)
            list.forEach { usedNodeIds.add(it.toId) }
        }
        val activeNodes = nodes.filterKeys { it in usedNodeIds }
        return OsmRoadGraph(activeNodes, adjacency, bounds)
    }
}

/**
 * Pure-Kotlin A* shortest-walking-path solver operating directly on [OsmRoadGraph] data.
 * Performs orthogonal segment snapping for arbitrary GPS/map coordinates so off-vertex taps
 * enter and exit the OSM pedestrian network cleanly.
 */
object OsmAStarRouter {
    private const val VIRTUAL_START_ID = -1L
    private const val VIRTUAL_END_ID = -2L

    private data class SnappedSegment(
        val edge: OsmGraphEdge,
        val projLat: Double,
        val projLon: Double,
        val snapDistanceMeters: Double,
    )

    private data class QueueEntry(
        val nodeId: Long,
        val fScore: Double,
    ) : Comparable<QueueEntry> {
        override fun compareTo(other: QueueEntry): Int = fScore.compareTo(other.fScore)
    }

    fun findWalkingPath(
        graph: OsmRoadGraph,
        startLat: Double,
        startLon: Double,
        endLat: Double,
        endLon: Double,
        walkingSpeedMps: Float = 1.35f,
        maxSnapMeters: Double = 800.0,
        usedOfflineCache: Boolean = true,
    ): OsmRouteResult {
        if (graph.nodes.isEmpty() || graph.adjacency.isEmpty()) {
            return OsmRouteResult.NoCoveringGraph("No OSM road graph data loaded for this area.")
        }

        val startSnap = snapToNearestEdge(graph, startLat, startLon)
            ?: return OsmRouteResult.NoCoveringGraph("No walkable OSM streets near start point.")
        val endSnap = snapToNearestEdge(graph, endLat, endLon)
            ?: return OsmRouteResult.NoCoveringGraph("No walkable OSM streets near destination.")

        if (startSnap.snapDistanceMeters > maxSnapMeters || endSnap.snapDistanceMeters > maxSnapMeters) {
            return OsmRouteResult.NoCoveringGraph(
                "No cached OSM streets within ${maxSnapMeters.toInt()}m of selected points.",
            )
        }

        // Build virtual adjacency overlay for snapped start/end segments without mutating base graph
        val virtualNodes = HashMap<Long, OsmGraphNode>(2).apply {
            put(VIRTUAL_START_ID, OsmGraphNode(VIRTUAL_START_ID, startSnap.projLat, startSnap.projLon))
            put(VIRTUAL_END_ID, OsmGraphNode(VIRTUAL_END_ID, endSnap.projLat, endSnap.projLon))
        }
        val extraFromVirtual = HashMap<Long, MutableList<OsmGraphEdge>>()
        val reverseToEnd = HashMap<Long, MutableList<OsmGraphEdge>>()

        fun resolveNode(id: Long): OsmGraphNode? = virtualNodes[id] ?: graph.nodes[id]

        val sEdge = startSnap.edge
        val eEdge = endSnap.edge
        val sFrom = graph.nodes[sEdge.fromId]!!
        val sTo = graph.nodes[sEdge.toId]!!
        val dStartToFrom = GeoMath.haversineDistanceMeters(startSnap.projLat, startSnap.projLon, sFrom.lat, sFrom.lon)
        val dStartToTo = GeoMath.haversineDistanceMeters(startSnap.projLat, startSnap.projLon, sTo.lat, sTo.lon)

        val startList = extraFromVirtual.getOrPut(VIRTUAL_START_ID) { mutableListOf() }
        // Only traverse backward to sFrom if reverse direction exists on that edge
        val hasReverseStart = graph.adjacency[sEdge.toId]?.any { it.toId == sEdge.fromId } == true
        if (hasReverseStart) {
            startList.add(
                OsmGraphEdge(VIRTUAL_START_ID, sEdge.fromId, dStartToFrom, sEdge.costMultiplier, sEdge.highwayType, sEdge.name),
            )
        }
        startList.add(
            OsmGraphEdge(VIRTUAL_START_ID, sEdge.toId, dStartToTo, sEdge.costMultiplier, sEdge.highwayType, sEdge.name),
        )

        val eFrom = graph.nodes[eEdge.fromId]!!
        val eTo = graph.nodes[eEdge.toId]!!
        val dFromToEnd = GeoMath.haversineDistanceMeters(eFrom.lat, eFrom.lon, endSnap.projLat, endSnap.projLon)
        val dToToEnd = GeoMath.haversineDistanceMeters(eTo.lat, eTo.lon, endSnap.projLat, endSnap.projLon)

        reverseToEnd.getOrPut(eEdge.fromId) { mutableListOf() }.add(
            OsmGraphEdge(eEdge.fromId, VIRTUAL_END_ID, dFromToEnd, eEdge.costMultiplier, eEdge.highwayType, eEdge.name),
        )
        val hasReverseEnd = graph.adjacency[eEdge.toId]?.any { it.toId == eEdge.fromId } == true
        if (hasReverseEnd) {
            reverseToEnd.getOrPut(eEdge.toId) { mutableListOf() }.add(
                OsmGraphEdge(eEdge.toId, VIRTUAL_END_ID, dToToEnd, eEdge.costMultiplier, eEdge.highwayType, eEdge.name),
            )
        }

        // Direct segment connection if start and end snapped onto the same street segment
        val sameUndirectedEdge = (sEdge.fromId == eEdge.fromId && sEdge.toId == eEdge.toId) ||
            (sEdge.fromId == eEdge.toId && sEdge.toId == eEdge.fromId)
        if (sameUndirectedEdge) {
            val directDist = GeoMath.haversineDistanceMeters(
                startSnap.projLat,
                startSnap.projLon,
                endSnap.projLat,
                endSnap.projLon,
            )
            startList.add(
                OsmGraphEdge(VIRTUAL_START_ID, VIRTUAL_END_ID, directDist, sEdge.costMultiplier, sEdge.highwayType, sEdge.name),
            )
        }

        // Standard A* search with admissible heuristic h(n) = haversine(n, goal) * MIN_COST_MULTIPLIER
        val heuristicScale = OsmOverpassParser.minCostMultiplier()
        val gScore = HashMap<Long, Double>()
        val cameFromNode = HashMap<Long, Long>()
        val cameViaEdge = HashMap<Long, OsmGraphEdge>()
        val closed = HashSet<Long>()
        val open = PriorityQueue<QueueEntry>()

        fun heuristic(nodeId: Long): Double {
            val n = resolveNode(nodeId) ?: return Double.MAX_VALUE
            return GeoMath.haversineDistanceMeters(n.lat, n.lon, endSnap.projLat, endSnap.projLon) * heuristicScale
        }

        gScore[VIRTUAL_START_ID] = 0.0
        open.add(QueueEntry(VIRTUAL_START_ID, heuristic(VIRTUAL_START_ID)))

        var explored = 0
        var reached = false

        while (open.isNotEmpty()) {
            val current = open.poll() ?: break
            val u = current.nodeId
            if (!closed.add(u)) continue
            explored++

            if (u == VIRTUAL_END_ID) {
                reached = true
                break
            }

            val baseEdges = graph.adjacency[u].orEmpty()
            val vStartEdges = extraFromVirtual[u].orEmpty()
            val vEndEdges = reverseToEnd[u].orEmpty()

            val currentG = gScore[u] ?: continue

            fun visitEdges(edges: List<OsmGraphEdge>) {
                for (edge in edges) {
                    val v = edge.toId
                    if (v in closed) continue
                    val tentativeG = currentG + edge.weightedCost
                    val prevG = gScore[v]
                    if (prevG == null || tentativeG < prevG) {
                        gScore[v] = tentativeG
                        cameFromNode[v] = u
                        cameViaEdge[v] = edge
                        open.add(QueueEntry(v, tentativeG + heuristic(v)))
                    }
                }
            }

            visitEdges(vEndEdges)
            visitEdges(vStartEdges)
            visitEdges(baseEdges)
        }

        if (!reached) {
            return OsmRouteResult.NoPathFound("No connected walking route found between these two points.")
        }

        // Reconstruct coordinates + street names
        val rawNodes = mutableListOf<RouteCoord>()
        val streetList = mutableListOf<String>()
        var cursor: Long? = VIRTUAL_END_ID
        while (cursor != null) {
            val n = resolveNode(cursor)
            if (n != null) {
                rawNodes.add(RouteCoord(n.lat, n.lon))
            }
            cameViaEdge[cursor]?.name?.let { streetList.add(it) }
            cursor = cameFromNode[cursor]
        }
        rawNodes.reverse()
        streetList.reverse()

        val fullPoints = buildList {
            add(RouteCoord(startLat, startLon, label = "Start"))
            rawNodes.forEach { pt ->
                val lastPt = lastOrNull()
                if (lastPt == null || GeoMath.haversineDistanceMeters(lastPt.lat, lastPt.lon, pt.lat, pt.lon) >= 0.5) {
                    add(pt)
                }
            }
            val endPt = RouteCoord(endLat, endLon, label = "Destination")
            val lastPt = lastOrNull()
            if (lastPt == null || GeoMath.haversineDistanceMeters(lastPt.lat, lastPt.lon, endPt.lat, endPt.lon) >= 0.5) {
                add(endPt)
            }
        }

        var totalDistM = 0.0
        for (i in 0 until fullPoints.size - 1) {
            totalDistM += GeoMath.haversineDistanceMeters(
                fullPoints[i].lat,
                fullPoints[i].lon,
                fullPoints[i + 1].lat,
                fullPoints[i + 1].lon,
            )
        }
        val effectiveSpeed = walkingSpeedMps.coerceAtLeast(0.5f).toDouble()
        val durationSec = (totalDistM / effectiveSpeed).toLong().coerceAtLeast(1L)

        val distinctStreets = streetList.fold(mutableListOf<String>()) { acc, name ->
            if (acc.lastOrNull() != name) acc.add(name)
            acc
        }

        return OsmRouteResult.Success(
            WalkingRoute(
                startPoint = RouteCoord(startLat, startLon, "Start"),
                endPoint = RouteCoord(endLat, endLon, "Destination"),
                points = fullPoints,
                distanceMeters = totalDistM,
                estimatedDurationSeconds = durationSec,
                exploredNodes = explored,
                streetNames = distinctStreets,
                usedOfflineCache = usedOfflineCache,
            ),
        )
    }

    private fun snapToNearestEdge(
        graph: OsmRoadGraph,
        targetLat: Double,
        targetLon: Double,
    ): SnappedSegment? {
        val cosLat = cos(Math.toRadians(targetLat)).coerceAtLeast(0.05)
        var best: SnappedSegment? = null
        var bestDist = Double.MAX_VALUE

        graph.adjacency.values.forEach { edgeList ->
            edgeList.forEach { edge ->
                val u = graph.nodes[edge.fromId] ?: return@forEach
                val v = graph.nodes[edge.toId] ?: return@forEach
                val (pLat, pLon, dist) = projectOntoSegment(
                    targetLat = targetLat,
                    targetLon = targetLon,
                    aLat = u.lat,
                    aLon = u.lon,
                    bLat = v.lat,
                    bLon = v.lon,
                    cosLat = cosLat,
                )
                if (dist < bestDist) {
                    bestDist = dist
                    best = SnappedSegment(edge, pLat, pLon, dist)
                }
            }
        }
        return best
    }

    private fun projectOntoSegment(
        targetLat: Double,
        targetLon: Double,
        aLat: Double,
        aLon: Double,
        bLat: Double,
        bLon: Double,
        cosLat: Double,
    ): Triple<Double, Double, Double> {
        val ax = aLon * cosLat
        val ay = aLat
        val bx = bLon * cosLat
        val by = bLat
        val px = targetLon * cosLat
        val py = targetLat

        val dx = bx - ax
        val dy = by - ay
        val lenSq = dx * dx + dy * dy
        val t = if (lenSq < 1e-18) {
            0.0
        } else {
            (((px - ax) * dx + (py - ay) * dy) / lenSq).coerceIn(0.0, 1.0)
        }
        val projLat = aLat + t * (bLat - aLat)
        val projLon = aLon + t * (bLon - aLon)
        val distM = GeoMath.haversineDistanceMeters(targetLat, targetLon, projLat, projLon)
        return Triple(projLat, projLon, distM)
    }
}
