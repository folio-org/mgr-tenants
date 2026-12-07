package org.folio.tm.it;

import static java.lang.String.valueOf;
import static java.util.Objects.requireNonNull;
import static org.assertj.core.api.Assertions.assertThat;
import static org.folio.tm.domain.dto.TenantType.VIRTUAL;
import static org.folio.tm.integration.keycloak.model.ProtocolMapper.USER_ATTRIBUTE_MAPPER_TYPE;
import static org.folio.tm.integration.keycloak.model.ProtocolMapper.USER_PROPERTY_MAPPER_TYPE;
import static org.folio.tm.support.TestConstants.TENANT_ID;
import static org.folio.tm.support.TestConstants.audienceProtocolMapper;
import static org.folio.tm.support.TestConstants.protocolMapper;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.is;
import static org.hamcrest.Matchers.notNullValue;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.context.jdbc.Sql.ExecutionPhase.AFTER_TEST_METHOD;
import static org.springframework.test.context.jdbc.SqlMergeMode.MergeMode.MERGE;
import static org.springframework.test.json.JsonCompareMode.LENIENT;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import org.folio.common.utils.CollectionUtils;
import org.folio.security.integration.keycloak.service.SecureStoreKeyProvider;
import org.folio.test.extensions.EnableKeycloakDataImport;
import org.folio.test.extensions.EnableKeycloakSecurity;
import org.folio.test.extensions.EnableKeycloakTlsMode;
import org.folio.test.extensions.KeycloakRealms;
import org.folio.test.extensions.WireMockStub;
import org.folio.test.types.IntegrationTest;
import org.folio.tm.base.BaseIntegrationTest;
import org.folio.tm.domain.dto.Tenant;
import org.folio.tm.domain.dto.TenantType;
import org.folio.tm.integration.keycloak.configuration.KeycloakRealmSetupProperties;
import org.folio.tm.repository.TenantRepository;
import org.folio.tm.support.KeycloakTestClientConfiguration;
import org.folio.tm.support.KeycloakTestClientConfiguration.KeycloakTestClient;
import org.folio.tm.support.TestConstants;
import org.folio.tm.support.TestUtils;
import org.folio.tools.store.SecureStore;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.keycloak.admin.client.Keycloak;
import org.keycloak.representations.idm.ProtocolMapperRepresentation;
import org.keycloak.representations.userprofile.config.UPConfig.UnmanagedAttributePolicy;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.jdbc.Sql;
import org.springframework.test.context.jdbc.SqlMergeMode;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@IntegrationTest
@SqlMergeMode(MERGE)
@EnableKeycloakTlsMode
@EnableKeycloakSecurity
@EnableKeycloakDataImport
@Import(KeycloakTestClientConfiguration.class)
@Sql(scripts = "classpath:/sql/clear_tenants.sql", executionPhase = AFTER_TEST_METHOD)
class TenantKeycloakIT extends BaseIntegrationTest {

  private static final Tenant TENANT1 = new Tenant()
    .id(TENANT_ID)
    .name(TestConstants.TENANT_NAME)
    .description(TestConstants.TENANT_DESCRIPTION)
    .type(TenantType.DEFAULT);

  private static final Tenant TENANT4 = new Tenant()
    .id(UUID.fromString("12a50c0a-b3b7-4992-bd70-442ac1d8e212"))
    .name("tenant4")
    .description("test tenant4")
    .type(TenantType.VIRTUAL);

  @Autowired private TenantRepository repository;
  @Autowired private KeycloakTestClient keycloakTestClient;
  @Autowired private KeycloakRealmSetupProperties keycloakRealmProps;
  @Autowired private SecureStore secureStore;
  @Autowired private SecureStoreKeyProvider secureStoreKeyProvider;

  @BeforeAll
  static void beforeAll(@Autowired ApplicationContext applicationContext) {
  }

  @AfterEach
  void tearDown(@Autowired Keycloak keycloak) {
    var realms = keycloak.realms().findAll();
    for (var realm : realms) {
      var realmName = realm.getRealm();
      if (!Objects.equals(realmName, "master")) {
        keycloak.realm(realmName).remove();
      }
    }
  }

  @Test
  void createTenant_positive() throws Exception {
    var tenant = TENANT4;
    mockMvc.perform(post("/tenants")
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id", is(valueOf(tenant.getId()))))
      .andExpect(jsonPath("$.name", is(tenant.getName())))
      .andExpect(jsonPath("$.description", is(tenant.getDescription())))
      .andExpect(jsonPath("$.type", is(tenant.getType().getValue())))
      .andExpect(jsonPath("$.metadata", is(notNullValue())));

    var tenantName = TENANT4.getName();
    var realm = keycloakTestClient.getRealm(tenantName);
    System.out.println(TestUtils.asJsonString(realm));

    assertThat(realm.getRealm()).isEqualTo(tenantName);
    assertThat(realm.getRevokeRefreshToken()).isEqualTo(keycloakRealmProps.getRefreshToken().getRevokeEnabled());
    assertThat(realm.getRefreshTokenMaxReuse()).isEqualTo(keycloakRealmProps.getRefreshToken().getMaxReuse());
    assertThat(realm.getAccessTokenLifespan()).isEqualTo(keycloakRealmProps.getAccessTokenLifespan());
    assertThat(realm.getSsoSessionIdleTimeout()).isEqualTo(keycloakRealmProps.getSsoSession().getIdleTimeout());
    assertThat(realm.getSsoSessionMaxLifespan()).isEqualTo(keycloakRealmProps.getSsoSession().getMaxLifespan());
    assertThat(realm.getClientSessionIdleTimeout()).isEqualTo(keycloakRealmProps.getClientSession().getIdleTimeout());
    assertThat(realm.getClientSessionMaxLifespan()).isEqualTo(keycloakRealmProps.getClientSession().getMaxLifespan());
    assertThat(realm.isInternationalizationEnabled()).isTrue();
    assertThat(realm.getDefaultLocale()).isEqualTo(keycloakRealmProps.getLocalization().getDefaultLocale());
    assertThat(realm.getSupportedLocales()).contains(keycloakRealmProps.getLocalization().getDefaultLocale());
    assertThat(realm.getLoginTheme()).isEqualTo("custom-theme-sso-first");

    checkImpersonationClient(tenantName);
    checkLoginClient(tenantName);

    assertThat(keycloakTestClient.getUserProfileConfig(tenantName).getUnmanagedAttributePolicy())
      .isEqualTo(UnmanagedAttributePolicy.ADMIN_EDIT);
  }

  @Test
  void createTenant_positive_nameContainingUnderscore() throws Exception {
    var tenantName = "test_tenant";
    var tenant = new Tenant().name(tenantName).description("Test tenant with underscore in name");
    mockMvc.perform(post("/tenants")
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isCreated())
      .andExpect(jsonPath("$.id", is(notNullValue())))
      .andExpect(jsonPath("$.name", is(tenantName)))
      .andExpect(jsonPath("$.description", is(tenant.getDescription())))
      .andExpect(jsonPath("$.type", is(tenant.getType().getValue())))
      .andExpect(jsonPath("$.metadata", is(notNullValue())));

    var realm = keycloakTestClient.getRealm(tenantName);
    assertThat(realm.getRealm()).isEqualTo(tenantName);
    checkImpersonationClient(tenantName);
    checkLoginClient(tenantName);
    assertThat(realm.getAccessTokenLifespan()).isEqualTo(261);
    assertThat(realm.getSsoSessionIdleTimeout()).isEqualTo(262);
    assertThat(realm.getSsoSessionMaxLifespan()).isEqualTo(263);
    assertThat(realm.getClientSessionIdleTimeout()).isEqualTo(264);
    assertThat(realm.getClientSessionMaxLifespan()).isEqualTo(265);
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  void createTenant_negative_tenantExists() throws Exception {
    mockMvc.perform(post("/tenants")
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(TENANT1)))
      .andExpect(status().isBadRequest())
      .andExpect(
        jsonPath("$.errors[0].message", containsString("Tenant's name already taken: " + TENANT1.getName())))
      .andExpect(jsonPath("$.errors[0].code", is("validation_error")))
      .andExpect(jsonPath("$.errors[0].type", is("RequestValidationException")))
      .andExpect(jsonPath("$.total_records", is(1)));
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant1.json")
  void updateTenant_positive() throws Exception {
    var tenant = copyFrom().description("modified").type(VIRTUAL);
    mockMvc.perform(put("/tenants/{id}", tenant.getId())
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.description", is(tenant.getDescription())))
      .andExpect(jsonPath("$.type", is(tenant.getType().getValue())));

    var saved = repository.findById(requireNonNull(tenant.getId())).orElseThrow();
    assertThat(saved.getDescription()).isEqualTo(tenant.getDescription());
    assertThat(saved.getType().name()).isEqualTo(tenant.getType().name());

    var tenantName = tenant.getName();
    var realm = keycloakTestClient.getRealm(tenantName);
    assertThat(realm.getRealm()).isEqualTo(tenantName);
    // Verify that the following properties are not changed during tenant update
    assertThat(realm.getRevokeRefreshToken()).isFalse();
    assertThat(realm.getRefreshTokenMaxReuse()).isEqualTo(1);
    assertThat(realm.getAccessTokenLifespan()).isEqualTo(1261);
    assertThat(realm.getSsoSessionIdleTimeout()).isEqualTo(1262);
    assertThat(realm.getSsoSessionMaxLifespan()).isEqualTo(1263);
    assertThat(realm.getClientSessionIdleTimeout()).isEqualTo(1262);
    assertThat(realm.getClientSessionMaxLifespan()).isEqualTo(1263);
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant1.json")
  void updateTenant_positive_internationalizationPreserved() throws Exception {
    var tenant = copyFrom().description("modified");
    keycloakTestClient.updateRealm(tenant.getName(), realm -> {
      realm.setInternationalizationEnabled(true);
      realm.setDefaultLocale("de");
      realm.setSupportedLocales(Set.of("de", "fr"));
    });

    mockMvc.perform(put("/tenants/{id}", tenant.getId())
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isOk());

    var realm = keycloakTestClient.getRealm(tenant.getName());
    assertThat(realm.isInternationalizationEnabled()).isTrue();
    assertThat(realm.getDefaultLocale()).isEqualTo("de");
    assertThat(realm.getSupportedLocales()).containsExactlyInAnyOrder("de", "fr");
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant1.json")
  void updateTenant_positive_loginThemePreserved() throws Exception {
    var tenant = copyFrom().description("modified");
    keycloakTestClient.updateRealm(tenant.getName(), realm -> realm.setLoginTheme("custom-theme"));

    mockMvc.perform(put("/tenants/{id}", tenant.getId())
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isOk());

    var realm = keycloakTestClient.getRealm(tenant.getName());
    assertThat(realm.getLoginTheme()).isEqualTo("custom-theme");
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant-invalid-timeouts.json")
  void updateTenant_positive_fixesInvalidSessionTimeouts() throws Exception {
    // realm with client session timeouts exceeding SSO timeouts (9999 > 1262/1263)
    var tenantName = TENANT1.getName();

    var tenant = copyFrom().description("fixed timeouts").type(VIRTUAL);
    mockMvc.perform(put("/tenants/{id}", tenant.getId())
        .contentType(APPLICATION_JSON)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin())
        .content(TestUtils.asJsonString(tenant)))
      .andExpect(status().isOk())
      .andExpect(jsonPath("$.description", is(tenant.getDescription())));

    var realmAfter = keycloakTestClient.getRealm(tenantName);
    assertThat(realmAfter.getSsoSessionIdleTimeout()).isEqualTo(1262);
    assertThat(realmAfter.getSsoSessionMaxLifespan()).isEqualTo(1263);
    assertThat(realmAfter.getClientSessionIdleTimeout()).isEqualTo(1262); // Fixed from 9999
    assertThat(realmAfter.getClientSessionMaxLifespan()).isEqualTo(1263); // Fixed from 9999
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant1.json")
  @WireMockStub("/wiremock/stubs/mgr-tenant-entitlements/get-entitlements-no-apps.json")
  void deleteTenant_positive() throws Exception {
    var existing = repository.findById(TENANT_ID);
    assertTrue(existing.isPresent());
    var clientSecretKeys = clientSecretKeys(TENANT1.getName());
    clientSecretKeys.forEach(key -> secureStore.set(key, "secret"));

    mockMvc.perform(MockMvcRequestBuilders.delete("/tenants/{id}", TENANT_ID)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin()))
      .andExpect(status().isNoContent());

    repository.findById(TENANT_ID)
      .ifPresent(tenantEntity -> Assertions.fail("Tenant is not deleted: " + TENANT_ID));
    assertThat(clientSecretKeys).allSatisfy(key -> assertThat(secureStore.lookup(key)).isEmpty());
  }

  @Test
  @Sql("classpath:/sql/populate_tenants.sql")
  @KeycloakRealms(realms = "/json/keycloak/tenant1.json")
  @WireMockStub("/wiremock/stubs/mgr-tenant-entitlements/get-entitlements-with-apps.json")
  void deleteTenant_negative_tenantHasApplicationsInstalled() throws Exception {
    var existing = repository.findById(TENANT_ID);
    assertTrue(existing.isPresent());

    mockMvc.perform(MockMvcRequestBuilders.delete("/tenants/{id}", TENANT_ID)
        .header(TOKEN, keycloakTestClient.loginAsFolioAdmin()))
      .andExpect(content().json("""
        {
            "errors": [
                {
                    "message": "Cannot delete tenant",
                    "type": "RequestValidationException",
                    "code": "validation_error",
                    "parameters": [
                        {
                            "key": "cause",
                            "value": "Please uninstall applications first"
                        }
                    ]
                }
            ]
        }
        """, LENIENT));

    var stillExists = repository.findById(TENANT_ID);
    assertTrue(stillExists.isPresent());
  }

  private static Tenant copyFrom() {
    var result = new Tenant();

    result.setId(TenantKeycloakIT.TENANT1.getId());
    result.setName(TenantKeycloakIT.TENANT1.getName());
    result.setDescription(TenantKeycloakIT.TENANT1.getDescription());
    result.setType(TenantKeycloakIT.TENANT1.getType());
    result.setMetadata(TenantKeycloakIT.TENANT1.getMetadata());
    result.setAttributes(TenantKeycloakIT.TENANT1.getAttributes());

    return result;
  }

  private static ProtocolMapperRepresentation getMapperByName(
    List<ProtocolMapperRepresentation> protocolMappers, String name) {
    return CollectionUtils.toStream(protocolMappers)
      .filter(mapper -> mapper.getName().equals(name))
      .findFirst()
      .orElseThrow(() -> new AssertionError("Failed to find protocol mapper by name: " + name));
  }

  private List<String> clientSecretKeys(String tenantName) {
    return Stream.of(
        keycloakRealmProps.getLoginClientId(tenantName),
        keycloakRealmProps.getM2mClient().getClientId(),
        keycloakRealmProps.getImpersonationClient(),
        keycloakRealmProps.getPasswordResetClient().getClientId())
      .map(clientId -> secureStoreKeyProvider.tenantStoreKey(tenantName, clientId))
      .toList();
  }

  private void checkImpersonationClient(String tenantName) {
    var client = keycloakTestClient.findClientByClientId(tenantName, "impersonation-client");
    assertThat(client).isPresent();

    var mappers = client.get().getProtocolMappers();
    assertThat(getMapperByName(mappers, "username"))
      .usingRecursiveComparison()
      .ignoringFields("id")
      .isEqualTo(protocolMapper(USER_PROPERTY_MAPPER_TYPE, "username", "username", "sub"));

    assertThat(getMapperByName(mappers, "user_id mapper"))
      .usingRecursiveComparison()
      .ignoringFields("id")
      .isEqualTo(protocolMapper(USER_ATTRIBUTE_MAPPER_TYPE, "user_id mapper", "user_id", "user_id"));

    assertThat(getMapperByName(mappers, "audience mapper"))
      .usingRecursiveComparison()
      .ignoringFields("id")
      .isEqualTo(audienceProtocolMapper(keycloakRealmProps.getLoginClientId(tenantName)));
  }

  private void checkLoginClient(String tenantName) {
    var loginClientId = keycloakRealmProps.getLoginClientId(tenantName);
    var client = keycloakTestClient.findClientByClientId(tenantName, loginClientId);
    assertThat(client).isPresent();

    var mappers = client.get().getProtocolMappers();
    assertThat(getMapperByName(mappers, "audience mapper"))
      .usingRecursiveComparison()
      .ignoringFields("id")
      .isEqualTo(audienceProtocolMapper(loginClientId));
  }
}
