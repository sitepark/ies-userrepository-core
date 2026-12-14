package com.sitepark.ies.userrepository.core.usecase;

import com.sitepark.ies.userrepository.core.domain.entity.Password;
import com.sitepark.ies.userrepository.core.domain.entity.Role;
import com.sitepark.ies.userrepository.core.domain.entity.User;
import com.sitepark.ies.userrepository.core.domain.exception.AccessDeniedException;
import com.sitepark.ies.userrepository.core.domain.exception.AnchorAlreadyExistsException;
import com.sitepark.ies.userrepository.core.domain.exception.LoginAlreadyExistsException;
import com.sitepark.ies.userrepository.core.domain.exception.PasswordRejectedException;
import com.sitepark.ies.userrepository.core.domain.service.AccessControl;
import com.sitepark.ies.userrepository.core.port.ExtensionsNotifier;
import com.sitepark.ies.userrepository.core.port.IdGenerator;
import com.sitepark.ies.userrepository.core.port.PasswordHasher;
import com.sitepark.ies.userrepository.core.port.PasswordRulesChecker;
import com.sitepark.ies.userrepository.core.port.RoleAssigner;
import com.sitepark.ies.userrepository.core.port.UserRepository;
import jakarta.inject.Inject;
import java.util.Arrays;
import java.util.List;
import java.util.Optional;
import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;

public final class CreateUser {

  private final UserRepository repository;

  private final RoleAssigner roleAssigner;

  private final AccessControl accessControl;

  private final IdGenerator idGenerator;

  private final ExtensionsNotifier extensionsNotifier;

  private final PasswordHasher passwordHasher;

  private final PasswordRulesChecker passwordRulesChecker;

  private static final Logger LOGGER = LogManager.getLogger();

  @Inject
  protected CreateUser(
      UserRepository repository,
      RoleAssigner roleAssigner,
      AccessControl accessControl,
      IdGenerator idGenerator,
      ExtensionsNotifier extensionsNotifier,
      PasswordHasher passwordHasher,
      PasswordRulesChecker passwordRulesChecker) {
    this.repository = repository;
    this.roleAssigner = roleAssigner;
    this.accessControl = accessControl;
    this.idGenerator = idGenerator;
    this.extensionsNotifier = extensionsNotifier;
    this.passwordHasher = passwordHasher;
    this.passwordRulesChecker = passwordRulesChecker;
  }

  /**
   * Creates a user. A password given with the user must follow the password rules.
   *
   * @return the id of the new user
   * @throws AccessDeniedException if the current user may not create users or assign the roles
   * @throws AnchorAlreadyExistsException if another user has the anchor
   * @throws LoginAlreadyExistsException if another user has the login
   * @throws PasswordRejectedException if the password breaks password rules; no user is created
   */
  public String createUser(User newUser) {

    if (newUser.getId().isPresent()) {
      throw new IllegalArgumentException("The ID of the user must not be set when creating.");
    }

    if (!this.accessControl.isUserCreateable()) {
      throw new AccessDeniedException("Not allowed to create user " + newUser);
    }

    this.validateRolePermission(newUser.getRoles());

    this.validateAnchor(newUser);

    this.validateLogin(newUser);

    this.validatePassword(newUser);

    Password hashedPassword = null;
    if (newUser.getPassword().isPresent()) {
      hashedPassword = this.passwordHasher.hash(newUser.getPassword().get().getClearText());
    }

    String generatedId = this.idGenerator.generate();

    User userWithIdAndHashPassword =
        newUser.toBuilder().id(generatedId).password(hashedPassword).build();

    if (LOGGER.isInfoEnabled()) {
      LOGGER.info("create user: {}", userWithIdAndHashPassword);
    }

    this.repository.create(userWithIdAndHashPassword);

    this.roleAssigner.assignRoleToUser(
        userWithIdAndHashPassword.getRoles(), Arrays.asList(generatedId));

    this.extensionsNotifier.notifyCreated(userWithIdAndHashPassword);

    return userWithIdAndHashPassword.getId().get();
  }

  private void validateRolePermission(List<Role> roleList) {
    List<String> roleIds = this.roleAssigner.resolveRolesToIds(roleList);
    if (!this.accessControl.isAllowedAssignRoleToUser(roleIds)) {
      throw new AccessDeniedException("Not allowed to assign roles " + roleIds + " to user");
    }
  }

  private void validateAnchor(User newUser) {
    if (newUser.getAnchor().isPresent()) {
      Optional<String> anchorOwner = this.repository.resolveAnchor(newUser.getAnchor().get());
      if (anchorOwner.isPresent()) {
        throw new AnchorAlreadyExistsException(newUser.getAnchor().get(), anchorOwner.get());
      }
    }
  }

  private void validateLogin(User newUser) {
    Optional<String> resolveLogin = this.repository.resolveLogin(newUser.getLogin());
    if (resolveLogin.isPresent()) {
      throw new LoginAlreadyExistsException(newUser.getLogin(), resolveLogin.get());
    }
  }

  private void validatePassword(User newUser) {
    Optional<Password> password = newUser.getPassword();
    if (password.isEmpty()) {
      return;
    }
    String clearText = password.get().getClearText();
    List<String> violations =
        this.passwordRulesChecker.findViolations(
            clearText == null ? "" : clearText, newUser.getLogin());
    if (!violations.isEmpty()) {
      throw new PasswordRejectedException(violations);
    }
  }
}
