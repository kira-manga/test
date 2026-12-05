# Windows original AES native marshalling — supporting checks v1

Frozen supporting expectations before harness execution. Developer-authored from
AES-256/GCM behavior and the original storage primitive's declared bounds; this
is not an independent qualification or a service-custody acceptance packet.
All five methods require genuine 64-bit Windows and the Microsoft Software KSP.
Other hosts must explicitly skip. Fixtures use unique synthetic user-scoped
persisted keys, never import/export raw key material or enumerate namespaces.
Cleanup deletes only keys successfully created by that exact fixture.

| ID | Expected observable |
|---|---|
| WAEAD-01 | Genuine native round trips preserve exact one-byte, full byte-cycle and 65,536-byte payloads with 12-byte nonces, nonempty AAD and 16-byte tags. Ciphertext has exactly plaintext length + 16. |
| WAEAD-02 | Changing ciphertext, tag, nonce or AAD independently causes native authentication refusal and returns no plaintext value. The original pair still decrypts. |
| WAEAD-03 | After native handle close and existing-only reopen, AES/256/export-policy-zero/key-usage-one metadata persists. Applying GCM to the reopened handle permits decrypting the prior ciphertext and a new round trip. |
| WAEAD-04 | Another independently generated key with the same public metadata cannot decrypt the first key's ciphertext. Both original pairs still decrypt. |
| WAEAD-05 | Invalid nonce lengths, empty AAD and a truncated tag are refused. A subsequent correctly formed call still round trips. |

The harness invokes the same Kotlin/JNA authenticated-cipher function used by
WindowsSelfOwnedStorageKey. It supplies its own controlled native handles, not a
production original-intent or service identity. It deliberately does not obtain a
WindowsSelfOwnedStorageKey, remove service checks, or return an authority object.
No pass qualifies service identity, ACL, original intent/proof, key exclusivity,
all export paths, PEPPER, cross-process/crash durability, history, Master/Client,
installed startup or owner acceptance. Native provider errors and fixture cleanup
failures fail the method and must be preserved. Source revision, XML and workflow
provenance are retained by the auxiliary workflow.
