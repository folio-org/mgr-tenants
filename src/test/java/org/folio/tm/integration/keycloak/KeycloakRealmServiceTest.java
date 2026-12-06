package org.folio.tm.integration.keycloak;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.folio.tm.support.TestConstants.TENANT_ID;
import static org.folio.tm.support.TestConstants.TENANT_NAME;
import static org.folio.tm.support.TestUtils.OBJECT_MAPPER;
import static org.folio.tm.support.TestUtils.readString;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import jakarta.ws.rs.InternalServerErrorException;
import jakarta.ws.rs.NotFoundException;
import jakarta.ws.rs.WebApplicationException;
import java.io.InputStream;
import java.util.HashMap;
import java.util.List;
import java.util.Set;
import lombok.SneakyThrows;
import org.apache.commons.lang3.SerializationException;
import org.folio.test.types.UnitTest;
import org.folio.tm.domain.dto.Tenant;
import org.folio.tm.integration.keycloak.configuration.KeycloakRealmSetupProperties;
import org.folio.tm.integration.keycloak.configuration.KeycloakRefreshTokenProperties;
import org.folio.tm.integration.keycloak.configuration.KeycloakSessionProperties;
import org.folio.tm.integration.keycloak.exception.KeycloakException;
import org.folio.tm.integration.keycloak.service.clients.KeycloakClientService;
import org.folio.tm.integration.keycloak.service.roles.KeycloakRealmRoleService;
import org.folio.tm.support.TestUtils;
import org.folio.tm.utils.JsonHelper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.admin.client.resource.RealmResource;
import org.keycloak.admin.client.resource.RealmsResource;
import org.keycloak.admin.client.resource.UserProfileResource;
import org.keycloak.admin.client.resource.UsersResource;
import org.keycloak.admin.client.token.TokenManager;
import org.keycloak.common.util.MultivaluedHashMap;
import org.keycloak.representations.AccessTokenResponse;
import org.keycloak.representations.idm.ComponentExportRepresentation;
import org.keycloak.representations.idm.RealmRepresentation;
import org.keycloak.representations.idm.RequiredActionProviderRepresentation;
import org.keycloak.representations.userprofile.config.UPAttribute;
import org.keycloak.representations.userprofile.config.UPConfig;
import org.keycloak.representations.userprofile.config.UPConfig.UnmanagedAttributePolicy;
import org.mockito.Mock;
import org.mockito.Spy;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.core.type.TypeReference;

@UnitTest
@ExtendWith(MockitoExtension.class)
class KeycloakRealmServiceTest {
  private static final int ACCESS_CODE_LIFESPAN_VALUE = 600;
  private static final int PAR_REQUEST_LIFESPAN_VALUE = 600;
  private static final int REFRESH_TOKEN_MAX_REUSE = 0;
  private static final boolean REFRESH_TOKEN_REVOKE_ENABLED = true;
  private static final int SESSION_IDLE_TIMEOUT = 1800;
  private static final int SESSION_MAX_LIFESPAN = 36000;
  private static final int ACCESS_TOKEN_LIFESPAN = 600;
  private static final String DEFAULT_LOCALE = "en";
  private static final String DEFAULT_LOGIN_THEME = "custom-theme-sso-first";

  private KeycloakRealmService keycloakRealmService;
  private KeycloakRealmSetupProperties props;

  @Mock private Keycloak keycloak;
  @Mock private KeycloakClientService keycloakClientService;
  @Mock private KeycloakRealmRoleService keycloakRealmRoleService;
  @Spy private JsonHelper jsonHelper = new JsonHelper(OBJECT_MAPPER);

  @Mock private TokenManager tokenManager;
  @Mock private RealmResource realmResource;
  @Mock private RealmsResource realmsResource;
  @Mock private AccessTokenResponse accessTokenResponse;
  @Mock private UsersResource usersResource;
  @Mock private UserProfileResource userProfileResource;

  @BeforeEach
  void setUp() {
    props = new KeycloakRealmSetupProperties();
    props.setAccessCodeLifespan(ACCESS_CODE_LIFESPAN_VALUE);
    props.setParRequestUriLifespan(PAR_REQUEST_LIFESPAN_VALUE);

    props.setAccessTokenLifespan(ACCESS_TOKEN_LIFESPAN);
    props.setLoginTheme(DEFAULT_LOGIN_THEME);

    var refreshTokenProps = new KeycloakRefreshTokenProperties();
    refreshTokenProps.setMaxReuse(REFRESH_TOKEN_MAX_REUSE);
    refreshTokenProps.setRevokeEnabled(REFRESH_TOKEN_REVOKE_ENABLED);
    props.setRefreshToken(refreshTokenProps);

    var ssoSessionProps = new KeycloakSessionProperties();
    ssoSessionProps.setIdleTimeout(SESSION_IDLE_TIMEOUT);
    ssoSessionProps.setMaxLifespan(SESSION_MAX_LIFESPAN);
    props.setSsoSession(ssoSessionProps);

    var clientSessionProps = new KeycloakSessionProperties();
    clientSessionProps.setIdleTimeout(SESSION_IDLE_TIMEOUT);
    clientSessionProps.setMaxLifespan(SESSION_MAX_LIFESPAN);
    props.setClientSession(clientSessionProps);

    keycloakRealmService = new KeycloakRealmService(
      keycloak, jsonHelper, List.of(keycloakClientService), List.of(keycloakRealmRoleService),
      props);
  }

  @AfterEach
  void tearDown() {
    TestUtils.verifyNoMoreInteractions(this);
  }

  private static RealmRepresentation keycloakRealm() {
    var rm = new RealmRepresentation();
    rm.setRealm(TENANT_NAME);
    rm.setDuplicateEmailsAllowed(REFRESH_TOKEN_REVOKE_ENABLED);
    rm.setLoginWithEmailAllowed(false);
    rm.setEditUsernameAllowed(REFRESH_TOKEN_REVOKE_ENABLED);
    rm.setEnabled(REFRESH_TOKEN_REVOKE_ENABLED);
    rm.setRequiredActions(requiredActions());
    rm.setComponents(realmComponents());
    rm.setAccessCodeLifespan(ACCESS_CODE_LIFESPAN_VALUE);
    rm.setAttributes(new HashMap<>());
    rm.getAttributes().put("parRequestUriLifespan", String.valueOf(PAR_REQUEST_LIFESPAN_VALUE));
    rm.setRevokeRefreshToken(REFRESH_TOKEN_REVOKE_ENABLED);
    rm.setRefreshTokenMaxReuse(REFRESH_TOKEN_MAX_REUSE);
    rm.setAccessTokenLifespan(ACCESS_TOKEN_LIFESPAN);
    rm.setSsoSessionIdleTimeout(SESSION_IDLE_TIMEOUT);
    rm.setSsoSessionMaxLifespan(SESSION_MAX_LIFESPAN);
    rm.setClientSessionIdleTimeout(SESSION_IDLE_TIMEOUT);
    rm.setClientSessionMaxLifespan(SESSION_MAX_LIFESPAN);
    rm.setInternationalizationEnabled(true);
    rm.setDefaultLocale(DEFAULT_LOCALE);
    rm.setSupportedLocales(Set.of(DEFAULT_LOCALE));
    rm.setLoginTheme(DEFAULT_LOGIN_THEME);

    return rm;
  }

  @SneakyThrows
  private static List<RequiredActionProviderRepresentation> requiredActions() {
    var configuration = readString("json/realms/authentication-required-actions.json");
    return OBJECT_MAPPER.readValue(configuration, new TypeReference<>() {});
  }

  private static MultivaluedHashMap<String, ComponentExportRepresentation> realmComponents() {
    var componentExportRepresentation = new ComponentExportRepresentation();
    componentExportRepresentation.setProviderId("declarative-user-profile");
    var config = new MultivaluedHashMap<String, String>();
    config.add("kc.user.profile.config", getDeclarativeUserProfileConfiguration());
    componentExportRepresentation.setConfig(config);

    var resultMap = new MultivaluedHashMap<String, ComponentExportRepresentation>();
    resultMap.add("org.keycloak.userprofile.UserProfileProvider", componentExportRepresentation);
    return resultMap;
  }

  @SneakyThrows
  private static String getDeclarativeUserProfileConfiguration() {
    var configuration = readString("json/realms/user-profile-configuration.json");
    return OBJECT_MAPPER.readTree(configuration).toString();
  }

  private static Tenant tenant() {
    return new Tenant().id(TENANT_ID).name(TENANT_NAME);
  }

  @Nested
  @DisplayName("createRealm")
  class CreateRealm {

    @Test
    void positive() {
      var keycloakRealm = keycloakRealm();

      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var result = keycloakRealmService.createRealm(tenant());

      assertThat(result)
        .satisfies(realm -> assertThat(realm.getId()).isNotNull())
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(keycloakRealm);

      verify(realmsResource).create(any(RealmRepresentation.class));
      verify(keycloakClientService).setupClient(TENANT_NAME);
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void positive_customLocalesFromProperties() {
      props.getLocalization().setDefaultLocale("de");
      props.getLocalization().setSupportedLocales(Set.of("fr"));

      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var result = keycloakRealmService.createRealm(tenant());

      assertThat(result.isInternationalizationEnabled()).isTrue();
      assertThat(result.getDefaultLocale()).isEqualTo("de");
      assertThat(result.getSupportedLocales()).containsExactlyInAnyOrder("fr", "de");

      verify(realmsResource).create(result);
      verify(keycloakClientService).setupClient(TENANT_NAME);
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void positive_customLoginThemeFromProperties() {
      props.setLoginTheme("custom-theme");

      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var result = keycloakRealmService.createRealm(tenant());

      assertThat(result.getLoginTheme()).isEqualTo("custom-theme");

      verify(realmsResource).create(result);
      verify(keycloakClientService).setupClient(TENANT_NAME);
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void positive_emptyLoginTheme() {
      props.setLoginTheme("");

      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var result = keycloakRealmService.createRealm(tenant());

      assertThat(result.getLoginTheme()).isNull();

      verify(realmsResource).create(result);
      verify(keycloakClientService).setupClient(TENANT_NAME);
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void positive_realmExists() {
      var keycloakRealm = keycloakRealm();

      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(keycloakRealm);

      var result = keycloakRealmService.createRealm(tenant());

      assertThat(result).isEqualTo(keycloakRealm);
      verify(keycloak, never()).tokenManager();
      verifyNoInteractions(keycloakClientService);
      verifyNoInteractions(keycloakRealmRoleService);
    }

    @Test
    void negative_failedToCreateRealm() {
      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      doThrow(WebApplicationException.class).when(realmsResource).create(any(RealmRepresentation.class));

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.createRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to create realm for tenant: " + TENANT_NAME)
        .hasCauseInstanceOf(WebApplicationException.class);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void negative_failedToCreateClient() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(NotFoundException.class).thenReturn(keycloakRealm());
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);
      when(keycloakClientService.setupClient(TENANT_NAME)).thenThrow(new KeycloakException("Failed to create client"));

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.createRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to create client");

      verify(realmsResource).create(any(RealmRepresentation.class));
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);
      verify(realmResource).remove();

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void negative_failedToCreateClientRuntimeException() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(NotFoundException.class).thenReturn(keycloakRealm());
      when(keycloak.realms()).thenReturn(realmsResource);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);
      when(keycloakClientService.setupClient(TENANT_NAME)).thenThrow(new RuntimeException("Failed to create client"));

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.createRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to create realm for tenant: %s", TENANT_NAME)
        .hasCauseInstanceOf(RuntimeException.class);

      verify(realmsResource).create(any(RealmRepresentation.class));
      verify(keycloakRealmRoleService).setupRole(TENANT_NAME);
      verify(realmResource).remove();

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void negative_failedToReadAuthenticationRequiredActions() {
      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);
      when(jsonHelper.parse(any(InputStream.class), any(TypeReference.class))).thenCallRealMethod();
      when(jsonHelper.parse(any(InputStream.class))).thenThrow(new SerializationException("Failed to read input"));

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.createRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to create realm for tenant: %s", TENANT_NAME)
        .hasCauseInstanceOf(IllegalStateException.class);

      //noinspection unchecked
      verify(jsonHelper).parse(any(InputStream.class), any(TypeReference.class));
      verify(jsonHelper).parse(any(InputStream.class));
    }

    @Test
    void negative_failedToReadUserProfileConfiguration() {
      when(keycloak.realm(TENANT_NAME)).thenThrow(NotFoundException.class);
      when(keycloak.realms()).thenReturn(realmsResource);

      //noinspection unchecked
      when(jsonHelper.parse(any(InputStream.class), any(TypeReference.class)))
        .thenThrow(new SerializationException("Failed to read input"));

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.createRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to create realm for tenant: %s", TENANT_NAME)
        .hasCauseInstanceOf(IllegalStateException.class);
    }
  }

  @Nested
  @DisplayName("updateRealm")
  class UpdateRealm {

    @Test
    void positive() {
      var keycloakRealm = keycloakRealm();
      keycloakRealm.setRevokeRefreshToken(!REFRESH_TOKEN_REVOKE_ENABLED);
      keycloakRealm.setRefreshTokenMaxReuse(REFRESH_TOKEN_MAX_REUSE + 1);
      keycloakRealm.setAccessTokenLifespan(ACCESS_TOKEN_LIFESPAN + 1);
      keycloakRealm.setSsoSessionIdleTimeout(SESSION_IDLE_TIMEOUT + 1);
      keycloakRealm.setSsoSessionMaxLifespan(SESSION_MAX_LIFESPAN + 1);
      keycloakRealm.setClientSessionIdleTimeout(SESSION_IDLE_TIMEOUT + 1);
      keycloakRealm.setClientSessionMaxLifespan(SESSION_MAX_LIFESPAN + 1);

      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(keycloakRealm);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var result = keycloakRealmService.updateRealm(tenant());

      assertThat(result)
        .satisfies(realm -> assertThat(realm.getId()).isNotNull())
        .usingRecursiveComparison()
        .ignoringFields("id")
        .isEqualTo(keycloakRealm);
      assertThat(result.isInternationalizationEnabled()).isTrue();
      assertThat(result.getDefaultLocale()).isEqualTo(DEFAULT_LOCALE);
      assertThat(result.getSupportedLocales()).containsExactly(DEFAULT_LOCALE);

      verify(realmResource).update(any(RealmRepresentation.class));
    }

    @Test
    void negative() {
      when(keycloak.realm(TENANT_NAME)).thenThrow(InternalServerErrorException.class);
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);

      var tenant = tenant();
      assertThatThrownBy(() -> keycloakRealmService.updateRealm(tenant))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to update realm for tenant: " + TENANT_NAME)
        .hasCauseInstanceOf(InternalServerErrorException.class);
    }
  }

  @Nested
  @DisplayName("deleteRealm")
  class DeleteRealm {

    @Test
    void positive() {
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(keycloakRealm());

      keycloakRealmService.deleteRealm(TENANT_NAME);
      verify(realmResource).remove();
    }

    @Test
    void positive_realmNotFound() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(NotFoundException.class);

      keycloakRealmService.deleteRealm(TENANT_NAME);
      verify(realmResource, never()).remove();
    }

    @Test
    void negative() {
      when(keycloak.tokenManager()).thenReturn(tokenManager);
      when(tokenManager.grantToken()).thenReturn(accessTokenResponse);
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(keycloakRealm());
      doThrow(InternalServerErrorException.class).when(realmResource).remove();

      assertThatThrownBy(() -> keycloakRealmService.deleteRealm(TENANT_NAME))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to delete realm for tenant: " + TENANT_NAME)
        .hasCauseInstanceOf(InternalServerErrorException.class);
    }
  }

  @Nested
  @DisplayName("deleteClientSecrets")
  class DeleteClientSecrets {

    @Test
    void positive() {
      keycloakRealmService.deleteClientSecrets(TENANT_NAME);

      verify(keycloakClientService).deleteClientSecret(TENANT_NAME);
    }

    @Test
    void positive_failureIsLoggedAndNextClientIsProcessed() {
      var nextClientService = mock(KeycloakClientService.class);
      var service = new KeycloakRealmService(keycloak, jsonHelper,
        List.of(keycloakClientService, nextClientService), List.of(keycloakRealmRoleService), props);
      doThrow(new IllegalStateException("Secret store is not available"))
        .when(keycloakClientService).deleteClientSecret(TENANT_NAME);

      service.deleteClientSecrets(TENANT_NAME);

      verify(nextClientService).deleteClientSecret(TENANT_NAME);
    }

    @Test
    void positive_masterRealmIsSkipped() {
      keycloakRealmService.deleteClientSecrets("master");

      verifyNoInteractions(keycloakClientService);
    }
  }

  @Nested
  @DisplayName("findRealmByName")
  class FindRealmByName {

    @Test
    void positive() {
      var keycloakRealm = keycloakRealm();
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(keycloakRealm);

      var result = keycloakRealmService.findRealmByName(TENANT_NAME);

      assertThat(result).isPresent();
      assertThat(result.get())
        .usingRecursiveComparison()
        .isEqualTo(keycloakRealm);
    }

    @Test
    void positive_notFoundByName() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(NotFoundException.class);

      var result = keycloakRealmService.findRealmByName(TENANT_NAME);

      assertThat(result).isEmpty();
    }

    @Test
    void negative_internalServerErrorException() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(InternalServerErrorException.class);

      assertThatThrownBy(() -> keycloakRealmService.findRealmByName(TENANT_NAME))
        .isInstanceOf(KeycloakException.class)
        .hasMessage("Failed to find Keycloak realm by name: " + TENANT_NAME)
        .hasCauseInstanceOf(InternalServerErrorException.class);
    }
  }

  @Nested
  @DisplayName("ensureUnmanagedAttributePolicy")
  class EnsureUnmanagedAttributePolicy {

    @Test
    void positive() {
      var config = userProfileConfig(UnmanagedAttributePolicy.ENABLED);
      mockUserProfileResource();
      when(userProfileResource.getConfiguration()).thenReturn(config);

      var result = keycloakRealmService.ensureUnmanagedAttributePolicy(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(config.getUnmanagedAttributePolicy()).isEqualTo(UnmanagedAttributePolicy.ADMIN_EDIT);
      assertThat(config.getAttributes()).extracting(UPAttribute::getName).containsExactly("username");
      verify(userProfileResource).update(same(config));
    }

    @Test
    void positive_nullPolicy() {
      var config = userProfileConfig(null);
      mockUserProfileResource();
      when(userProfileResource.getConfiguration()).thenReturn(config);

      var result = keycloakRealmService.ensureUnmanagedAttributePolicy(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(config.getUnmanagedAttributePolicy()).isEqualTo(UnmanagedAttributePolicy.ADMIN_EDIT);
      verify(userProfileResource).update(same(config));
    }

    @Test
    void positive_alreadyAdminEdit() {
      var config = userProfileConfig(UnmanagedAttributePolicy.ADMIN_EDIT);
      mockUserProfileResource();
      when(userProfileResource.getConfiguration()).thenReturn(config);

      var result = keycloakRealmService.ensureUnmanagedAttributePolicy(TENANT_NAME);

      assertThat(result).isFalse();
      assertThat(config.getUnmanagedAttributePolicy()).isEqualTo(UnmanagedAttributePolicy.ADMIN_EDIT);
      verify(userProfileResource, never()).update(any());
    }

    @Test
    void negative_realmNotFound() {
      mockUserProfileResource();
      when(userProfileResource.getConfiguration()).thenThrow(NotFoundException.class);

      assertThatThrownBy(() -> keycloakRealmService.ensureUnmanagedAttributePolicy(TENANT_NAME))
        .isInstanceOf(NotFoundException.class);

      verify(userProfileResource, never()).update(any());
    }

    private void mockUserProfileResource() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.users()).thenReturn(usersResource);
      when(usersResource.userProfile()).thenReturn(userProfileResource);
    }

    private static UPConfig userProfileConfig(UnmanagedAttributePolicy policy) {
      var config = new UPConfig();
      config.setAttributes(List.of(new UPAttribute("username")));
      config.setUnmanagedAttributePolicy(policy);
      return config;
    }
  }

  @Nested
  @DisplayName("ensureInternationalization")
  class EnsureInternationalization {

    @Test
    void positive_disabledAndEmptyLocales() {
      var realm = realm(false, null, null);
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.isInternationalizationEnabled()).isTrue();
      assertThat(realm.getDefaultLocale()).isEqualTo(DEFAULT_LOCALE);
      assertThat(realm.getSupportedLocales()).containsExactly(DEFAULT_LOCALE);
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_nullSwitch() {
      var realm = realm(null, null, null);
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.isInternationalizationEnabled()).isTrue();
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_disabledWithCustomLocales() {
      var realm = realm(false, "de", Set.of("de", "fr"));
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.isInternationalizationEnabled()).isTrue();
      assertThat(realm.getDefaultLocale()).isEqualTo("de");
      assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder("de", "fr");
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_enabledButMissingDefaultLocale() {
      var realm = realm(true, null, Set.of(DEFAULT_LOCALE, "fr"));
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.getDefaultLocale()).isEqualTo(DEFAULT_LOCALE);
      assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder(DEFAULT_LOCALE, "fr");
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_enabledButMissingSupportedLocales() {
      var realm = realm(true, "de", null);
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.getDefaultLocale()).isEqualTo("de");
      assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder(DEFAULT_LOCALE, "de");
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_filledDefaultLocaleAddedToExistingSupportedLocales() {
      var realm = realm(false, null, Set.of("fr"));
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isTrue();
      assertThat(realm.getDefaultLocale()).isEqualTo(DEFAULT_LOCALE);
      assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder("fr", DEFAULT_LOCALE);
      verify(realmResource).update(same(realm));
    }

    @Test
    void positive_alreadyCompliant() {
      var realm = realm(true, DEFAULT_LOCALE, Set.of(DEFAULT_LOCALE));
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isFalse();
      verify(realmResource, never()).update(any());
    }

    @Test
    void positive_alreadyCompliantWithCustomLocales() {
      var realm = realm(true, "de", Set.of("de", "fr"));
      mockRealmResource(realm);

      var result = keycloakRealmService.ensureInternationalization(TENANT_NAME);

      assertThat(result).isFalse();
      assertThat(realm.getDefaultLocale()).isEqualTo("de");
      assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder("de", "fr");
      verify(realmResource, never()).update(any());
    }

    @Test
    void negative_realmNotFound() {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenThrow(NotFoundException.class);

      assertThatThrownBy(() -> keycloakRealmService.ensureInternationalization(TENANT_NAME))
        .isInstanceOf(NotFoundException.class);

      verify(realmResource, never()).update(any());
    }

    @Test
    void negative_updateFails() {
      var realm = realm(false, null, null);
      mockRealmResource(realm);
      doThrow(InternalServerErrorException.class).when(realmResource).update(realm);

      assertThatThrownBy(() -> keycloakRealmService.ensureInternationalization(TENANT_NAME))
        .isInstanceOf(InternalServerErrorException.class);
    }

    private void mockRealmResource(RealmRepresentation realm) {
      when(keycloak.realm(TENANT_NAME)).thenReturn(realmResource);
      when(realmResource.toRepresentation()).thenReturn(realm);
    }

    private static RealmRepresentation realm(Boolean internationalizationEnabled, String defaultLocale,
      Set<String> supportedLocales) {
      var realm = new RealmRepresentation();
      realm.setRealm(TENANT_NAME);
      realm.setInternationalizationEnabled(internationalizationEnabled);
      realm.setDefaultLocale(defaultLocale);
      realm.setSupportedLocales(supportedLocales);
      return realm;
    }
  }
}
