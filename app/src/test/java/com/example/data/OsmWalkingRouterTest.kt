package com.example.data

import com.example.hal.LatLonBounds
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OsmWalkingRouterTest {

    @Test
    fun `OsmOverpassParser filters inaccessible roads and honors oneway_foot`() {
        val sampleOverpass = """
            {
              "elements": [
                {"type":"node","id":1,"lat":37.4220,"lon":-122.0840},
                {"type":"node","id":2,"lat":37.4230,"lon":-122.0840},
                {"type":"node","id":3,"lat":37.4230,"lon":-122.0830},
                {"type":"node","id":4,"lat":37.4240,"lon":-122.0840},
                {"type":"way","id":100,"nodes":[1,2],"tags":{"highway":"footway","name":"Creek Trail"}},
                {"type":"way","id":101,"nodes":[2,3],"tags":{"highway":"residential","name":"Elm St","oneway:foot":"yes"}},
                {"type":"way","id":102,"nodes":[2,4],"tags":{"highway":"service","access":"private"}}
              ]
            }
        """.trimIndent()

        val graph = OsmOverpassParser.parseOverpassJson(sampleOverpass)
        // Node 4 is only connected via access=private road, so it should not be present
        assertTrue(graph.nodes.containsKey(1L))
        assertTrue(graph.nodes.containsKey(2L))
        assertTrue(graph.nodes.containsKey(3L))
        assertTrue(!graph.nodes.containsKey(4L))

        // Footway 1<->2 is bidirectional
        assertTrue(graph.adjacency[1L].orEmpty().any { it.toId == 2L && it.name == "Creek Trail" })
        assertTrue(graph.adjacency[2L].orEmpty().any { it.toId == 1L })

        // Elm St is oneway:foot=yes (2 -> 3 allowed, 3 -> 2 disallowed)
        assertTrue(graph.adjacency[2L].orEmpty().any { it.toId == 3L && it.name == "Elm St" })
        assertTrue(graph.adjacency[3L].orEmpty().none { it.toId == 2L })
    }

    @Test
    fun `OsmAStarRouter selects lower-cost pedestrian footway route and supports mid-edge snapping`() {
        // Two routes from node 1 (south-west) to node 3 (north-east):
        // Upper branch 1 -> 2 -> 3 is footway (0.95 cost) with Street names "North Footpath" & "Park Walk"
        // Lower branch 1 -> 4 -> 3 has slightly longer length AND primary road cost (1.25)
        val overpass = """
            {
              "elements": [
                {"type":"node","id":1,"lat":37.4200,"lon":-122.0860},
                {"type":"node","id":2,"lat":37.4220,"lon":-122.0860},
                {"type":"node","id":3,"lat":37.4220,"lon":-122.0830},
                {"type":"node","id":4,"lat":37.4195,"lon":-122.0825},
                {"type":"way","id":201,"nodes":[1,2],"tags":{"highway":"footway","name":"North Footpath"}},
                {"type":"way","id":202,"nodes":[2,3],"tags":{"highway":"pedestrian","name":"Park Walk"}},
                {"type":"way","id":203,"nodes":[1,4,3],"tags":{"highway":"primary","name":"Busy Arterial"}}
              ]
            }
        """.trimIndent()

        val graph = OsmOverpassParser.parseOverpassJson(overpass)
        // Start slightly off node 1, End along segment 2->3 near node 3
        val result = OsmAStarRouter.findWalkingPath(
            graph = graph,
            startLat = 37.4201,
            startLon = -122.08595,
            endLat = 37.42195,
            endLon = -122.0831,
            walkingSpeedMps = 1.4f,
            usedOfflineCache = true,
        )

        assertTrue("Expected Success, got $result", result is OsmRouteResult.Success)
        val route = (result as OsmRouteResult.Success).route
        assertTrue(route.usedOfflineCache)
        assertTrue(route.distanceMeters > 200.0)
        assertTrue(route.estimatedDurationSeconds > 100L)
        assertTrue(route.points.size >= 4)
        assertTrue(route.streetNames.contains("North Footpath"))
        assertTrue(route.streetNames.contains("Park Walk"))
    }

    @Test
    fun `OsmAStarRouter returns NoPathFound when graph components are disconnected`() {
        val overpass = """
            {
              "elements": [
                {"type":"node","id":1,"lat":37.4200,"lon":-122.0860},
                {"type":"node","id":2,"lat":37.4205,"lon":-122.0860},
                {"type":"node","id":3,"lat":37.4220,"lon":-122.0830},
                {"type":"node","id":4,"lat":37.4225,"lon":-122.0830},
                {"type":"way","id":301,"nodes":[1,2],"tags":{"highway":"residential","name":"West Side"}},
                {"type":"way","id":302,"nodes":[3,4],"tags":{"highway":"residential","name":"East Side"}}
              ]
            }
        """.trimIndent()

        val graph = OsmOverpassParser.parseOverpassJson(overpass)
        val result = OsmAStarRouter.findWalkingPath(
            graph = graph,
            startLat = 37.4202,
            startLon = -122.0860,
            endLat = 37.4222,
            endLon = -122.0830,
        )
        assertTrue(result is OsmRouteResult.NoPathFound)
    }

    @Test
    fun `OsmRoadGraph JSON serialization round-trips cleanly and merges sector graphs`() {
        val g1 = OsmOverpassParser.parseOverpassJson(
            """
            {
              "elements": [
                {"type":"node","id":10,"lat":12.971,"lon":77.594},
                {"type":"node","id":11,"lat":12.972,"lon":77.594},
                {"type":"way","id":1,"nodes":[10,11],"tags":{"highway":"path","name":"Sector One"}}
              ]
            }
            """.trimIndent(),
            LatLonBounds(12.96, 12.98, 77.58, 77.60),
        )
        val raw = g1.toStorageJson()
        val decoded = OsmRoadGraph.fromStorageJson(raw)
        assertNotNull(decoded)
        assertEquals(g1.nodeCount, decoded!!.nodeCount)
        assertEquals(g1.edgeCount, decoded.edgeCount)
        assertEquals(12.96, decoded.bounds!!.minLat, 1e-6)

        val g2 = OsmOverpassParser.parseOverpassJson(
            """
            {
              "elements": [
                {"type":"node","id":11,"lat":12.972,"lon":77.594},
                {"type":"node","id":12,"lat":12.973,"lon":77.595},
                {"type":"way","id":2,"nodes":[11,12],"tags":{"highway":"footway","name":"Sector Two"}}
              ]
            }
            """.trimIndent(),
        )
        val merged = OsmRoadGraph.merge(listOf(decoded, g2))
        assertEquals(3, merged.nodeCount)

        val routed = OsmAStarRouter.findWalkingPath(
            graph = merged,
            startLat = 12.9710,
            startLon = 77.5940,
            endLat = 12.9730,
            endLon = 77.5950,
        )
        assertTrue(routed is OsmRouteResult.Success)
    }
}
