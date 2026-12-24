package io.github.agautheron.famstock.core

import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test

class ApiTest {
    private lateinit var web: MockWebServer
    private lateinit var api: FamStockApi

    @Before fun setUp() {
        web = MockWebServer()
        web.start()
        api = FamStockApi(ServerLogin(web.url("/").toString(), "léa", "app-pass"), OkHttpClient())
    }

    @After fun tearDown() = web.shutdown()

    private fun ocs(status: Int, data: String) = MockResponse().setResponseCode(status)
        .setHeader("Content-Type", "application/json")
        .setBody("""{"ocs":{"meta":{"status":"${if (status < 300) "ok" else "failure"}","statuscode":$status,"message":"OK"},"data":$data}}""")

    private val itemJson = """{"id":5,"category":"ski","name":"Skis","brand":null,"owner":"Léa","size":"140","quantity":1,
        "location":"Cave","state":"good","purchaseDate":null,"price":129.9,"notes":"","hasPhoto":false,
        "createdBy":"admin","createdAt":1,"updatedAt":2,"revision":3}"""

    @Test fun syncCallParsesTheEnvelope() {
        web.enqueue(ocs(200, """{"items":[$itemJson],"deleted":[9],"serverTime":1234,"full":false,
            "categories":[{"id":1,"key":"ski","name":"Skis","icon":"🎿","sizeLabel":"Length (cm)","sizeHint":"e.g. 150","sortOrder":0}]}"""))
        val changes = api.changes(1000)
        assertEquals(129.9, changes.items.single().price!!, 0.0)
        assertEquals("", changes.items.single().brand)
        assertEquals(listOf(9L), changes.deleted)
        assertEquals("Length (cm)", changes.categories.single().sizeLabel)
        val request = web.takeRequest()
        assertEquals("/ocs/v2.php/apps/famstock/api/v1/items?since=1000&format=json", request.path)
        assertEquals("true", request.getHeader("OCS-APIRequest"))
        assertTrue(request.getHeader("Authorization")!!.startsWith("Basic "))
    }

    @Test fun updateSendsTheBaseRevisionAndMapsConflicts() {
        web.enqueue(ocs(409, """{"message":"Modified","current":$itemJson}"""))
        try {
            api.update(5, ItemFields(category = "ski", name = "Skis"), 2)
            fail("conflict expected")
        } catch (e: ConflictException) {
            assertEquals(3, e.current.revision)
        }
        val body = web.takeRequest().body.readUtf8()
        assertTrue(body, body.contains("\"baseRevision\":2"))
        assertTrue(body, body.contains("\"purchaseDate\":null") || !body.contains("purchaseDate"))
    }

    @Test fun validationErrorsAreReported() {
        web.enqueue(ocs(400, """{"message":"Invalid data","errors":{"name":"The name is required."}}"""))
        try {
            api.create(ItemFields(category = "ski", name = ""))
            fail("error expected")
        } catch (e: ApiException) {
            assertEquals(400, e.status)
            assertEquals("The name is required.", e.errors["name"])
        }
    }

    @Test fun categoryFieldsAreSentWithTheirKeys() {
        web.enqueue(ocs(200, """{"id":4,"key":"livres","name":"Livres","fields":[{"key":"type","label":"Type","type":"choice","options":["Roman","Polar"]}]}"""))
        val saved = api.updateCategoryFields(4, listOf(CategoryField("type", "Type", "choice", listOf("Roman", "Polar"))))
        assertEquals(listOf("Roman", "Polar"), saved.fields.single().options)
        val request = web.takeRequest()
        assertEquals("PUT", request.method)
        assertEquals("/ocs/v2.php/apps/famstock/api/v1/categories/4?format=json", request.path)
        assertEquals("""{"fields":[{"key":"type","label":"Type","type":"choice","options":["Roman","Polar"]}]}""", request.body.readUtf8())
    }

    @Test fun optionsAreParsedAsTyped() {
        assertEquals(listOf("Roman", "Roman graphique", "BD"), parseOptions(" Roman, Roman graphique,,\nBD, roman "))
        assertEquals(emptyList<String>(), parseOptions(" , "))
    }

    @Test fun unauthorizedIsAnAuthException() {
        web.enqueue(ocs(401, "[]"))
        try {
            api.changes(null)
            fail("auth error expected")
        } catch (e: AuthException) {
            assertEquals(401, e.status)
        }
    }

    @Test fun missingCapabilityMeansAppNotInstalled() {
        web.enqueue(ocs(200, """{"version":{"major":35},"capabilities":{"core":{}}}"""))
        assertNull(api.capability())
        web.enqueue(ocs(200, """{"capabilities":{"famstock":{"version":"1.1.0","apiVersion":1,"access":true}}}"""))
        assertEquals(1, api.capability()?.apiVersion)
    }

    @Test fun loginFlowPollsUntilGranted() {
        val flow = LoginFlow(OkHttpClient())
        web.enqueue(MockResponse().setBody("""{"poll":{"token":"t0k","endpoint":"${web.url("/index.php/login/v2/poll")}"},"login":"${web.url("/index.php/login/v2/flow/abc")}"}"""))
        web.enqueue(MockResponse().setResponseCode(404).setBody("[]"))
        web.enqueue(MockResponse().setBody("""{"server":"https://cloud.example.org","loginName":"lea","appPassword":"secret"}"""))
        val start = flow.start(web.url("/").toString())
        assertNull(flow.poll(start))
        assertEquals("secret", flow.poll(start)?.appPassword)
        assertEquals("/index.php/login/v2", web.takeRequest().path)
        assertEquals("token=t0k", web.takeRequest().body.readUtf8())
    }

    @Test fun serverUrlsAreNormalised() {
        assertEquals("https://cloud.example.org", normalizeServerUrl("cloud.example.org"))
        assertEquals("https://x.org/nextcloud", normalizeServerUrl(" https://x.org/nextcloud/index.php/apps/files/ "))
        assertEquals("http://192.168.1.5:8080", normalizeServerUrl("http://192.168.1.5:8080/"))
    }

    @Test fun qrLinksAreParsed() {
        assertEquals(ItemLinks.Link("https://x.org/nextcloud", 42), ItemLinks.parse("https://x.org/nextcloud/index.php/apps/famstock/item/42"))
        assertEquals(ItemLinks.Link("https://cloud.example.org", 7), ItemLinks.parse("https://cloud.example.org/apps/famstock/item/7"))
        assertNull(ItemLinks.parse("https://cloud.example.org/apps/files/"))
        assertTrue(ItemLinks.sameServer("HTTPS://Cloud.Example.org/", "https://cloud.example.org"))
        assertEquals("https://x.org/index.php/apps/famstock/item/3", ItemLinks.build("https://x.org/", 3))
    }
}
