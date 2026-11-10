package com.feurstagram.patches.messages_stories

import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.resourcePatch
import com.feurstagram.patches.shared.Constants.COMPATIBILITY_INSTAGRAM

/** Bundled in the patch jar, copied to the same path under the APK's assets. */
private const val SCREENSHOT = "feurstagram/messages_stories.jpg"

// The extension is code only, so the screenshot for the optional Direct stories
// tray travels in the patch jar and is written into the APK's assets, where the
// extension opens it with AssetManager.
@Suppress("unused")
val messages_storiesAssetsPatch = resourcePatch(
    name = "MessagesStories assets",
    description = "Adds the bundled screenshot for the optional stories-in-Messages tray.",
    default = true,
) {
    compatibleWith(COMPATIBILITY_INSTAGRAM)

    execute {
        val bytes = object {}.javaClass.classLoader.getResourceAsStream(SCREENSHOT)?.use { it.readBytes() }
            ?: throw PatchException("$SCREENSHOT is missing from the patch bundle")
        val target = get("assets/$SCREENSHOT")
        target.parentFile.mkdirs()
        target.writeBytes(bytes)
    }
}
