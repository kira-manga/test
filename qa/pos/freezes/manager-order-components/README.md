# Manager recorded-component presentation — frozen v1

Eight independently derived cases supplement [manager presentation v2](../manager-order-presentation/README.md)
and its v3 payable-summary mappings without changing earlier expectations.
Derived from the original requirements and the behavior-only manager contracts;
frozen before application execution on 30 October 2026.

- [Cases](cases-v1.json): exact supplied component facts, recorded values,
  completeness, read-only isolation, invalid/failed reads and attachment lifetime.
- [Fixtures](fixtures-v1.json): original legacy, normalized and 31-portion values.
- [Rationale](RATIONALE-v1.md): independent arithmetic and unresolved bindings.

Concrete component keys/IDs/categories are not established by the original semantic
fixtures. Technical response bindings must be recorded before executing a slice;
they cannot supply new business expectations. Nonzero charges, optional-field
matrix and exact response-capacity boundaries remain unbound here. Full original
names/unit prices/discount/tax data and genuine Master/native persistence/RPC,
installed UI and original-operation recovery obligations remain required.

The frozen NOT_EXECUTED statuses describe the design checkpoint, not subsequent
test outcomes. Later methods and remaining assertions belong in the separate
[execution record](../../traceability/manager-order-components-20261030/README.md).
A passing controlled slice is not a whole-case, Feature, platform
or owner acceptance pass. Central implementation and verification remain held.
