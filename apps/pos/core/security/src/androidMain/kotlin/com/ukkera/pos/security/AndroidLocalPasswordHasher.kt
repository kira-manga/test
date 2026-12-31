package com.ukkera.pos.security

import java.security.SecureRandom

/** Native JCA/entropy composition. Credential workflow and concurrency policy are shared. */
public class AndroidLocalPasswordHasher(
    pepper: DeviceProtectedPepper,
    parameters: PasswordHashParameters = PasswordHashParameters(),
    random: SecureRandom = SecureRandom(),
) : LocalPasswordHasher by ProtectedLocalPasswordHasher(
    pepper,
    parameters,
    LocalAuthenticationEntropy(random::nextBytes),
    JcaPasswordKeyDerivation(AndroidNativePasswordKeyDerivation::secretKeyFactory),
)
