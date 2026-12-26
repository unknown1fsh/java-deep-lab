package com.javadeeplab.security.useradmin.service.impl;

import java.sql.SQLException;
import java.util.List;
import java.util.UUID;

final class RoleAdminService {
    private static final String ADMIN = "ADMIN";
    private final RoleAdminStore store;

    RoleAdminService(RoleAdminStore store) {
        this.store = store;
    }

    Decision grant(UUID runId, String actor, String target, String role) throws SQLException {
        return administer(runId, actor, target, role, Action.GRANT);
    }

    Decision revoke(UUID runId, String actor, String target, String role) throws SQLException {
        return administer(runId, actor, target, role, Action.REVOKE);
    }

    private Decision administer(UUID runId, String actor, String target, String role, Action action)
            throws SQLException {
        Decision decision = decide(runId, actor, target, role, action);
        if (decision.status() == Status.ALLOWED) {
            switch (action) {
                case GRANT -> store.grant(runId, target, role);
                case REVOKE -> store.revoke(runId, target, role);
            }
        }
        store.audit(runId, actor, action.name(), target, role, decision);
        return decision;
    }

    private Decision decide(UUID runId, String actor, String target, String role, Action action) throws SQLException {
        int actorRank = store.highestRank(runId, actor);
        if (actorRank < store.rank("MANAGER")) {
            return Decision.deny(Reason.NOT_AN_ADMINISTRATOR);
        }
        int roleRank = store.rank(role);
        if (roleRank >= actorRank && !(ADMIN.equals(role) && roleRank == actorRank)) {
            return Decision.deny(Reason.PRIVILEGE_ESCALATION);
        }
        if (action == Action.REVOKE) {
            if (actor.equals(target)) {
                return Decision.deny(Reason.SELF_LOCKOUT);
            }
            if (ADMIN.equals(role) && store.lockAdmins(runId).equals(List.of(target))) {
                return Decision.deny(Reason.LAST_ADMIN);
            }
        }
        return new Decision(Status.ALLOWED, Reason.ALLOWED);
    }

    private enum Action {
        GRANT,
        REVOKE
    }

    enum Status {
        ALLOWED,
        DENIED
    }

    enum Reason {
        NOT_AN_ADMINISTRATOR,
        PRIVILEGE_ESCALATION,
        SELF_LOCKOUT,
        LAST_ADMIN,
        ALLOWED
    }

    record Decision(Status status, Reason reason) {
        private static Decision deny(Reason reason) {
            return new Decision(Status.DENIED, reason);
        }
    }
}
