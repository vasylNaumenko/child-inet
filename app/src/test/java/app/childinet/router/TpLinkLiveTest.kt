package app.childinet.router

import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Проверка на настоящем роутере, только чтение: вход → профили → выход.
 * Запуск: RUN_LIVE_ROUTER_TEST=1 ./gradlew :app:testDebugUnitTest --tests '*TpLinkLiveTest*' --rerun
 * Адрес и пароль — из .env.secret в корне проекта (см. .env.secret.example).
 */
class TpLinkLiveTest {

    private fun secrets(): Map<String, String> {
        val file = listOf(File("../.env.secret"), File(".env.secret")).firstOrNull { it.isFile } ?: return emptyMap()
        return file.readLines()
            .map { it.trim() }
            .filter { it.isNotEmpty() && !it.startsWith("#") && it.contains('=') }
            .associate { it.substringBefore('=').trim() to it.substringAfter('=').trim().removeSurrounding("\"") }
    }

    @Test
    fun readProfiles() {
        assumeTrue("RUN_LIVE_ROUTER_TEST не задан", System.getenv("RUN_LIVE_ROUTER_TEST") == "1")
        val s = secrets()
        val host = s["TPLINK_HOST"].orEmpty().ifEmpty { "192.168.0.1" }
        val password = s["TPLINK_PASSWORD"].orEmpty()
        assumeTrue("Нет TPLINK_PASSWORD в .env.secret", password.isNotEmpty())

        val client = TpLinkClient(host, password)
        val state = runBlocking { client.state() }
        println("LIVE parental controls on: ${state.parentalControlsOn}")
        println("LIVE profiles: ${state.profiles.size}")
        state.profiles.forEach { p ->
            println("LIVE  [${p.id}] ${p.name} blocked=${p.internetBlocked} devices=${p.devices}")
        }
        if (System.getenv("LIVE_RAW") == "1") {
            println("LIVE raw owner list:\n" + runBlocking { client.debugCall("/admin/smart_network?form=patrol_owner_list", "load") })
        }
    }

    /**
     * Меняет состояние роутера: пауза профиля на LIVE_HOLD_SECONDS, затем снятие паузы (в любом случае).
     * Запуск: RUN_LIVE_ROUTER_WRITE=1 LIVE_PROFILE_ID=0 LIVE_HOLD_SECONDS=20 ./gradlew ... --tests '*TpLinkLiveTest.pauseAndResume'
     */
    @Test
    fun pauseAndResume() {
        assumeTrue("RUN_LIVE_ROUTER_WRITE не задан", System.getenv("RUN_LIVE_ROUTER_WRITE") == "1")
        val s = secrets()
        val password = s["TPLINK_PASSWORD"].orEmpty()
        assumeTrue("Нет TPLINK_PASSWORD в .env.secret", password.isNotEmpty())
        val client = TpLinkClient(s["TPLINK_HOST"].orEmpty().ifEmpty { "192.168.0.1" }, password)
        val id = System.getenv("LIVE_PROFILE_ID") ?: "0"
        val hold = (System.getenv("LIVE_HOLD_SECONDS") ?: "20").toLong()

        fun blocked() = runBlocking { client.state() }.profiles.firstOrNull { it.id == id }?.internetBlocked

        println("LIVE before: blocked=${blocked()}")
        try {
            runBlocking { client.setInternetBlocked(id, true) }
            println("LIVE paused: blocked=${blocked()} — держу $hold с")
            Thread.sleep(hold * 1000)
        } finally {
            runBlocking { client.setInternetBlocked(id, false) }
            println("LIVE resumed: blocked=${blocked()}")
        }
    }
}
