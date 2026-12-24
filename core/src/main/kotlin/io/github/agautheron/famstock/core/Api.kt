package io.github.agautheron.famstock.core

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.decodeFromJsonElement
import kotlinx.serialization.json.encodeToJsonElement
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.Credentials as BasicAuth
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

/** The server answered with an error. Network failures are plain [java.io.IOException]s. */
open class ApiException(
    val status: Int,
    message: String,
    val errors: Map<String, String> = emptyMap(),
) : Exception(message)

/** 401: the app password was revoked or is wrong. */
class AuthException(message: String) : ApiException(401, message)

/** 409: the item changed on the server since `baseRevision`. */
class ConflictException(val current: Item, message: String) : ApiException(409, message)

/** A Nextcloud account as the API needs it. */
data class ServerLogin(val server: String, val loginName: String, val appPassword: String)

private val JSON_TYPE = "application/json; charset=utf-8".toMediaType()
private val JPEG_TYPE = "image/jpeg".toMediaType()

/**
 * Client of the Stock OCS API (`/ocs/v2.php/apps/famstock/api/v1`).
 * Blocking calls: run them on a background thread.
 */
class FamStockApi(private val login: ServerLogin, private val http: OkHttpClient) {
    private val json = FamStockJson
    private val server = normalizeServerUrl(login.server)
    val authorization: String = BasicAuth.basic(login.loginName, login.appPassword, Charsets.UTF_8)

    private fun url(path: String, query: Map<String, String> = emptyMap()): HttpUrl {
        val builder = "$server/ocs/v2.php/$path".toHttpUrl().newBuilder()
        query.forEach { (k, v) -> builder.addQueryParameter(k, v) }
        builder.addQueryParameter("format", "json")
        return builder.build()
    }

    private fun app(path: String, query: Map<String, String> = emptyMap()) = url("apps/famstock/api/v1/$path", query)

    /** Header set every authenticated request needs (also used to load pictures). */
    val headers: Map<String, String> = mapOf(
        "Authorization" to authorization,
        "OCS-APIRequest" to "true",
    )

    private fun request(url: HttpUrl, method: String = "GET", body: RequestBody? = null): Request =
        Request.Builder().url(url).method(method, body)
            .apply { headers.forEach { (k, v) -> header(k, v) } }
            .header("Accept", "application/json")
            .build()

    /** Runs a request and returns `ocs.data`, or throws an [ApiException]. */
    private fun call(request: Request): JsonElement {
        http.newCall(request).execute().use { response ->
            val text = response.body.string()
            val root = runCatching { json.parseToJsonElement(text).jsonObject }.getOrNull()
            val ocs = root?.get("ocs") as? JsonObject
            val data: JsonElement = ocs?.get("data") ?: JsonNull
            if (response.isSuccessful) {
                if (ocs == null) throw ApiException(response.code, "Unexpected answer from the server")
                return data
            }
            val dataObject = data as? JsonObject
            val message = dataObject?.get("message")?.jsonPrimitive?.contentOrNull
                ?: (ocs?.get("meta") as? JsonObject)?.get("message")?.jsonPrimitive?.contentOrNull
                ?: "HTTP ${response.code}"
            val errors = (dataObject?.get("errors") as? JsonObject)
                ?.mapValues { (_, v) -> (v as? JsonPrimitive)?.contentOrNull ?: v.toString() }
                ?: emptyMap()
            when (response.code) {
                401 -> throw AuthException(message)
                409 -> {
                    val current = dataObject?.get("current")
                    if (current != null) throw ConflictException(json.decodeFromJsonElement(current), message)
                }
            }
            throw ApiException(response.code, message, errors)
        }
    }

    private fun itemBody(fields: ItemFields, baseRevision: Int? = null): RequestBody {
        val obj = json.encodeToJsonElement(fields).jsonObject.toMutableMap()
        if (baseRevision != null) obj["baseRevision"] = JsonPrimitive(baseRevision)
        return JsonObject(obj).toString().toRequestBody(JSON_TYPE)
    }

    /** null when the Stock app is not installed (or disabled) on the server. */
    fun capability(): FamStockCapability? {
        val data = call(request(url("cloud/capabilities"))).jsonObject
        val famstock = (data["capabilities"] as? JsonObject)?.get("famstock") ?: return null
        return json.decodeFromJsonElement(famstock)
    }

    /** Display name of the logged-in user. */
    fun displayName(): String? {
        val data = call(request(url("cloud/user"))) as? JsonObject ?: return null
        return (data["displayname"] ?: data["display-name"])?.jsonPrimitive?.contentOrNull
    }

    fun categories(): List<Category> = json.decodeFromJsonElement(call(request(app("categories"))))

    /** Any allowed user may create a category; the server returns it with its key. */
    fun createCategory(category: NewCategory): Category =
        json.decodeFromJsonElement(call(request(app("categories"), "POST", json.encodeToString(NewCategory.serializer(), category).toRequestBody(JSON_TYPE))))

    /** Replaces the extra fields of a category (administrators only); known fields keep their key. */
    fun updateCategoryFields(id: Long, fields: List<CategoryField>): Category =
        json.decodeFromJsonElement(call(request(app("categories/$id"), "PUT", json.encodeToString(CategoryFieldsUpdate.serializer(), CategoryFieldsUpdate(fields)).toRequestBody(JSON_TYPE))))

    fun changes(since: Long?): Changes =
        json.decodeFromJsonElement(call(request(app("items", if (since != null) mapOf("since" to since.toString()) else emptyMap()))))

    fun item(id: Long): Item = json.decodeFromJsonElement(call(request(app("items/$id"))))

    fun create(fields: ItemFields): Item =
        json.decodeFromJsonElement(call(request(app("items"), "POST", itemBody(fields))))

    fun update(id: Long, fields: ItemFields, baseRevision: Int?): Item =
        json.decodeFromJsonElement(call(request(app("items/$id"), "PUT", itemBody(fields, baseRevision))))

    fun delete(id: Long, baseRevision: Int?): Item {
        val query = if (baseRevision != null) mapOf("baseRevision" to baseRevision.toString()) else emptyMap()
        return json.decodeFromJsonElement(call(request(app("items/$id", query), "DELETE")))
    }

    fun uploadPhoto(id: Long, file: File): Item {
        val body = MultipartBody.Builder().setType(MultipartBody.FORM)
            .addFormDataPart("photo", "photo.jpg", file.asRequestBody(JPEG_TYPE))
            .build()
        return json.decodeFromJsonElement(call(request(app("items/$id/photo"), "POST", body)))
    }

    fun removePhoto(id: Long): Item =
        json.decodeFromJsonElement(call(request(app("items/$id/photo"), "DELETE")))

    /** URL of an item picture; load it with [headers]. */
    fun photoUrl(id: Long, thumb: Boolean): String =
        "$server/ocs/v2.php/apps/famstock/api/v1/items/$id/photo" + if (thumb) "?size=thumb" else ""

    /** JPEG bytes of an item picture, or null if it has none. */
    fun photo(id: Long, thumb: Boolean): ByteArray? {
        val req = Request.Builder().url(photoUrl(id, thumb)).apply { headers.forEach { (k, v) -> header(k, v) } }.build()
        http.newCall(req).execute().use { response ->
            return when {
                response.isSuccessful -> response.body.bytes()
                response.code == 404 -> null
                response.code == 401 -> throw AuthException("HTTP 401")
                else -> throw ApiException(response.code, "HTTP ${response.code}")
            }
        }
    }

    /** Revokes the app password (logout). */
    fun revokeAppPassword() {
        call(request(url("core/apppassword"), "DELETE"))
    }
}

/**
 * Turns what a user types ("cloud.example.org", "https://x.org/nextcloud/index.php/apps/files")
 * into the base URL of the server ("https://cloud.example.org", "https://x.org/nextcloud").
 */
fun normalizeServerUrl(input: String): String {
    var url = input.trim()
    if (!url.contains("://")) url = "https://$url"
    url = url.substringBefore('?').substringBefore('#')
    for (marker in listOf("/index.php", "/apps/", "/login", "/ocs/", "/remote.php")) {
        val i = url.indexOf(marker, startIndex = url.indexOf("://") + 3)
        if (i >= 0) url = url.substring(0, i)
    }
    return url.trimEnd('/')
}

/** Links printed on Stock QR labels: `<server>[/index.php]/apps/famstock/item/<id>`. */
object ItemLinks {
    private val pattern = Regex("""^(https?://[^?#]+?)/(?:index\.php/)?apps/famstock/item/(\d+)/?(?:[?#].*)?$""", RegexOption.IGNORE_CASE)

    data class Link(val server: String, val itemId: Long)

    fun parse(text: String): Link? {
        val m = pattern.find(text.trim()) ?: return null
        val id = m.groupValues[2].toLongOrNull() ?: return null
        return Link(normalizeServerUrl(m.groupValues[1]), id)
    }

    fun build(server: String, itemId: Long) = "${normalizeServerUrl(server)}/index.php/apps/famstock/item/$itemId"

    /** Same server, ignoring the scheme, letter case and a trailing slash. */
    fun sameServer(a: String, b: String): Boolean {
        fun key(s: String) = normalizeServerUrl(s).substringAfter("://").lowercase()
        return key(a) == key(b)
    }
}
