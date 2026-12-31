package com.ukkera.pos.security

import java.security.SecureRandom
import javax.crypto.SecretKeyFactory

/** Native JCA/entropy composition. Credential workflow and concurrency policy are shared. */
public class JvmLocalPasswordHasher(
    pepper: DeviceProtectedPepper,
    parameters: PasswordHashParameters = PasswordHashParameters(),
    random: SecureRandom = SecureRandom(),
) : LocalPasswordHasher by ProtectedLocalPasswordHasher(
    pepper,
    parameters,
    LocalAuthenticationEntropy(random::nextBytes),
    JcaPasswordKeyDerivation { SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256") },
)
