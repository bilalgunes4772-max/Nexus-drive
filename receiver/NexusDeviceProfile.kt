package com.andrerinas.openheadunit.utils

/** A model hint is not a verified radio route. Do not choose a vendor transport from a name. */
internal object NexusDeviceProfile {
    fun looksLikeQf(vararg values: String): Boolean = values.any {
        val normalized = it.lowercase(java.util.Locale.ROOT)
        Regex("(^|[^a-z0-9])(k706|qf001|qf005)([^a-z0-9]|$)").containsMatchIn(normalized) ||
            normalized.startsWith("qf001.") || normalized.startsWith("qf005.")
    }
}
