package com.ukkera.pos.app.gateway.setup

import com.ukkera.pos.security.LocalDevicePairingDefinition
import com.ukkera.pos.security.LocalDeviceReadmissionProfileV1

/** Closed presentation/journal eligibility only. Actual native owner/source, possession,
 * named-head consent and the sole writer establish every authority independently. */
internal fun isExplicitSetupReadmissionDefinition(requested: LocalDevicePairingDefinition): Boolean {
    val input = requested.readmission ?: return false
    return requested.purpose == LocalDeviceReadmissionProfileV1.PURPOSE &&
        sameDeviceAdmissionDefinition(LocalDevicePairingDefinition.captureReadmission(input), requested)
}
