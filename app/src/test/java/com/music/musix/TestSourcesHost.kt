package com.music.musix

import com.music.musix.data.sources.AndroidSourcesBehaviour
import com.music.musix.data.sources.SourceRegistry

/** The phone's decoder/player answers without the encrypted store, which needs a Context. */
fun useAndroidSourcesHost() {
    SourceRegistry.host = object : AndroidSourcesBehaviour() {
        override var storedSources: String? = null
        override var jioSaavnOptInDone = false
    }
}
