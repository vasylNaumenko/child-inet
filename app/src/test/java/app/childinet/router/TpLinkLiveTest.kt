package app.childinet.router

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Checks against a real router, read-only: login → profiles → logout.
 * Run: RUN_LIVE_ROUTER_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*TpLinkLiveTest*' --rerun
 * Address and password come from .env.secret in the project root (see .env.secret.example).
 */
class TpLinkLiveTest {

    private fun secrets(): Map<String, String> {
        val file = listOf(File("../.env.secret"), File(".env.secret")).firstOrNull { it.isFile } ?: return emptyMap()
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"") }
    }

    /** A client for the router from .env.secret; skips the test unless [flag] is set to 1. */
    private fun client(flag: String): TpLinkClient {
        assumeTrue("$flag is not set", System.getenv(flag) == "1")
        val s = secrets()
        val password = s["TPLINK_PASSWORD"].orEmpty()
        assumeTrue("No TPLINK_PASSWORD in .env.secret", password.isNotEmpty())
        return TpLinkClient(s["TPLINK_HOST"].orEmpty().ifEmpty { "192.168.0.1" }, password)
    }

    @Test
    fun readProfiles() {
        val client = client("RUN_LIVE_ROUTER_TEST")
        val state = runBlocking { client.state() }
        println("LIVE parental controls on: ${state.parentalControlsOn}")
        println("LIVE profiles: ${state.profiles.size}")
        state.profiles.forEach { p ->
            val fullDays = p.allowedHours?.count { day -> day.all { it } }
            println("LIVE  [${p.id}] ${p.name} blocked=${p.internetBlocked} allowedFullDays=$fullDays/7 devices=${p.devices}")
        }
        if (System.getenv("LIVE_RAW") == "1") {
            println("LIVE raw owner list:\n" + runBlocking { client.debugCall("/admin/smart_network?form=patrol_owner_list", "load") })
        }
    }

    /**
     * Dumps arbitrary read-only endpoints, for debugging. Each item is `path@operation` (read or load), e.g.
     * LIVE_DUMP='/admin/access_control?form=mode@read,/admin/dhcps?form=client@load'
     * Run together with RUN_LIVE_ROUTER_TEST=1. Note: each call logs out an admin logged in elsewhere.
     */
    @Test
    fun dumpEndpoints() {
        val spec = System.getenv("LIVE_DUMP").orEmpty()
        assumeTrue("LIVE_DUMP is not set", spec.isNotBlank())
        val client = client("RUN_LIVE_ROUTER_TEST")
        spec.split(',').map { it.trim() }.filter { it.isNotEmpty() }.forEach { item ->
            val path = item.substringBefore('@')
            val operation = item.substringAfter('@', "read")
            val result = runCatching { runBlocking { client.debugCall(path, operation) } }
            println("LIVE dump $path ($operation):\n" + result.getOrElse { "ERROR ${it.message}" })
        }
    }

    /**
     * Changes the router state: pauses the profile for LIVE_HOLD_SECONDS, then always resumes it.
     * Run: RUN_LIVE_ROUTER_WRITE=1 LIVE_PROFILE_ID=0 LIVE_HOLD_SECONDS=20 ./gradlew ... --tests '*TpLinkLiveTest.pauseAndResume'
     */
    @Test
    fun pauseAndResume() {
        val client = client("RUN_LIVE_ROUTER_WRITE")
        val id = System.getenv("LIVE_PROFILE_ID") ?: "0"
        val hold = (System.getenv("LIVE_HOLD_SECONDS") ?: "20").toLong()

        fun blocked() = runBlocking { client.state() }.profiles.firstOrNull { it.id == id }?.internetBlocked

        println("LIVE before: blocked=${blocked()}")
        try {
            runBlocking { client.setInternetBlocked(id, true) }
            println("LIVE paused: blocked=${blocked()} — holding for $hold s")
            Thread.sleep(hold * 1000)
        } finally {
            runBlocking { client.setInternetBlocked(id, false) }
            println("LIVE resumed: blocked=${blocked()}")
        }
    }
}
