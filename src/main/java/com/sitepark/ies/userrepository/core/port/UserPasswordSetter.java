package com.sitepark.ies.userrepository.core.port;

/**
 * Sets the password of a user. Hashing and storing passwords belong to the security module; the
 * application implements this port by delegating to it, so this module does not depend on it.
 */
@SuppressWarnings("PMD.ImplicitFunctionalInterface")
public interface UserPasswordSetter {

  /**
   * Sets the password of a user. The caller has already checked the password with {@link
   * PasswordRulesChecker}.
   *
   * @param userId the id of the user
   * @param password the new password in clear text
   */
  void setPassword(String userId, String password);
}
