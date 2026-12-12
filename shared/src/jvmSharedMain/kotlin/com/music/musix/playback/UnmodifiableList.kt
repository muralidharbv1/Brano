package com.music.musix.playback

internal actual fun <T> unmodifiableList(list: List<T>): List<T> = java.util.Collections.unmodifiableList(list)
