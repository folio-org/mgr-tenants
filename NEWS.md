## Version `v4.1.0` (In Progress)
* Integration with Apache APISIX: gateway self-registration via `folio-integration-apisix`, selected by `APIGW_TYPE`
  (`kong` default, `apisix`); APISIX Admin API key via `APIGW_API_KEY` (MGRENTITLE-173)
* Migrate Kong integration config to gateway-agnostic `application.apigw.*` / `APIGW_*` properties provided
  by `folio-integration-kong`; legacy `application.kong.*` / `KONG_*` names still work but log a deprecation
  warning and are planned for removal in the Vetch release (EUREKA-887)
* Upgrade dependencies for Kafka 4.2 compatibility in mgr-tenants (MGRTENANT-91)
* Switch Kong integration test container to folioci/folio-kong image (APPPOCTOOL-37)
* Add audience protocol mapper to the tenant login and impersonation clients so issued access tokens contain the login client in `aud` (MGRTENANT-94)
* Enforce Keycloak user-profile `unmanagedAttributePolicy=ADMIN_EDIT` on tenant realms during provisioning and via idempotent startup migration (MGRTENANT-95)
* Enable Keycloak realm Internationalization on tenant realms during provisioning and via idempotent startup migration,
  so the login page exposes the `lang` attribute; configurable through `application.keycloak.realm-setup.localization.*`,
  migration can be disabled with `KC_REALM_LOCALIZATION_MIGRATION_ENABLED=false`
  ([MGRTENANT-110](https://folio-org.atlassian.net/browse/MGRTENANT-110))
* Add DeployConfig.json to mgr-tenants (ADR-0013 Configuration Management) ([MGRTENANT-101](https://folio-org.atlassian.net/browse/MGRTENANT-101))
* Confirm mgr-tenants declares no Kafka events (Kafka is used only through the admin client, to delete tenant topics)
  and validate the module descriptor for `app-mgr-services` bundling
  ([MGRTENANT-107](https://folio-org.atlassian.net/browse/MGRTENANT-107))
* **Breaking:** Remove "Okapi integration" mode. `OKAPI_INTEGRATION_ENABLED`, `OKAPI_URL` and
  `MOD_AUTHTOKEN_URL` are no longer supported, tenant descriptors are no longer synced to an Okapi
  gateway, and mod-authtoken security mode is no longer reachable. The `okapi.proxy.*`
  subPermissions were dropped from the module descriptor (MGRTENANT-52)
* Publish module descriptor to Module Descriptor Registry (MGRTENANT-112)
* Set the `custom-theme-sso-first` login theme on new tenant realms by default; configurable with `KC_REALM_LOGIN_THEME`
  (an empty value keeps the Keycloak default theme), existing realms are not changed
  ([MGRTENANT-85](https://folio-org.atlassian.net/browse/MGRTENANT-85))
* Handle brief connectivity interruptions during Postgres reboots (EUREKA-935)
* Delete the tenant's Keycloak client secrets (login, module-to-module, impersonation, password reset) from the
  secret store when the tenant is deleted; a failed deletion is logged as a warning and does not stop tenant deletion
  ([MGRTENANT-89](https://folio-org.atlassian.net/browse/MGRTENANT-89))

---

## Version `v4.0.0` (15.04.2026)
* Setup default keycloak realm session timeouts (MGRTENANT-55)
* Introduce configuration for FSSP (APPPOCTOOL-59)
* Delete Kafka topics during tenant deletion (MGRTENANT-59)
* Enable security by default (MGRTENANT-50)
* Ensure that lightweight tokens are enabled for all clients when a new tenant is created (MGRTENANT-62)
* Use SECURE\_STORE\_ENV, not ENV, for secure store key (MGRTENANT-64)
* Add support for custom Keycloak base URL for JWKS endpoint, new ENV variable `KC_JWKS_BASE_URL` (MODSIDECAR-148)
* Prevent deletion of tenants with active entitlements (MGRTENANT-17)
* Review and clean up logs in mgr-tenants (MGRTENANT-74)
* Setup RTR (default) configuration automatically during tenant creation (MGRTENANT-76)
* Automatically fix invalid realm session timeouts to comply with Keycloak 26.5+ validation rules (KEYCLOAK-95)
* Migrate CI from Jenkins to GitHub Actions Maven central workflow (MGRTENANT-83)
* Migrate spring-boot to version 4.0.4 (MGRTENANT-72)

---

## Version `v3.0.0` (11.03.2025)
* Upgrade Java to version 21. (MGRTENANT-49)
* Entitlement issue for newly created tenant due to default keycloak configurations (MGRTENANT-47)
* Update version of keycloak-admin-client to v26.0.3 (KEYCLOAK-25)

---

## Version `v2.0.0` (01.11.2024)
* bump up applications-poc-tools dependencies to 2.0.0

---

## Version `v1.4.1` (02.10.2024)
* Fix password reset policy name (MGRTENANT-34)
* Enable option in Keycloak making username editable (MGRTENANT-27)
* Increase keycloak-admin-client to v25.0.6 (KEYCLOAK-24)

---

## Version `v1.4.0` (30.09.2024)
* Use folio-auth-openid library for JWT validation (APPPOCTOOL-28)
* Use keycloak client instead of Feign client

---

## Version `v1.3.3` (14.08.2024)
* Implement the ability to designate a tenant as "secure" (MGRTENANT-32)

---

## Version `v1.3.2` (10.07.2024)
* upgrade kong version to 3.7.1 (KONG-10)
* Upgrade keycloak client to v25.0.1 (MGRTENANT-28)

---

## Version `v1.3.1` (20.06.2024)
* Add FIPS compliance check and lost Kong configuration parameters
* Put application to Docker Image and upload to ECR (RANCHER-1515)

---

## Version `v1.3.0` (25.05.2024)
* Add Dockerfile that is based on the FIPS-140-2 compliant base image (MGRTENANT-19)
* Secure mgr-tenants HTTP endpoints with SSL (MGRTENANT-18)
* Keycloak client: add support TLS certificates issued by trusted certificate authorities (MGRTENANT-26)

---

## Version `v1.2.0` (16.04.2024)
* update keycloak related tests
* Kong timeouts should be extended (KONG-6)
* support TLS for keycloak clients (MGRTENANT-12)

---

## Version `v1.1.0` (28.02.2024)
### Features
* Self-register routes in Kong (MGRAPPS-2)
* Upgrade to Keycloak 23.0.6 (KEYCLOAK-6)
* Implement router prefix for the generated endpoints (MGRAPPS-8)

### Dependencies
* Add `org.folio:folio-integration-kong` `1.3.0`
* Add `org.folio:folio-backend-common` `1.3.0`
* Bump `org.springframework.boot:spring-boot-starter-parent` from `3.2.1` to `3.2.3`
* Bump `org.openapitools:openapi-generator-maven-plugin` from `6.4.0` to `7.3.0`
* Bump `org.folio:folio-spring-cql` from `7.2.2` to `8.0.0`
* Bump `com.puppycrawl.tools:checkstyle` from `10.12.7` to `10.13.0`
* Bump `org.folio:cql2pgjson` from `35.0.4` to `35.1.2`
* Bump `org.testcontainers:testcontainers-bom` from `1.19.3` to `1.19.6`
* Bump `io.hypersistence:hypersistence-utils-hibernate-63` from `3.7.0` to `3.7.3`
* Bump `org.folio:folio-security` from `1.0.0` to `1.3.0`
* Bump `org.folio:folio-integration-kafka` from `1.0.0` to `1.3.0`
* Bump `org.folio:folio-backend-testing` from `1.0.0` to `1.3.0`
* Bump `io.swagger.core.v3:swagger-annotations` from `2.2.8` to `2.2.20`

---

## Version `v1.0.0` (22.01.2024)
### New APIs versions
* Provides `tenants v1.0`
* Provides `tenant-attributes v1.0`

### Features
* Upgrade Spring Boot to v3.2.1 (MODROLESKC-21)
* Upgrade to Keycloak 23.0.6 (KEYCLOAK-6)

### Tech Dept
* Fix maven deploy/build issues
* Add dependabot to track and upgrade project dependencies
* Use alpine version for postgres docker container in integration tests

### Dependencies
* Remove `io.hypersistence:hypersistence-utils-hibernate-60`
* Add `io.hypersistence:hypersistence-utils-hibernate-63` `3.7.0`
* Bump `org.projectlombok:lombok` from `1.18.26` to `1.18.30`
* Bump `org.springframework.boot:spring-boot-starter-parent` from `3.0.4` to `3.2.1`
* Bump `org.apache.commons:commons-lang3` from `3.12.0` to `3.14.0`
* Bump `org.mapstruct:mapstruct` from `1.5.3.Final` to `1.5.5.Final`
* Bump `org.mapstruct:mapstruct-processor` from `1.5.3.Final` to `1.5.5.Final`
* Bump `com.puppycrawl.tools:checkstyle` from `10.12.3` to `10.12.7`
* Bump `org.folio:folio-spring-cql` from `7.0.0` to `7.2.2`
