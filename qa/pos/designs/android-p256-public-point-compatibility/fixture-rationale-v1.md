# Public mathematical fixture rationale — version 1

Status: **FROZEN v1**. This derivation concerns public synthetic numbers only; it
is not production execution or device-key evidence. Expectations use the contract
and SEC1/SEC2 parameter/verification definitions cited in [README.md](README.md).
No external vector corpus was retrieved. The generator/parameters use the
published standard; the other points and signatures were calculated independently.
The executor consumes the literal [fixtures](fixtures-v1.json), rather than
regenerating an oracle from production behavior.

## Points and bounds

For the frozen prime p and coefficient a = p-3, check
`(y*y - x*x*x - a*x - b) mod p = 0` with `0 <= x,y < p`.
G is the published secp256r1 generator. F-NEG-G uses `(Gx, p-Gy)`. F-4G and F-43G
are independent mathematical scalar multiples `4*G` and `43*G`. Repeated affine
curve addition supplies their literal coordinates; no application decoder or
cryptographic provider supplied them. All five finite fixtures have equation
residual exactly zero. With published group order n and cofactor 1, their finite
points lie in the secp256r1 group.

F-ZERO-X-FINITE uses x = 0 and the literal square root of b
`66485c780e2f83d72433bd5d84a06bb6541c2af31dae871728bf856a174f93f4`.
Its square modulo p is exactly b; it is a finite point. F-RANGE-X-P retains this
y but uses x = p, an out-of-range integer whose residue would be zero. It must
reject despite the corresponding normalized point's validity.

The uncompressed (0,0) equation residual is
`a539ca2655c56c194c1442aa896779439ae2f95033ac4f09c431c3c1d82d9fb4`.
For `(Gx, Gy+1)`, the equation residual is
`9fc685c5fc34ff371dcfd694f81f3c2c579c66aed662bd9d976c80d06f7ea3eb`.
Both are nonzero with every coordinate in range. The other invalid fixtures
violate the exact-length, required-format, finite-point or coordinate-bound
contract directly.

## ECDSA fixture

The literal message has SHA256 digest
`979bbceeed1b2c76427585fb02b1cdb295215252b1f94ea8efc95888d10a182b`.
A public mathematical known-answer construction with public key G and nonce
point `2*G` yields r
`7cf27b188d034f7e8a52380304b51ac3c08969e277f21b35a60b48fc47669978`.
For this synthetic generator example, `s = (digest + r) / 2 mod n` gives
`0a471c043d0f3df9e663deff03b3743b4c61e0c3c169e5acd10d6b610e06c629`.
The second valid signature has s = n-s. Both are within `1 <= r,s < n`, encoded
as positive minimal DER INTEGERs. The high-s form requires its literal leading
DER sign byte 00. This arithmetic example does not import, generate or export an
Android native private key.

Independent ECDSA verification computes `w = s^-1 mod n`,
`R = (digest*w mod n)*G + (r*w mod n)*Q`, then compares `R.x mod n` with r.
For each literal variant the results are exactly true, true, false, false, false
in the order frozen in `ecdsa.variants`. The changed message appends the literal
byte 21; the changed well-formed signature uses s-1; the wrong key is 4*G.
The mathematical calculation also confirms `n*G` is infinity.

These equations describe how the public oracles were independently checked. They
impose no decoding or verification algorithm on the application. All native/API,
identity, custody and persisted-format results remain NOT RUN.
