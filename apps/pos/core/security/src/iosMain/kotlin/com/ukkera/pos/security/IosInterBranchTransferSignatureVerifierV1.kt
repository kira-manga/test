package com.ukkera.pos.security

import com.ukkera.pos.types.DomainId

public actual object InterBranchTransferSignatureVerifierV1 {
    public actual fun verifyRouteAuthorization(
        signed: SignedInterBranchRouteAuthorizationV1,
        expectedRootPublicKey: ByteArray,
        expectedRootId: DomainId,
        expectedRootDocumentDigest: PayloadDigest,
    ): Boolean = false

    public actual fun verifyCommitSignature(
        writerPublicKeyHex: String,
        message: ByteArray,
        signatureHex: String,
    ): Boolean = false
}
