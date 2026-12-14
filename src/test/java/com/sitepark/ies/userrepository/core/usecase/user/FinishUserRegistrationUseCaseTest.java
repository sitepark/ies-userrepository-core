package com.sitepark.ies.userrepository.core.usecase.user;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import com.sitepark.ies.sharedkernel.anchor.Anchor;
import com.sitepark.ies.sharedkernel.base.Identifier;
import com.sitepark.ies.sharedkernel.email.Email;
import com.sitepark.ies.sharedkernel.email.EmailAddress;
import com.sitepark.ies.sharedkernel.email.EmailMessageThemeIdentifier;
import com.sitepark.ies.sharedkernel.email.EmailSendException;
import com.sitepark.ies.sharedkernel.email.EmailService;
import com.sitepark.ies.sharedkernel.email.ExternalEmailParameters;
import com.sitepark.ies.sharedkernel.security.CodeVerificationChallenge;
import com.sitepark.ies.sharedkernel.security.CodeVerificationFailedException;
import com.sitepark.ies.sharedkernel.security.CodeVerificationPayload;
import com.sitepark.ies.sharedkernel.security.CodeVerificationService;
import com.sitepark.ies.userrepository.core.domain.exception.FinishUserRegistrationException;
import com.sitepark.ies.userrepository.core.domain.exception.PasswordRejectedException;
import com.sitepark.ies.userrepository.core.domain.value.GenderType;
import com.sitepark.ies.userrepository.core.port.PasswordRulesChecker;
import com.sitepark.ies.userrepository.core.port.UserPasswordSetter;
import java.time.Instant;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

@SuppressWarnings({"PMD.AvoidDuplicateLiterals", "PMD.ExcessiveImports"})
class FinishUserRegistrationUseCaseTest {

  private static final ExternalEmailParameters EMAIL_PARAMETERS = createTestEmailParameters();

  private static final String TEST_EMAIL_ADDRESS = "test@example.com";

  private CodeVerificationService codeVerificationService;
  private CreateUserUseCase createUserUseCase;
  private EmailService emailService;
  private PasswordRulesChecker passwordRulesChecker;
  private UserPasswordSetter userPasswordSetter;

  private FinishUserRegistrationUseCase useCase;

  @BeforeEach
  void setUp() {
    this.codeVerificationService = mock();
    this.createUserUseCase = mock();
    this.emailService = mock();
    this.passwordRulesChecker = mock();
    this.userPasswordSetter = mock();

    this.useCase =
        new FinishUserRegistrationUseCase(
            this.codeVerificationService,
            this.createUserUseCase,
            this.emailService,
            this.passwordRulesChecker,
            this.userPasswordSetter);
  }

  @Test
  @SuppressWarnings("PMD.UnitTestContainsTooManyAsserts")
  void testSetsPasswordOfCreatedUser() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);
    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    this.useCase.finishUserRegistration(createTestRequest("secret123"));

    InOrder order = inOrder(this.createUserUseCase, this.userPasswordSetter);
    order.verify(this.createUserUseCase).createUser(any(CreateUserRequest.class));
    order.verify(this.userPasswordSetter).setPassword("456", "secret123");
  }

  @Test
  void testChecksPasswordAgainstRulesWithEmailAsLogin() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);
    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    this.useCase.finishUserRegistration(createTestRequest("secret123"));

    verify(this.passwordRulesChecker).findViolations("secret123", TEST_EMAIL_ADDRESS);
  }

  @Test
  @SuppressWarnings("PMD.UnitTestContainsTooManyAsserts")
  void testThrowsPasswordRejectedExceptionWithViolations() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);
    when(this.passwordRulesChecker.findViolations("short", TEST_EMAIL_ADDRESS))
        .thenReturn(List.of("TOO_SHORT", "TOO_FEW_DIGITS"));

    PasswordRejectedException e =
        assertThrows(
            PasswordRejectedException.class,
            () -> this.useCase.finishUserRegistration(createTestRequest("short")));

    assertEquals(
        List.of("TOO_SHORT", "TOO_FEW_DIGITS"),
        e.getViolations(),
        "Exception should contain every violation");
  }

  @Test
  @SuppressWarnings("PMD.UnitTestContainsTooManyAsserts")
  void testRejectedPasswordDoesNotFinishChallenge() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);
    when(this.passwordRulesChecker.findViolations("short", TEST_EMAIL_ADDRESS))
        .thenReturn(List.of("TOO_SHORT"));

    assertThrows(
        PasswordRejectedException.class,
        () -> this.useCase.finishUserRegistration(createTestRequest("short")));

    verify(this.codeVerificationService, never()).finishChallenge(any(), any(Integer.class));
  }

  @Test
  @SuppressWarnings("PMD.UnitTestContainsTooManyAsserts")
  void testRejectedPasswordDoesNotCreateUser() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);
    when(this.passwordRulesChecker.findViolations("short", TEST_EMAIL_ADDRESS))
        .thenReturn(List.of("TOO_SHORT"));

    assertThrows(
        PasswordRejectedException.class,
        () -> this.useCase.finishUserRegistration(createTestRequest("short")));

    verify(this.createUserUseCase, never()).createUser(any(CreateUserRequest.class));
    verify(this.userPasswordSetter, never()).setPassword(any(), any());
  }

  @Test
  @SuppressWarnings("PMD.UnitTestContainsTooManyAsserts")
  void testWrongCodeDoesNotCheckPasswordOrCreateUser() {

    this.givenVerifyChallengeFails();

    assertThrows(
        CodeVerificationFailedException.class,
        () -> this.useCase.finishUserRegistration(createTestRequest("secret123")));

    verify(this.passwordRulesChecker, never()).findViolations(any(), any());
    verify(this.createUserUseCase, never()).createUser(any(CreateUserRequest.class));
  }

  @Test
  void testReturnsResultWithEmailFromPayload() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    FinishUserRegistrationResult result = this.useCase.finishUserRegistration(request);

    assertEquals(
        "test@example.com",
        result.email(),
        "Result should contain the email from the challenge payload");
  }

  @Test
  void testReturnsResultWithUserIdFromCreateUser() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("789", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    FinishUserRegistrationResult result = this.useCase.finishUserRegistration(request);

    assertEquals(
        "789", result.id(), "Result should contain the user ID returned from createUser operation");
  }

  @Test
  void testCallsFinishChallengeWithRequestParameters() {

    CodeVerificationChallenge challenge = createTestChallenge("test@example.com");
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.codeVerificationService).finishChallenge("challenge-123", 123456);
  }

  @Test
  void testCreatesUserWithEmailFromPayload() {

    CodeVerificationChallenge challenge = createTestChallenge("test@example.com");
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(
                creatUserRequest ->
                    TEST_EMAIL_ADDRESS.equals(creatUserRequest.user().login())
                        && TEST_EMAIL_ADDRESS.equals(creatUserRequest.user().email())));
  }

  @Test
  void testCreatesUserWithFirstNameFromRequest() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Erika",
            "Mustermann",
            GenderType.FEMALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(creatUserRequest -> "Erika".equals(creatUserRequest.user().firstName())));
  }

  @Test
  void testCreatesUserWithLastNameFromRequest() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Schmidt",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(createUserRequest -> "Schmidt".equals(createUserRequest.user().lastName())));
  }

  @Test
  void testCreatesUserWithGenderFromRequest() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.DIVERSE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(createUserRequest -> createUserRequest.user().gender() == GenderType.DIVERSE));
  }

  @Test
  void testCreatesUserWithDefaultGenderWhenNotProvided() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            null,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(createUserRequest -> createUserRequest.user().gender() == GenderType.UNKNOWN));
  }

  @Test
  void testCreatesUserWithRoleFromIdIdentifier() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    Identifier roleId = Identifier.ofId("999");
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(roleId),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(
                createUserRequest ->
                    createUserRequest.roleIdentifiers().shouldUpdate()
                        && "999"
                            .equals(
                                createUserRequest
                                    .roleIdentifiers()
                                    .getValue()
                                    .getFirst()
                                    .getId())));
  }

  @Test
  void testCreatesUserWithRoleFromAnchorIdentifier() {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    Identifier roleAnchor = Identifier.ofAnchor(Anchor.ofString("admin.role"));
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(roleAnchor),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.createUserUseCase)
        .createUser(
            argThat(
                createUserRequest ->
                    createUserRequest.roleIdentifiers().shouldUpdate()
                        && "admin.role"
                            .equals(
                                createUserRequest
                                    .roleIdentifiers()
                                    .getValue()
                                    .getFirst()
                                    .getAnchor()
                                    .getName())));
  }

  @Test
  void testSendsConfirmationEmail() throws EmailSendException {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    this.useCase.finishUserRegistration(request);

    verify(this.emailService).send(any(Email.class));
  }

  @Test
  void testThrowsCodeVerificationFailedExceptionWhenPayloadIsNotUserRegistrationPayload() {

    CodeVerificationPayload wrongPayload = mock(CodeVerificationPayload.class);
    CodeVerificationChallenge challenge =
        new CodeVerificationChallenge(
            "challenge-123",
            123456,
            wrongPayload,
            Instant.parse("2025-01-01T10:00:00Z"),
            Instant.parse("2025-01-01T11:00:00Z"),
            0);
    this.givenVerifiedChallenge(challenge);

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    assertThrows(
        CodeVerificationFailedException.class,
        () -> this.useCase.finishUserRegistration(request),
        "Should throw CodeVerificationFailedException when payload type does not match expected"
            + " UserRegistrationPayload");
  }

  @Test
  void testThrowsFinishUserRegistrationExceptionWhenEmailSendFails() throws EmailSendException {

    CodeVerificationChallenge challenge = createTestChallenge(TEST_EMAIL_ADDRESS);
    this.givenVerifiedChallenge(challenge);

    when(this.createUserUseCase.createUser(any(CreateUserRequest.class)))
        .thenReturn(new CreateUserResult("456", null, null, null));

    doThrow(new EmailSendException("SMTP connection failed"))
        .when(this.emailService)
        .send(any(Email.class));

    // Using EMAIL_PARAMETERS constant
    FinishUserRegistrationRequest request =
        new FinishUserRegistrationRequest(
            "challenge-123",
            123456,
            "Max",
            "Mustermann",
            GenderType.MALE,
            "secret123",
            List.of(),
            EMAIL_PARAMETERS);

    assertThrows(
        FinishUserRegistrationException.class,
        () -> this.useCase.finishUserRegistration(request),
        "Should throw FinishUserRegistrationException when email sending fails to notify caller of"
            + " the error");
  }

  private void givenVerifiedChallenge(CodeVerificationChallenge challenge) {
    when(this.codeVerificationService.verifyChallenge("challenge-123", 123456))
        .thenReturn(challenge);
  }

  private void givenVerifyChallengeFails() {
    when(this.codeVerificationService.verifyChallenge("challenge-123", 123456))
        .thenThrow(new CodeVerificationFailedException("wrong code"));
  }

  private static FinishUserRegistrationRequest createTestRequest(String password) {
    return new FinishUserRegistrationRequest(
        "challenge-123",
        123456,
        "Max",
        "Mustermann",
        GenderType.MALE,
        password,
        List.of(),
        EMAIL_PARAMETERS);
  }

  private static ExternalEmailParameters createTestEmailParameters() {
    EmailAddress from = EmailAddress.builder().address("noreply@example.com").build();
    EmailAddress replyTo = EmailAddress.builder().address("support@example.com").build();
    EmailMessageThemeIdentifier theme = new EmailMessageThemeIdentifier("default", "light");
    return new ExternalEmailParameters(from, List.of(replyTo), theme, "en");
  }

  private CodeVerificationChallenge createTestChallenge(String email) {
    UserRegistrationPayload payload = new UserRegistrationPayload(email);
    return new CodeVerificationChallenge(
        "challenge-123",
        123456,
        payload,
        Instant.parse("2025-01-01T10:00:00Z"),
        Instant.parse("2025-01-01T11:00:00Z"),
        0);
  }
}
