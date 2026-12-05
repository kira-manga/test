# Version 2 fixture correction rationale

Arrival v1 selected a text/plain original. The assigned observable compatibility
constraint for purchasing originals supports PDF/JPEG/PNG, so that original cannot
bind the public arrival workflow. V1 and its earlier expectations remain unchanged
and UNBOUND for text-media binding; no prior result is rewritten or relabeled PASS.

This separate version changes fixture media/full original bytes to application/pdf.
original-A.pdf is an independently created minimal one-page PDF containing only the
A supplier delivery observation: 2 cartons at 12 units = 24 units, supplier-owned
physically held custody, inspection not observed, no supplied price and no payment.
original-B.pdf is independently created and contains only B's existing 1 carton at
12 units = 12 units observation. Both contain real PDF catalog/page/font/content/xref
structures, not text files renamed with a PDF extension. Each Record selects one
exact distinct full original; fixtures.json and freeze.json retain byte counts and
SHA-256 digests. Do not regenerate bytes during execution or substitute extracted text.

The physical, authority and history requirements derive from PR §§2–4/8, A Physical
meaning/Authorization/Consistency and R1–R7. Attachment media/size/hash requirements
appear in B §4.9 AttachmentReference. The allowed original sources do not enumerate
supported document formats. PDF is a fixture compatibility correction under the
assigned supported-media constraint, not a requirements-derived rejection of broader
formats or a new production API.

All eight ARRNA-01–08 cases retain their actions/outcomes and requester-origin exact
Record, Separate rule, original confirmation and quantity. Same-approval completed
I0/I1 history, exact response association, same-phase ABA, current authority, failed
save, legacy and no-auto-business/reissue/replacement expectations are unchanged.
A/B contents and digests remain distinct, preserving the changed-original mismatch.

Syntax, byte and observation-content checks establish exact synthetic PDF fixtures
only. They do not establish genuine supplier delivery, authenticated originals,
current source/history membership, approved consumption, native acceptance, durable
lost-negative disposition or late-execution fencing. All such unsupported limits
remain UNBOUND; application cases remain NOT RUN.
