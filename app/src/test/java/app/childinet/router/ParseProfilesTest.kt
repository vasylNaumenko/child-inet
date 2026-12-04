package app.childinet.router

import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Test

class ParseProfilesTest {
    // Shape of a real patrol_owner_list response (AX23 v2, fw 1.10.2), trimmed, with made-up values.
    private val response = """
        [{
          "owner_id": "0", "name": "Tablet", "internet_blocked": false, "website_type": "black",
          "client_list": [{"device_id": "AABBCC000001", "owner_id": "0", "name": "iPad", "client_type": "Tablet", "mac": "aa-bb-cc-00-00-01"}]
        }, {
          "owner_id": 1, "name": "", "internet_blocked": true, "client_list": []
        }, {
          "name": "no id, skipped"
        }]
    """.trimIndent()

    @Test
    fun parsesRealShape() {
        val profiles = TpLinkClient.parseProfiles(JSONArray(response))
        assertEquals(
            listOf(
                Profile("0", "Tablet", false, listOf(ProfileDevice("iPad", "AA-BB-CC-00-00-01"))),
                Profile("1", "#1", true, emptyList()),
            ),
            profiles,
        )
    }

    @Test
    fun emptyListComesAsObject() =
        assertEquals(emptyList<Profile>(), TpLinkClient.parseProfiles(JSONObject("{}")))
}
