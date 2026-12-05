package io.github.agautheron.famstock.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import coil3.network.NetworkHeaders
import coil3.network.httpHeaders
import coil3.request.ImageRequest
import io.github.agautheron.famstock.core.Item
import java.io.File

/**
 * Picture of an item: a picture not uploaded yet, else the cached thumbnail
 * (works offline), with the server picture on top when [full] or not cached.
 */
@Composable
fun ItemPicture(
    item: Item,
    thumbFile: File?,
    access: PhotoAccess?,
    full: Boolean,
    placeholder: String,
    modifier: Modifier = Modifier,
    contentScale: ContentScale = ContentScale.Crop,
) {
    val context = LocalContext.current
    Box(modifier, contentAlignment = Alignment.Center) {
        val local = item.localPhoto?.let(::File)
        when {
            local != null -> AsyncImage(model = local, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
            item.hasPhoto && !item.isLocal -> {
                if (thumbFile != null) {
                    AsyncImage(model = thumbFile, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
                }
                if (access != null && (full || thumbFile == null)) {
                    val request = remember(item.id, item.revision, full, access) {
                        val headers = NetworkHeaders.Builder().apply { access.headers.forEach { (k, v) -> set(k, v) } }.build()
                        ImageRequest.Builder(context)
                            .data(access.url(item.id, item.revision, thumb = !full))
                            .httpHeaders(headers)
                            .build()
                    }
                    AsyncImage(model = request, contentDescription = null, contentScale = contentScale, modifier = Modifier.fillMaxSize())
                }
            }
            else -> Text(placeholder.ifBlank { "📦" }, fontSize = 44.sp)
        }
    }
}
