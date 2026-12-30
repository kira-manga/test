package com.ukkera.pos.sales.store

/** Platform CSPRNG bytes for per-generation catalogue vacancy keys and nonces. */
internal expect fun physicalSpoolSecureRandomBytes(size: Int): ByteArray
