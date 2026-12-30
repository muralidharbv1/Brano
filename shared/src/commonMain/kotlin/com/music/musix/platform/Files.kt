package com.music.musix.platform

import okio.Path

/** Updates a file's last-modified time for LRU tracking without rewriting its contents. */
internal expect fun touchFile(path: Path): Boolean
