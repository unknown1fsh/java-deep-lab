package com.javadeeplab.security.useradmin.service.impl;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.List;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import com.javadeeplab.security.useradmin.service.impl.RoleAdminService.Decision;
import com.javadeeplab.security.useradmin.service.impl.RoleAdminService.Reason;
import com.javadeeplab.security.useradmin.service.impl.RoleAdminService.Status;

class RoleAdminServiceTest {
    private final UUID run = UUID.randomUUID();
    private final RoleAdminStore store = mock(RoleAdminStore.class);
    private final RoleAdminService service = new RoleAdminService(store);

    @BeforeEach
    void roles() throws Exception {
        when(store.rank("ADMIN")).thenReturn(30);
        when(store.rank("MANAGER")).thenReturn(20);
        when(store.rank("VIEWER")).thenReturn(10);
    }

    @ParameterizedTest
    @ValueSource(ints = {0, 10})
    void checksAdministratorBeforeEscalationAndSelfLockout(int rank) throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(rank);

        assertDenied(service.revoke(run, "actor", "actor", "ADMIN"), Reason.NOT_AN_ADMINISTRATOR, "actor", "ADMIN");
        verify(store, never()).rank("ADMIN");
        verify(store, never()).lockAdmins(run);
    }

    @ParameterizedTest
    @ValueSource(strings = {"ADMIN", "MANAGER"})
    void checksEscalationBeforeSelfLockout(String role) throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(20);

        assertDenied(service.revoke(run, "actor", "actor", role), Reason.PRIVILEGE_ESCALATION, "actor", role);
        verify(store, never()).lockAdmins(run);
    }

    @Test
    void checksSelfLockoutBeforeLastAdmin() throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(30);

        assertDenied(service.revoke(run, "actor", "actor", "ADMIN"), Reason.SELF_LOCKOUT, "actor", "ADMIN");
        verify(store, never()).lockAdmins(run);
    }

    @Test
    void deniesRemovingTheOnlyLockedAdminAfterTheActorRankWasRead() throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(30);
        when(store.lockAdmins(run)).thenReturn(List.of("target"));

        assertDenied(service.revoke(run, "actor", "target", "ADMIN"), Reason.LAST_ADMIN, "target", "ADMIN");
        var order = inOrder(store);
        order.verify(store).highestRank(run, "actor");
        order.verify(store).lockAdmins(run);
    }

    @ParameterizedTest
    @ValueSource(strings = {"MANAGER", "ADMIN"})
    void adminGrantsLowerRankAndAdmin(String role) throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(30);

        var result = service.grant(run, "actor", "target", role);

        assertThat(result).isEqualTo(new Decision(Status.ALLOWED, Reason.ALLOWED));
        var order = inOrder(store);
        order.verify(store).grant(run, "target", role);
        order.verify(store).audit(run, "actor", "GRANT", "target", role, result);
    }

    @Test
    void managerRevokesLowerRank() throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(20);

        assertAllowedRevoke("VIEWER");
        verify(store, never()).lockAdmins(run);
    }

    @Test
    void adminCanRevokeAdminWithAnotherAdminRemaining() throws Exception {
        when(store.highestRank(run, "actor")).thenReturn(30);
        when(store.lockAdmins(run)).thenReturn(List.of("actor", "target"));

        assertAllowedRevoke("ADMIN");
        var order = inOrder(store);
        order.verify(store).lockAdmins(run);
        order.verify(store).revoke(run, "target", "ADMIN");
    }

    private void assertDenied(Decision result, Reason reason, String target, String role) throws Exception {
        assertThat(result).isEqualTo(new Decision(Status.DENIED, reason));
        verify(store).audit(run, "actor", "REVOKE", target, role, result);
        verify(store, never()).revoke(run, target, role);
    }

    private void assertAllowedRevoke(String role) throws Exception {
        var result = service.revoke(run, "actor", "target", role);
        assertThat(result).isEqualTo(new Decision(Status.ALLOWED, Reason.ALLOWED));
        var order = inOrder(store);
        order.verify(store).revoke(run, "target", role);
        order.verify(store).audit(run, "actor", "REVOKE", "target", role, result);
    }
}
