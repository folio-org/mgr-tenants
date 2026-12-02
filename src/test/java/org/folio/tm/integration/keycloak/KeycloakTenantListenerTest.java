package org.folio.tm.integration.keycloak;

import static org.folio.tm.support.TestConstants.TENANT_NAME;
import static org.mockito.Mockito.inOrder;

import org.folio.test.types.UnitTest;
import org.folio.tm.support.TestUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@UnitTest
@ExtendWith(MockitoExtension.class)
class KeycloakTenantListenerTest {

  @InjectMocks private KeycloakTenantListener keycloakTenantListener;
  @Mock private KeycloakRealmService keycloakRealmService;

  @AfterEach
  void tearDown() {
    TestUtils.verifyNoMoreInteractions(this);
  }

  @Test
  void onTenantDelete_positive_deletesRealmAndThenClientSecrets() {
    keycloakTenantListener.onTenantDelete(TENANT_NAME);

    var inOrder = inOrder(keycloakRealmService);
    inOrder.verify(keycloakRealmService).deleteRealm(TENANT_NAME);
    inOrder.verify(keycloakRealmService).deleteClientSecrets(TENANT_NAME);
  }
}
