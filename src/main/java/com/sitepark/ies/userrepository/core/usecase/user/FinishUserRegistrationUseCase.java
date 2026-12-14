package com.sitepark.ies.userrepository.core.usecase.user;

import com.sitepark.ies.sharedkernel.base.Identifier;
import com.sitepark.ies.sharedkernel.email.Email;
import com.sitepark.ies.sharedkernel.email.EmailAddress;
import com.sitepark.ies.sharedkernel.email.EmailMessageTypeIdentifier;
import com.sitepark.ies.sharedkernel.email.EmailSendException;
import com.sitepark.ies.sharedkernel.email.EmailService;
import com.sitepark.ies.sharedkernel.email.ExternalEmailParameters;
import com.sitepark.ies.sharedkernel.email.TemplateEmailMessage;
import com.sitepark.ies.sharedkernel.security.CodeVerificationChallenge;
import com.sitepark.ies.sharedkernel.security.CodeVerificationFailedException;
import com.sitepark.ies.sharedkernel.security.CodeVerificationService;
import com.sitepark.ies.userrepository.core.domain.entity.GenderType;
import com.sitepark.ies.userrepository.core.domain.entity.Password;
import com.sitepark.ies.userrepository.core.domain.entity.Role;
import com.sitepark.ies.userrepository.core.domain.entity.User;
import com.sitepark.ies.userrepository.core.domain.entity.role.Ref;
import com.sitepark.ies.userrepository.core.domain.exception.FinishUserRegistrationException;
import com.sitepark.ies.userrepository.core.domain.exception.PasswordRejectedException;
import com.sitepark.ies.userrepository.core.port.PasswordRulesChecker;
import com.sitepark.ies.userrepository.core.usecase.CreateUser;
import edu.umd.cs.findbugs.annotations.SuppressFBWarnings;
import jakarta.inject.Inject;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

public final class FinishUserRegistrationUseCase {

  public static final EmailMessageTypeIdentifier USER_REGISTRATION_CONFIRMATION =
      new EmailMessageTypeIdentifier("notification", "user-registration-confirmation");

  private final CodeVerificationService codeVerificationService;

  private final CreateUser createUser;

  private final EmailService emailService;

  private final PasswordRulesChecker passwordRulesChecker;

  @Inject
  FinishUserRegistrationUseCase(
      CodeVerificationService codeVerificationService,
      CreateUser createUser,
      EmailService emailService,
      PasswordRulesChecker passwordRulesChecker) {
    this.codeVerificationService = codeVerificationService;
    this.createUser = createUser;
    this.emailService = emailService;
    this.passwordRulesChecker = passwordRulesChecker;
  }

  /**
   * Creates the user of a registration if the code is correct and the password follows the
   * password rules.
   *
   * <p>The code is checked first, without using it up. A rejected password keeps the code valid,
   * so the user can try another password.
   *
   * @throws CodeVerificationFailedException if the code is wrong or the challenge cannot be
   *     finished
   * @throws PasswordRejectedException if the password breaks password rules
   * @throws FinishUserRegistrationException if the confirmation e-mail cannot be sent
   */
  public FinishUserRegistrationResult finishUserRegistration(
      FinishUserRegistrationRequest request) {

    CodeVerificationChallenge challenge =
        this.codeVerificationService.verifyChallenge(request.challengeId(), request.code());

    if (!(challenge.payload() instanceof UserRegistrationPayload(String email))) {
      throw new CodeVerificationFailedException("Payload is not UserRegistrationPayload");
    }

    // checked before finishChallenge, so a rejected password doesn't use up the code
    List<String> violations = this.passwordRulesChecker.findViolations(request.password(), email);
    if (!violations.isEmpty()) {
      throw new PasswordRejectedException(violations);
    }

    this.codeVerificationService.finishChallenge(request.challengeId(), request.code());

    List<Role> roles = request.roleIdentifiers().stream().map(this::toRole).toList();

    User user =
        User.builder()
            .login(email)
            .email(email)
            .firstName(request.firstName())
            .lastName(request.lastName())
            .gender(request.gender() != null ? request.gender() : GenderType.UNKNOWN)
            .roles(roles)
            .password(Password.builder().clearText(request.password()).build())
            .build();

    String id = this.createUser.createUser(user);

    User userForEmail = user.toBuilder().password(null).build();
    this.sendSuccessEmail(request, userForEmail);

    return new FinishUserRegistrationResult(email, id);
  }

  @SuppressFBWarnings("NP_NULL_ON_SOME_PATH_FROM_RETURN_VALUE")
  private Role toRole(Identifier identifier) {
    if (identifier.getId() != null) {
      return Ref.ofId(identifier.getId());
    } else {
      return Ref.ofAnchor(identifier.getAnchor().getName());
    }
  }

  private void sendSuccessEmail(FinishUserRegistrationRequest request, User user) {

    TemplateEmailMessage message = this.createEmailMessage(request.emailParameters(), user);

    Email email =
        Email.builder()
            .from(request.emailParameters().from())
            .replyTo(configurer -> configurer.set(request.emailParameters().replyTo()))
            .to(
                configurer ->
                    configurer.set(EmailAddress.builder().address(user.getEmail().get()).build()))
            .message(message)
            .build();
    try {
      this.emailService.send(email);
    } catch (EmailSendException e) {
      throw new FinishUserRegistrationException("Send email failed", e);
    }
  }

  @SuppressWarnings("PMD.UseConcurrentHashMap")
  private TemplateEmailMessage createEmailMessage(ExternalEmailParameters parameters, User user) {
    Map<String, Object> data = new HashMap<>();
    data.put("user", user);

    return TemplateEmailMessage.builder()
        .messageType(USER_REGISTRATION_CONFIRMATION)
        .theme(parameters.theme())
        .lang(parameters.lang())
        .data(configurer -> configurer.putAll(data))
        .build();
  }
}
