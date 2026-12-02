package filehub.android.ui

import android.content.Context
import coil3.request.ImageRequest
import filehub.android.core.model.ServerProfile

internal fun avatarCacheKey(profile: ServerProfile): String =
    "avatar:${profile.id}:${profile.userId}:${profile.username}:${profile.avatarVersion ?: 0}"

/**
 * Server 0.2.9 puts the user id in the avatar URL so a shared HTTP cache
 * cannot serve one account's avatar to another. The cache key above still
 * includes profile id/username as a client-side fallback.
 */
internal fun profileAvatarUrl(profile: ServerProfile): String? {
    val version = profile.avatarVersion?.takeIf { it > 0 } ?: return null
    return "${profile.baseUrl.trimEnd('/')}/api/v1/me/avatar?u=${profile.userId}&v=$version"
}

internal fun avatarImageRequest(
    context: Context,
    profile: ServerProfile,
    url: String,
): ImageRequest {
    val key = avatarCacheKey(profile)
    return ImageRequest.Builder(context)
        .data(url)
        .memoryCacheKey(key)
        .diskCacheKey(key)
        .build()
}
