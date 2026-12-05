import hashlib, struct
def idn(n): return "00000000-0000-4000-8000-" + str(n).rjust(12, "0")
def digest(*fields):
    h = hashlib.sha256()
    for f in fields:
        b = f.encode(); h.update(struct.pack(">i", len(b))); h.update(b)
    return h.hexdigest()
def jid(domain, binding, purpose):
    x = digest(domain, binding, purpose)[:32]
    return f"{x[:8]}-{x[8:12]}-{x[12:16]}-{x[16:20]}-{x[20:]}"
BINDING = "0123456789abcdef" * 4
ALLOC = "ukkera.android.paired-device-actor-allocation-id/v1"
aj, ak = jid(ALLOC, BINDING, "journal"), jid(ALLOC, BINDING, "key")
def record(actor, allocation, seq):
    b = digest("ukkera.android.paired-device-actor-original-binding/v1", BINDING, aj, ak, actor, allocation, str(seq))
    return (actor, allocation, seq, jid("ukkera.android.paired-device-actor-journal-id/v1", b, "journal"),
            jid("ukkera.android.paired-device-actor-journal-id/v1", b, "key"), b)
r1 = record(idn(21), idn(22), 1); r2 = record(idn(23), idn(24), 2)
def text(s): b = s.encode(); return struct.pack(">i", len(b)) + b
def encode(records):
    out = text("ukkera.android.paired-device-actor-allocations/v1")
    for s in (idn(11), idn(12), idn(13), idn(14), BINDING, aj, ak): out += text(s)
    out += struct.pack(">q", len(records)) + struct.pack(">i", len(records))
    for (a, al, seq, j, k, b) in records:
        out += text(a) + text(al) + struct.pack(">i", seq) + text(j) + text(k) + text(b)
    return out
print("allocJournal", aj); print("allocKey", ak)
for r in (r1, r2): print("record", r)
for n, recs in (("empty", []), ("two", [r1, r2])):
    e = encode(recs); print(n, len(e), hashlib.sha256(e).hexdigest())
