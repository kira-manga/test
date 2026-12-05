# Frozen focused cases

Version 1, 1 November 2026. All eight cases are **NOT_RUN**. Fixture coordinates
are semantic inputs rather than claims of an installed signed source or native
original. Public constructor, frame tag, reader range and loan bindings must be
recorded after this freeze without changing these expectations.

## Shared oracles

Source citations below refer to original requirements and the assigned frozen
direct-workflow packet. The assigned behavior requires an item-specific absence
within a genuinely activated normal stock profile. No absence grants authority.
Keep required activation, original membership, stock tracking and financial
sources separate. Never default a missing source to generation zero.

For any capture, compare the full synthetic before/after stock and money cut:
stock item rows, positions, carrying value, reservations, cash, payable and
arrival/custody effects are unchanged. Pure evidence construction/codec success
proves representability only. It cannot establish actual source truth, completed
original membership or a permitted business action.

Original references: blueprint §§2.1–2.3, 4.3, 4.5, 4.8–4.9 and 10;
purchasing §§1–4, 6, 8–9; operational §8; company catalog §6;
UAD2 common oracles, UAD2-01/03/04/06. Local scenario links are STK-01/04,
PUR-03/04/06/11/16 and CAT-01/05/09. They are coverage references, not whole
scenario passes.

### ASIA-01 — Item absence is a distinct point-in-time fact

Layer L1. Sources: blueprint §§4.3/4.5/4.8; company §6; UAD2-01/03.

Construct valid item-specific absence for SKU-A at the supplied read cut; encode
and decode through the public stock-read evidence codec. Construct legacy
non-stock absence and a normal present snapshot for the same requested SKU.

Expected: item absence survives exactly as item absence with the exact requested
SKU. It is unequal to non-stock absence and present evidence. There is no item
revision, manufactured normal stock snapshot, physical quantity, value,
reservation, permission, or native-original claim introduced by this fact.

### ASIA-02 — Identity and generation boundaries remain checked

Layer L1. Sources: blueprint §§2.1–2.3; UAD2-03.

Use the valid canonical SKU-A, branch/company scope and authentic-source
generation labels 0, 7 and the maximum supported nonnegative 64-bit generation.
Independently vary a validated item-absence identity to blank, malformed and
noncanonical uppercase, and a generation to -1.

Expected: supported valid coordinates round-trip unchanged, including genuine
generation zero as a represented coordinate. Invalid identities and negative
generation are rejected by the validated public representation/codec boundary;
they never normalize into another identity or a usable source. Pure generation
zero construction does not prove that a source actually exists.

### ASIA-03 — Additive frame identity preserves legacy kinds

Layer L1. Sources: blueprint §10; UAD2-03/06; assigned additive-absence behavior.

Round-trip source frames containing normal present, legacy non-stock absence and
item-specific absence, separately and together in an ordered batch. Compare
legacy type identities to the established public frame contract. Feed an unknown
kind and truncated item-absence payload to the decoder.

Expected: every decoded kind and its coordinates retain exact identity and
order. The new item-absence tag is distinct from all prior tags. Existing tags
keep their original meanings and existing legacy golden bytes, when a genuine
independent golden is available, remain unchanged. Unknown/truncated payloads
are rejected, never mapped to present/non-stock/item absence or generation zero.
Numeric historical golden bytes are UNBOUND until an independent public vector
is available; current encoder output cannot define its own golden expectation.

### ASIA-04 — Declared reader ranges are enforced

Layer L1. Sources: blueprint §10; OWNER-DEVICE-VERIFICATION.

Use the published source-frame reader/writer range and the published introduction
revision for item absence. Test the supported boundary revisions and revisions
immediately outside the declared range; also corrupt the encoded revision while
retaining a syntactically valid item-absence body.

Expected: supported item-absence frames preserve their exact kind/coordinates.
Frames outside the declared reader range are refused before an observation is
accepted. Unsupported future formats never fall back to a legacy absent or
present meaning. Legacy supported frames retain their published supported range.
No numeric introduction revision is invented by this packet.

### ASIA-05 — Actual active-profile capture observes no item

Layer L2 only if a genuine existing Room seam binds the actual loan capture.
Sources: blueprint §§4.3/4.5/4.8; UAD2-01/03/04; assigned absence behavior.

Provision F-ACTIVE-NO-ITEM through the actual supported synthetic qualification
path: valid activated normal stock profile, valid catalog SKU-A, actual item row
absent, and unrelated SKU-B's stock/money cut retained. Request SKU-A through
the real stock loan/source-capture API and decode the returned source frame.

Expected: capture succeeds as an item-specific absence observation for SKU-A,
with the actual source/configuration coordinates. It creates no item row,
positions, valuations, reservations, custody/arrival effects, cash or payable.
The absence observation does not itself authorize Record or Qualify. Capturing
an empty result with no explicit item-absence observation fails this case.

### ASIA-06 — Missing activation is not item absence

Layer L2 when genuinely bound. Sources: purchasing §2; blueprint §§4.3/4.5;
UAD2-03/04.

Reset F-ACTIVE-NO-ITEM separately with normal stock activation absent, then with
an explicitly inactive normal stock profile. Leave the catalog and actual item
absence unchanged. Invoke the real source capture.

Expected: the required active stock source is unavailable/refused. No usable
item-absence source or implicit activation is emitted. The exact prior stock,
money, custody and original-evidence cut is conserved. Result-code precedence is
not specified; a genuine missing required source cannot become usable evidence.

### ASIA-07 — Zero stock and missing related rows retain their meanings

Layer L2 when genuinely bound. Sources: blueprint §4.5; operational §8;
STK-01/04; UAD2-03/06.

Capture F-PRESENT-ZERO: SKU-A has a real normal item row and valid zero
positions/value, distinct from absent F-ACTIVE-NO-ITEM. Separately preserve the
real item but remove a position required by the requested source, then remove a
required valuation source in an independent reset.

Expected: the complete present-zero cut yields normal present evidence with its
exact item identity/revision; it never yields item absence. Missing required
positions or valuation sources are disclosed/refused according to their existing
source contracts, without substituting item absence or creating replacement
rows. No sale/reservation is authorized by zero stock or those missing sources.

### ASIA-08 — Known membership and later presence cannot be erased

Layers L1 for distinct evidence and L2 only for genuine source/history seams.
Sources: blueprint §§4.5/4.9/10; company §6; UAD2-03/06.

After an actual absence cut, provision a real item through the existing permitted
path and take a new loan. Independently request an original/history membership
that requires a known real item while that actual required item is absent.

Expected: the later loan captures the actual present item/revision; it cannot
reuse the old absence as a permanent null-item claim. A known required original
membership missing its item is unavailable/refused; item absence cannot satisfy
that membership or fabricate original evidence. Previous read observations and
completed originals remain unchanged. Without an existing genuine original
membership seam, that integration assertion stays UNBOUND and NOT_RUN.

## Explicit coverage limits

Pure checks and a stock loan are prerequisites for the unpriced arrival journey;
they do not prove protected Record/Qualify/Reject/Dispatch, native originals,
authenticated selected rules/retention, current Master authority at commit,
atomic custody/result/audit/outbox, concurrency, restart or platform acceptance.
Those unchanged obligations remain with UAD2-01 through UAD2-07. Required
non-device failures remain development work; absent native owner evidence cannot
be reported as a pass or repaired by a fabricated fixture.
