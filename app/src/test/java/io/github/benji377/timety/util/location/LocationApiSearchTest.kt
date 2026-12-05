package io.github.benji377.timety.util.location

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.test.core.app.ApplicationProvider
import com.sun.net.httpserver.HttpServer
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowNetworkCapabilities
import java.net.InetSocketAddress

/**
 * The location picker's search against a Photon-style server running on this machine: what it
 * sends, what it makes of the answer, and how a server error comes back.
 */
@RunWith(RobolectricTestRunner::class)
class LocationApiSearchTest {
    private lateinit var server: HttpServer
    private var status = 200
    private var response = ""
    private var lastQuery: String? = null
    private var lastUserAgent: String? = null

    @Before
    fun startServer() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0).apply {
            createContext("/api/") { exchange ->
                lastQuery = exchange.requestURI.rawQuery
                lastUserAgent = exchange.requestHeaders.getFirst("User-Agent")
                val bytes = response.toByteArray()
                exchange.sendResponseHeaders(status, if (bytes.isEmpty()) -1 else bytes.size.toLong())
                exchange.responseBody.use { it.write(bytes) }
            }
            start()
        }
    }

    @After
    fun stopServer() = server.stop(0)

    private val endpoint get() = "http://127.0.0.1:${server.address.port}/api"

    @Test
    fun search_returnsTheFeatures_andEncodesTheQuery() {
        response = """{"features":[
            {"properties":{"name":"Café Central","city":"Vienna","country":"Austria","osm_value":"cafe"},
             "geometry":{"coordinates":[16.36,48.21]}},
            {"properties":{"street":"Main St","housenumber":"4"}}
        ]}"""

        val features = runBlocking { LocationApi.search(endpoint, "  café & co ", Dispatchers.IO, limit = 3) }

        assertEquals(2, features.size)
        assertEquals("q=caf%C3%A9+%26+co&limit=3", lastQuery)
        assertTrue(lastUserAgent!!.startsWith("timety/"))
        val place = LocationApi.toPlace(features[0], "Café Central")
        assertEquals("Cafe • Vienna", place.details)
        assertEquals("Austria", place.country)
        assertEquals(48.21, place.latitude!!, 1e-9)
        assertEquals(16.36, place.longitude!!, 1e-9)
        assertEquals("Main St 4", LocationApi.primaryName(features[1].getJSONObject("properties")))
    }

    @Test
    fun search_withNoFeatures_isEmpty() {
        response = """{"type":"FeatureCollection"}"""
        assertTrue(runBlocking { LocationApi.search("$endpoint/", "nowhere", Dispatchers.IO) }.isEmpty())
    }

    @Test
    fun aServerError_comesBackWithItsCode() {
        status = 503
        try {
            runBlocking { LocationApi.search(endpoint, "x", Dispatchers.IO) }
            fail("expected a server error")
        } catch (e: LocationServerException) {
            assertEquals(503, e.code)
        }
    }

    @Test
    fun isOnline_followsTheActiveNetwork() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val manager = context.getSystemService(ConnectivityManager::class.java)
        val network = manager.activeNetwork
        val shadow = shadowOf(manager)

        shadow.setNetworkCapabilities(
            network,
            ShadowNetworkCapabilities.newInstance().also {
                shadowOf(it).addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            },
        )
        assertTrue(LocationApi.isOnline(context))

        shadow.setNetworkCapabilities(network, ShadowNetworkCapabilities.newInstance())
        assertFalse(LocationApi.isOnline(context))

        shadow.setDefaultNetworkActive(false)
        shadow.setActiveNetworkInfo(null)
        shadow.clearAllNetworks()
        assertFalse(LocationApi.isOnline(context))
    }
}
