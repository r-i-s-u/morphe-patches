package app.morphe.risu.patches.shared.layout.branding

import app.morphe.patcher.patch.patch
import app.morphe.patcher.patch.resourceFile
import app.morphe.util.inputStreamFromBundledResource
import java.nio.file.Files

/**
 * Copies the license and branding notice files to the target apk.
 */
internal val addLicensePatch = patch {
    execute {
        arrayOf(
            "MORPHE_BRANDING.TXT",
            "MORPHE_LICENSE.TXT",
            "MORPHE_LICENSE_NOTICE.TXT"
        ).forEach { sourceFileName ->
            val inputFileStream = inputStreamFromBundledResource(
                "license",
                sourceFileName
            )!!

            val targetFile = resourceFile(sourceFileName, false).toPath()

            // Multiple patch bundles can supply this patch, so the notice files may already
            // be present. Keep the existing file instead of failing the whole patch run.
            if (Files.exists(targetFile)) {
                inputFileStream.close()
                return@forEach
            }

            Files.copy(inputFileStream, targetFile)
        }
    }
}
