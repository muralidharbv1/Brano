package com.music.musix.platform

import okio.Path
import java.io.File

internal actual fun touchFile(path: Path): Boolean =
    runCatching { File(path.toString()).setLastModified(System.currentTimeMillis()) }.getOrDefault(false)
