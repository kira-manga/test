# Employee-policy public permission vocabulary

This supplements [the authoring behavior](LOCAL-EMPLOYEE-POLICY-AUTHORING.md)
with the existing public input vocabulary. It does not change permissions,
introduce new verbs or prescribe a new role engine.

- A permission consists of an **action** and a separate **verb**.
- Public verb codes are `PERFORM`, `REQUEST`, `APPROVE`, `ADMINISTER`, `EXPORT`.
- `ORDER_READ` is an action. Performing that protected read uses
  `ORDER_READ` / `PERFORM`; it is not an action with a separate `READ` verb.
- Unknown verb codes do not grant authority. A fixture describing a valid policy
  must use an admitted verb; an unknown verb belongs in a rejection fixture.
- Changing a fixture's vocabulary must not change its employee, scope, ownership,
  allow/deny effect, targets, monetary limits, revisions or expected business
  behavior. Preserve previous frozen versions and their actual results.

The original [company policy §1](../requirements/original/POS_COMPANY_POLICIES_AND_CATALOG.md)
separates performing, requesting, approving and administering; §2 separates report
reading from export. [Domain/contract blueprint](../requirements/original/POS_DOMAIN_AND_CONTRACT_BLUEPRINT.md)
retains distinct actions and grants. The existing public contract declarations are
`PermissionVerb` and `SecurityAction` in `core/security`; this file publishes their
relevant data vocabulary, not implementation algorithms or test-derived outcomes.
