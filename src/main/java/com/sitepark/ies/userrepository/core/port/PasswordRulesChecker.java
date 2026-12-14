package com.sitepark.ies.userrepository.core.port;

import java.util.List;

/**
 * Checks a new password against the password rules that apply to every way of setting a password.
 *
 * <p>The rules themselves belong to the security module; the application implements this port by
 * delegating to it, so this module does not depend on it.
 */
@SuppressWarnings("PMD.ImplicitFunctionalInterface")
public interface PasswordRulesChecker {

  /**
   * Returns the rules a new password breaks.
   *
   * @param password the new password in clear text
   * @param login the login of the user, for the rule that the password must not equal it
   * @return the names of the broken rules, as the security module names them (e.g. {@code
   *     TOO_SHORT}); empty if the password follows every rule
   */
  List<String> findViolations(String password, String login);
}
