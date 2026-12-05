# Local RPC current employee identity

Scope: #49/#50, F13 and Master-authoritative authentication. This is a self-session
identity read, not employee sign-in, business execution or a resource grant.

- The request carries the original access credential, not a connection ID, actor,
  device, branch or permission assertion. The actual retained Host callback and
  its exact SDK physical lifetime determine the protected native peer association.
- An invalid, missing, expired, revoked or different original credential must not
  adopt a previously bound employee merely because the physical device matches.
- The Master freshly validates the supplied credential before associating the
  request with an existing original application session. The same exact SDK
  session is reused for that login; different physical lifetimes cannot adopt it.
- Current Master employee, session and device state controls invocation, handler,
  control and disclosure. No cached Client grant or notification acknowledgement
  can authorize the identity read after authoritative revocation.
- The result contains only the current employee's original organization, company,
  branch, actor, device, session, generation and admission-revision identities.
  It contains no bearer, refresh secret or permission grant and is not authority
  for a business operation.
- Owned credential copies are cleared when verification ends or ownership is
  retired. Request objects and public diagnostics must not print credentials.
- Closing the original Host denies new publication before cleanup. Failed cleanup
  remains retained/unavailable; it cannot become a successful close or revive a
  previous login. Already committed business outcomes remain unaffected.

Successful native association, actual SDK callback, current-schema persistence,
revocation and restart require genuine integration. Supporting or codec tests
alone do not establish those outcomes. Device campaign #63 and owner acceptance
#61 remain separate. Central implementation and verification remain held.
