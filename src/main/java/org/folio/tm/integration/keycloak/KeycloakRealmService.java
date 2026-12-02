package org.folio.tm.integration.keycloak;

import static java.lang.Boolean.FALSE;
import static java.lang.Boolean.TRUE;
import static java.util.Optional.ofNullable;
import static org.folio.security.integration.keycloak.service.SecureStoreKeyProvider.GLOBAL_SECTION;
import static org.springframework.util.CollectionUtils.isEmpty;
import static org.springframework.util.StringUtils.hasText;

import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Optional;
import java.util.function.IntConsumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.log4j.Log4j2;
import org.folio.tm.domain.dto.Tenant;
import org.folio.tm.integration.keycloak.configuration.KeycloakRealmSetupProperties;
import org.folio.tm.integration.keycloak.exception.KeycloakException;
import org.folio.tm.integration.keycloak.service.clients.KeycloakClientService;
import org.folio.tm.integration.keycloak.service.roles.KeycloakRealmRoleService;
import org.folio.tm.utils.JsonHelper;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.common.util.MultivaluedHashMap;
import org.keycloak.representations.idm.ComponentExportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RequiredActionProviderRepresentation;
import org.keycloak.representations.userprofile.config.UPConfig.UnmanagedAttributePolicy;
import org.springframework.util.Assert;
import tools.jackson.core.type.TypeReference;

@Log4j2
@RequiredArgsConstructor
public class KeycloakRealmService {

  private final Keycloak keycloak;
  private final JsonHelper jsonHelper;
  private final List<KeycloakClientService> keycloakClientServices;
  private final List<KeycloakRealmRoleService> keycloakRoleServices;
  private final KeycloakRealmSetupProperties keycloakRealmSetupProperties;

  /**
   * Creates keycloak realm for given tenant.
   *
   * @param tenant - tenant descriptor as {@link Tenant} object
   */
  public RealmRepresentation createRealm(Tenant tenant) {
    var realmName = tenant.getName();
    try {
      var realmByName = findRealmByName(realmName);

      return realmByName.orElseGet(() -> createRealmInternal(tenant));
    } catch (Exception exception) {
      deleteRealm(realmName);
      if (exception instanceof KeycloakException) {
        throw exception;
      }

      throw new KeycloakException("Failed to create realm for tenant: " + tenant.getName(), exception);
    }
  }

  /**
   * Updates keycloak realm for given tenant.
   *
   * @param tenant - tenant descriptor as {@link Tenant} object
   */
  public RealmRepresentation updateRealm(Tenant tenant) {
    try {
      keycloak.tokenManager().grantToken();
      var realmResource = keycloak.realm(tenant.getName());

      var realmRepresentation = updateRealmRepresentation(realmResource.toRepresentation(), tenant);

      validateAndFixSessionTimeouts(realmRepresentation);

      realmResource.update(realmRepresentation);

      return realmRepresentation;
    } catch (WebApplicationException exception) {
      throw new KeycloakException("Failed to update realm for tenant: " + tenant.getName(), exception);
    }
  }

  /**
   * Deletes keycloak realm by tenant name.
   *
   * @param name - tenant name as {@link String} object
   */
  public void deleteRealm(String name) {
    try {
      var realmByName = findRealmByName(name);
      if (realmByName.isEmpty()) {
        log.debug("Realm is not found by name");
        return;
      }

      keycloak.tokenManager().grantToken();
      keycloak.realm(name).remove();
    } catch (WebApplicationException exception) {
      throw new KeycloakException("Failed to delete realm for tenant: " + name, exception);
    }
  }

  /**
   * Deletes client secrets of the tenant realm from the secret store.
   *
   * <p>A failure is logged and skipped, so it does not interrupt tenant deletion. Secrets of the
   * {@code master} realm are global and are never deleted.</p>
   *
   * @param name - tenant name as {@link String} object
   */
  public void deleteClientSecrets(String name) {
    if (GLOBAL_SECTION.equals(name)) {
      log.warn("Client secrets of the global section are not deleted: realm = {}", name);
      return;
    }

    keycloakClientServices.forEach(clientService -> deleteClientSecret(clientService, name));
  }

  /**
   * Retrieves realm by name.
   *
   * @param name - realm name
   * @return {@link Optional} with found {@link RealmRepresentation} object, empty if realm is not found.
   */
  public Optional<RealmRepresentation> findRealmByName(String name) {
    try {
      log.debug("Check existence of realm [name: {}]", name);
      var realmRepresentation = keycloak.realm(name).toRepresentation();
      log.debug("Realm exists in Keycloak [name: {}]", name);
      return ofNullable(realmRepresentation);
    } catch (NotFoundException cause) {
      log.debug("Realm was not found [name: {}]", name);
      return Optional.empty();
    } catch (WebApplicationException exception) {
      throw new KeycloakException("Failed to find Keycloak realm by name: " + name, exception);
    }
  }

  /**
   * Ensures the realm's user-profile unmanagedAttributePolicy is ADMIN_EDIT.
   *
   * <p>Fetches the full user-profile configuration and updates only the policy field, preserving
   * attribute and group definitions. {@link NotFoundException} propagates so callers can
   * distinguish a missing realm from an update failure.</p>
   *
   * @param realmName - Keycloak realm name
   * @return true if the policy was updated, false if it was already ADMIN_EDIT
   */
  public boolean ensureUnmanagedAttributePolicy(String realmName) {
    var userProfileResource = keycloak.realm(realmName).users().userProfile();
    var config = userProfileResource.getConfiguration();
    if (config.getUnmanagedAttributePolicy() == UnmanagedAttributePolicy.ADMIN_EDIT) {
      return false;
    }

    config.setUnmanagedAttributePolicy(UnmanagedAttributePolicy.ADMIN_EDIT);
    userProfileResource.update(config);
    return true;
  }

  /**
   * Ensures Internationalization is enabled on the realm, filling default and supported locales only when missing.
   *
   * <p>Locale values already configured on the realm are preserved. {@link NotFoundException} propagates so
   * callers can distinguish a missing realm from an update failure.</p>
   *
   * @param realmName - Keycloak realm name
   * @return true if the realm was updated, false if it was already compliant
   */
  public boolean ensureInternationalization(String realmName) {
    var realmResource = keycloak.realm(realmName);
    var realm = realmResource.toRepresentation();
    if (!fillMissingInternationalization(realm)) {
      return false;
    }

    realmResource.update(realm);
    return true;
  }

  @SuppressWarnings("checkstyle:MethodLength")
  private RealmRepresentation newRealmRepresentation(Tenant tenant) {
    var realm = updateRealmRepresentation(new RealmRepresentation(), tenant);

    realm.setEnabled(true);
    realm.setDuplicateEmailsAllowed(TRUE);
    realm.setLoginWithEmailAllowed(FALSE);
    realm.setEditUsernameAllowed(TRUE);
    realm.setRequiredActions(getAuthenticationRequiredActions());
    realm.setComponents(getRealmComponentsConfiguration());
    realm.setAccessCodeLifespan(keycloakRealmSetupProperties.getAccessCodeLifespan());
    ofNullable(keycloakRealmSetupProperties.getParRequestUriLifespan())
      .ifPresent(parRequestUriLifespan -> {
        if (isEmpty(realm.getAttributes())) {
          realm.setAttributes(new HashMap<>());
        }
        realm.getAttributes().put("parRequestUriLifespan", parRequestUriLifespan.toString());
      });

    realm.setRevokeRefreshToken(keycloakRealmSetupProperties.getRefreshToken().getRevokeEnabled());
    realm.setRefreshTokenMaxReuse(keycloakRealmSetupProperties.getRefreshToken().getMaxReuse());
    realm.setAccessTokenLifespan(keycloakRealmSetupProperties.getAccessTokenLifespan());
    realm.setSsoSessionIdleTimeout(keycloakRealmSetupProperties.getSsoSession().getIdleTimeout());
    realm.setSsoSessionMaxLifespan(keycloakRealmSetupProperties.getSsoSession().getMaxLifespan());
    realm.setClientSessionIdleTimeout(keycloakRealmSetupProperties.getClientSession().getIdleTimeout());
    realm.setClientSessionMaxLifespan(keycloakRealmSetupProperties.getClientSession().getMaxLifespan());

    applyConfiguredLocales(realm);
    applyConfiguredLoginTheme(realm);

    return realm;
  }

  private void applyConfiguredLoginTheme(RealmRepresentation realm) {
    ofNullable(keycloakRealmSetupProperties.getLoginTheme())
      .filter(theme -> hasText(theme))
      .ifPresent(realm::setLoginTheme);
  }

  private void applyConfiguredLocales(RealmRepresentation realm) {
    var localization = keycloakRealmSetupProperties.getLocalization();

    realm.setInternationalizationEnabled(TRUE);
    realm.setDefaultLocale(localization.getDefaultLocale());
    realm.setSupportedLocales(configuredSupportedLocales());
  }

  private LinkedHashSet<String> configuredSupportedLocales() {
    var localization = keycloakRealmSetupProperties.getLocalization();
    var locales = new LinkedHashSet<>(localization.getSupportedLocales());
    locales.add(localization.getDefaultLocale());
    return locales;
  }

  private boolean fillMissingInternationalization(RealmRepresentation realm) {
    var switchEnabled = false;
    if (!TRUE.equals(realm.isInternationalizationEnabled())) {
      realm.setInternationalizationEnabled(TRUE);
      switchEnabled = true;
    }

    var localesFilled = fillMissingLocales(realm);
    return switchEnabled || localesFilled;
  }

  private boolean fillMissingLocales(RealmRepresentation realm) {
    var defaultLocaleMissing = !hasText(realm.getDefaultLocale());
    if (defaultLocaleMissing) {
      realm.setDefaultLocale(keycloakRealmSetupProperties.getLocalization().getDefaultLocale());
    }

    var supportedLocales = realm.getSupportedLocales();
    if (isEmpty(supportedLocales)) {
      var locales = configuredSupportedLocales();
      locales.add(realm.getDefaultLocale());
      realm.setSupportedLocales(locales);
      return true;
    }

    if (defaultLocaleMissing && !supportedLocales.contains(realm.getDefaultLocale())) {
      var merged = new LinkedHashSet<>(supportedLocales);
      merged.add(realm.getDefaultLocale());
      realm.setSupportedLocales(merged);
    }
    return defaultLocaleMissing;
  }

  private RealmRepresentation updateRealmRepresentation(RealmRepresentation realm, Tenant tenant) {
    Assert.notNull(tenant.getId(), "Tenant identifier must not be null");
    var realmName = tenant.getName();

    realm.setId(tenant.getId().toString());
    realm.setRealm(realmName);
    return realm;
  }

  private static void deleteClientSecret(KeycloakClientService clientService, String realm) {
    try {
      clientService.deleteClientSecret(realm);
    } catch (RuntimeException exception) {
      log.warn("Failed to delete client secret: realm = {}, clientService = {}",
        realm, clientService.getClass().getSimpleName(), exception);
    }
  }

  private RealmRepresentation createRealmInternal(Tenant tenant) {
    var realmResource = keycloak.realms();
    var realm = newRealmRepresentation(tenant);
    realmResource.create(realm);

    keycloak.tokenManager().grantToken();

    var realmName = tenant.getName();
    keycloakRoleServices.forEach(roleService -> roleService.setupRole(realmName));
    keycloakClientServices.forEach(clientService -> clientService.setupClient(realmName));

    return realm;
  }

  private MultivaluedHashMap<String, ComponentExportRepresentation> getRealmComponentsConfiguration() {
    var componentExportRepresentation = new ComponentExportRepresentation();
    componentExportRepresentation.setProviderId("declarative-user-profile");
    componentExportRepresentation.setConfig(getDeclarativeUserProfileConfiguration());

    var componentExportRepr = new MultivaluedHashMap<String, ComponentExportRepresentation>();
    componentExportRepr.add("org.keycloak.userprofile.UserProfileProvider", componentExportRepresentation);
    return componentExportRepr;
  }

  private List<RequiredActionProviderRepresentation> getAuthenticationRequiredActions() {
    var userProfileFileLocation = "json/realms/authentication-required-actions.json";
    try (var inStream = getResourceFileInputStream(userProfileFileLocation)) {
      return jsonHelper.parse(inStream, new TypeReference<>() {});
    } catch (Exception exception) {
      throw new IllegalStateException("Failed to read authentication request actions", exception);
    }
  }

  private MultivaluedHashMap<String, String> getDeclarativeUserProfileConfiguration() {
    var userProfileFileLocation = "json/realms/user-profile-configuration.json";
    try (var inStream = getResourceFileInputStream(userProfileFileLocation)) {
      var userProfileConfigurationString = jsonHelper.parse(inStream).toString();
      var userProfileConfigurationMap = new MultivaluedHashMap<String, String>();
      userProfileConfigurationMap.add("kc.user.profile.config", userProfileConfigurationString);
      return userProfileConfigurationMap;
    } catch (Exception exception) {
      throw new IllegalStateException("Failed to read user profile configuration", exception);
    }
  }

  private static InputStream getResourceFileInputStream(String userProfileFileLocation) {
    return KeycloakRealmService.class.getClassLoader().getResourceAsStream(userProfileFileLocation);
  }

  private static void validateAndFixSessionTimeouts(RealmRepresentation realm) {
    var ssoIdle = realm.getSsoSessionIdleTimeout();
    var ssoMax = realm.getSsoSessionMaxLifespan();
    var clientIdle = realm.getClientSessionIdleTimeout();
    var clientMax = realm.getClientSessionMaxLifespan();

    boolean fixedIdle = fixTimeoutIfExceeds(clientIdle, ssoIdle, "Client idle timeout", realm.getRealm(),
      realm::setClientSessionIdleTimeout);
    boolean fixedMax = fixTimeoutIfExceeds(clientMax, ssoMax, "Client max lifespan", realm.getRealm(),
      realm::setClientSessionMaxLifespan);

    if (fixedIdle || fixedMax) {
      log.info("Session timeouts fixed for realm: {}", realm.getRealm());
    }
  }

  private static boolean fixTimeoutIfExceeds(Integer clientTimeout, Integer ssoLimit, String timeoutName,
    String realmName, IntConsumer setter) {
    if (clientTimeout != null && ssoLimit != null && clientTimeout > ssoLimit) {
      log.warn("{} {} exceeds SSO limit {}. Fixing for realm: {}", timeoutName, clientTimeout, ssoLimit, realmName);
      setter.accept(ssoLimit);
      return true;
    }
    return false;
  }
}
