# Original Master SDK DATA contract

This additive local contract specifies public DATA behavior for #49/#16. It is
not a claim that native acquisition, application hosting or RPC is verified.
Device admission, Master appointment, employee authorization and live connection
remain separate. Existing Client identity formats and native history records
2–5 retain their meaning and bytes.

## Immutable original

`LocalMasterSdkOriginalV1` represents an original acquisition identifier, the
complete original native allocation, native application descriptor, SDK AppId,
PeerId, public fingerprint, canonical pairing QR and exact acquired device name.
These are values, not key custody or permissions. Wire-byte access returns a
defensive copy. Decoding cannot acquire a key or authorize repair.

The branch-wide AppId is exactly
`ukkera-pos.rpc.branch.v1:<organizationUuid>:<companyUuid>:<branchUuid>` using
the canonical identifiers of the original allocation's branch scope. It is the
same for every device in that branch, independent of device/acquisition IDs.
The initial default Master name is `Master <deviceUuid>`; reconstruction uses
the retained name, not a newly selected label.

The acquisition identifier is distinct from the allocation's twelve reserved
identifiers. AppId/name text is nonblank, at most 255 UTF-8 bytes, valid Unicode,
and excludes C0/C1 and bidirectional control characters. Text is not trimmed,
normalized or truncated. The public transport uses authenticated-v2 syntax;
QR parsing must agree with the retained fingerprint and canonical QR encoding.
Original DATA is bounded to 16 KiB. Malformed, noncanonical, oversized, truncated,
wrong-domain or trailing-byte inputs reject; no incomplete original is returned.

`matchesSdkTransportIdentity` requires exact equality of all four supplied public
SDK values: AppId, PeerId, fingerprint and QR. Exact device-name comparison is
separate. Neither comparison establishes actual transport/key possession.

## Native history compatibility

History record revision 6 adds a mandatory complete Master original bound to
the same allocation. Legacy revisions 2–5 contain no such original. Absence in
a legacy record is unsupported for this profile, not proof that acquisition
never happened.

Every successor retention preserves the exact original. A successor cannot add,
change, drop or replace it, downgrade revision 6, or upgrade a legacy revision
into revision 6. All existing lifecycle/capacity and history guards remain
required. Only genuine original native production can authenticate a first
record; constructing/decoding candidate DATA cannot establish that provenance.

## Verification boundaries

DATA tests can exercise canonical framing, equality, defensive copies, revision
compatibility and successor guards. They cannot establish genuine acquisition,
native signatures/custody, durable writes, actual close, restart, network absence,
peer authentication, Master trust or business authorization. Those checks require
the appropriate production integration; device runs belong in #63.
