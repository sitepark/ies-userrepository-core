package com.sitepark.ies.userrepository.core.domain.exception;

import com.sitepark.ies.sharedkernel.domain.DomainException;
import java.io.Serial;
import java.util.List;

/**
 * Thrown when a new password breaks password rules. The violations are the names of the broken
 * rules, as {@link com.sitepark.ies.userrepository.core.port.PasswordRulesChecker} returns them.
 */
public class PasswordRejectedException extends DomainException {

  @Serial private static final long serialVersionUID = 1L;

  @SuppressWarnings("serial")
  private final List<String> violations;

  public PasswordRejectedException(List<String> violations) {
    this.violations = List.copyOf(violations);
  }

  public List<String> getViolations() {
    return this.violations;
  }

  @Override
  public String getMessage() {
    return "Password breaks the password rules: " + this.violations;
  }
}
