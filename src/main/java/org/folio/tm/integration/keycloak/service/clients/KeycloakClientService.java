package org.folio.tm.integration.keycloak.service.clients;

import org.keycloak.representations.idm.ClientRepresentation;

public interface KeycloakClientService {

  /**
   * Retrieves a Keycloak client for given realm name.
   *
   * @param realm - Keycloak realm name
   * @return {@link ClientRepresentation} object
   */
  ClientRepresentation setupClient(String realm);

  /**
   * Deletes the client secret for given realm name from the secret store.
   *
   * @param realm - Keycloak realm name
   */
  void deleteClientSecret(String realm);
}
