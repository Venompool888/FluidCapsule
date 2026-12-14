package io.github.venompool888.fluidcapsule.settings

enum class DownloadRingMode(val storageValue: String) {
    PERCENT("percent"),
    SIZE("size"),
    ;

    companion object {
        fun fromStorageValue(raw: String?): DownloadRingMode = when (raw?.trim()?.lowercase()) {
            "size", "bytes", "mb", "gb" -> SIZE
            else -> PERCENT
        }
    }
}
