package filehub.android.ui

import android.graphics.Rect
import android.net.Uri
import filehub.android.core.model.resolveMarkdownImage
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.image.AsyncDrawable
import io.noties.markwon.image.ImageItem
import io.noties.markwon.image.ImageSizeResolver
import io.noties.markwon.image.ImagesPlugin
import io.noties.markwon.image.SchemeHandler
import io.noties.markwon.MarkwonConfiguration
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Request
import org.commonmark.node.Image
import org.commonmark.node.Node
import org.commonmark.parser.Parser
import org.commonmark.parser.PostProcessor
import java.util.concurrent.TimeUnit

data class MarkdownImageContext(
    val baseUrl: String,
    val rootId: Long,
    val markdownPath: String,
    val token: String?,
) {
    fun urlFor(src: String): String? {
        val path = resolveMarkdownImage(src, rootId, markdownPath) ?: return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        return base.resolve(path)?.toString()
    }

    /**
     * The bearer token is only attached to the configured FileHub origin.
     * External Markdown images are fetched anonymously.
     */
    fun tokenFor(url: String): String? {
        if (token.isNullOrBlank()) return null
        val target = url.toHttpUrlOrNull() ?: return null
        val base = baseUrl.toHttpUrlOrNull() ?: return null
        return if (target.sameOrigin(base)) token else null
    }
}

private fun HttpUrl.sameOrigin(other: HttpUrl): Boolean =
    scheme == other.scheme && host == other.host && port == other.port

internal fun markdownImagesPlugin(images: MarkdownImageContext): ImagesPlugin =
    ImagesPlugin.create { plugin ->
        plugin.addSchemeHandler(NetworkImageSchemeHandler { images.tokenFor(it) })
    }

internal fun anonymousImageSchemeHandler(): SchemeHandler =
    NetworkImageSchemeHandler { null }

internal fun markdownImagePostProcessor(images: MarkdownImageContext): PostProcessor =
    PostProcessor { node ->
        rewriteImages(images, node)
        node
    }

private fun rewriteImages(images: MarkdownImageContext, root: Node) {
    var child = root.firstChild
    while (child != null) {
        val next = child.next
        if (child is Image) {
            images.urlFor(child.destination)?.let { child.destination = it }
        }
        rewriteImages(images, child)
        child = next
    }
}

private class NetworkImageSchemeHandler(
    private val tokenForUrl: (String) -> String?,
) : SchemeHandler() {

    override fun supportedSchemes(): Collection<String> = listOf("http", "https")

    override fun handle(raw: String, uri: Uri): ImageItem {
        val request = Request.Builder()
            .url(raw)
            .header("Accept", "image/*")
            .header("User-Agent", USER_AGENT)
            .apply {
                tokenForUrl(raw)?.let { header("Authorization", "Bearer $it") }
            }
            .build()
        val response = try {
            client.newCall(request).execute()
        } catch (error: Throwable) {
            throw IllegalStateException("Could not load Markdown image", error)
        }
        if (!response.isSuccessful) {
            response.close()
            throw IllegalStateException("Markdown image returned HTTP ${response.code}")
        }
        val body = response.body ?: run {
            response.close()
            throw IllegalStateException("Markdown image has no body")
        }
        val contentType = body.contentType()?.let { type -> "${type.type}/${type.subtype}" }
        return ImageItem.withDecodingNeeded(contentType, body.byteStream())
    }

    private companion object {
        const val USER_AGENT = "FileHub-Android"

        val client: OkHttpClient by lazy {
            OkHttpClient.Builder()
                .connectTimeout(15, TimeUnit.SECONDS)
                .readTimeout(30, TimeUnit.SECONDS)
                .build()
        }
    }
}

/**
 * Markwon plugin that resolves relative image paths against the Markdown file
 * and loads them with the profile token on the FileHub origin only.
 */
internal class MarkdownImagePlugin(
    private val images: MarkdownImageContext,
    private val maxImageWidthPx: Int,
) : AbstractMarkwonPlugin() {
    override fun configureParser(builder: Parser.Builder) {
        builder.postProcessor(markdownImagePostProcessor(images))
    }

    override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
        builder.imageSizeResolver(BoundedImageSizeResolver(maxImageWidthPx))
    }
}

/**
 * Markwon resolves image bounds while the target TextView may still have a
 * canvas width of zero, which leaves camera screenshots at full 1080px width
 * and shifts the rest of the document off-screen. Fall back to the available
 * viewport width until layout provides the real one.
 */
internal class BoundedImageSizeResolver(
    private val fallbackWidthPx: Int,
) : ImageSizeResolver() {
    override fun resolveImageSize(drawable: AsyncDrawable): Rect {
        val bounds = drawable.result.bounds
        val width = bounds.width()
        val height = bounds.height()
        if (width <= 0 || height <= 0) return bounds
        val canvasWidth = drawable.lastKnownCanvasWidth
        val maxWidth = if (canvasWidth > 0) canvasWidth else fallbackWidthPx
        if (maxWidth <= 0 || width <= maxWidth) return bounds
        val targetHeight = (height.toLong() * maxWidth / width).toInt().coerceAtLeast(1)
        return Rect(0, 0, maxWidth, targetHeight)
    }
}
