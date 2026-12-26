package filehub.android.ui

import android.net.Uri
import io.noties.markwon.AbstractMarkwonPlugin
import io.noties.markwon.image.ImageItem
import io.noties.markwon.image.ImagesPlugin
import io.noties.markwon.image.SchemeHandler
import io.noties.markwon.MarkwonConfiguration
import org.commonmark.node.Image
import org.commonmark.node.Node
import org.commonmark.parser.Parser
import org.commonmark.parser.PostProcessor

internal const val LOCAL_MARKDOWN_IMAGE_PREFIX = "filehub-local://local/"

internal data class LocalMarkdownContext(
    val resolveLink: (String) -> String?,
    val resolveImage: (String) -> String?,
    val loadImage: (String) -> ImageItem?,
)

internal fun localMarkdownImagesPlugin(context: LocalMarkdownContext): ImagesPlugin =
    ImagesPlugin.create { plugin ->
        plugin.addSchemeHandler(LocalImageSchemeHandler(context))
        plugin.addSchemeHandler(anonymousImageSchemeHandler())
    }

private class LocalImageSchemeHandler(
    private val context: LocalMarkdownContext,
) : SchemeHandler() {
    override fun supportedSchemes(): Collection<String> = listOf("filehub-local")

    override fun handle(raw: String, uri: Uri): ImageItem =
        context.loadImage(raw)
            ?: throw IllegalStateException("Could not load local Markdown image")
}

private fun localMarkdownPostProcessor(context: LocalMarkdownContext): PostProcessor =
    PostProcessor { node ->
        rewriteLocalImages(context, node)
        node
    }

private fun rewriteLocalImages(context: LocalMarkdownContext, root: Node) {
    var child = root.firstChild
    while (child != null) {
        val next = child.next
        if (child is Image) {
            context.resolveImage(child.destination)?.let { child.destination = it }
        }
        rewriteLocalImages(context, child)
        child = next
    }
}

internal class LocalMarkdownImagePlugin(
    private val context: LocalMarkdownContext,
    private val maxImageWidthPx: Int,
) : AbstractMarkwonPlugin() {
    override fun configureParser(builder: Parser.Builder) {
        builder.postProcessor(localMarkdownPostProcessor(context))
    }

    override fun configureConfiguration(builder: MarkwonConfiguration.Builder) {
        builder.imageSizeResolver(BoundedImageSizeResolver(maxImageWidthPx))
    }
}
