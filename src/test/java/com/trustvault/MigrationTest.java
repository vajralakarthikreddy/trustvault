package com.trustvault;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DuplicateKeyException;

import com.trustvault.access.AccessGrant;
import com.trustvault.access.AccessLevel;
import com.trustvault.access.GrantStatus;
import com.trustvault.common.Ids;
import com.trustvault.common.Role;
import com.trustvault.identity.User;
import com.trustvault.migration.MigrationRunner;
import com.trustvault.support.VaultTestBase;

/** Migrations run once, in order, and the indexes they create enforce rules in the database itself. */
class MigrationTest extends VaultTestBase {

    @Autowired
    private MigrationRunner migrations;

    @Test
    void migrationsAreRecordedOnceAndAreSafeToRunAgain() {
        assertThat(migrations.appliedVersions()).containsExactly("V001", "V002");
        migrations.afterSingletonsInstantiated();
        assertThat(migrations.appliedVersions()).containsExactly("V001", "V002");
    }

    @Test
    void theDatabaseRefusesTwoAccountsWithTheSameEmail() {
        mongo.insert(new User(Ids.newUserId(), "same@example.test", "One", "x", Role.USER, Instant.now()));
        assertThatThrownBy(() ->
                mongo.insert(new User(Ids.newUserId(), "same@example.test", "Two", "x", Role.USER, Instant.now())))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void theDatabaseAllowsOnlyOneActiveGrantPerPersonAndDocument() {
        String doc = Ids.newDocumentId();
        String owner = Ids.newUserId();
        String grantee = Ids.newUserId();
        mongo.insert(grant(doc, owner, grantee, GrantStatus.REVOKED));
        mongo.insert(grant(doc, owner, grantee, GrantStatus.ACTIVE)); // history + one active is fine
        assertThatThrownBy(() -> mongo.insert(grant(doc, owner, grantee, GrantStatus.ACTIVE)))
                .isInstanceOf(DuplicateKeyException.class);
    }

    @Test
    void indexesExist() {
        List<String> names = new ArrayList<>();
        for (Document index : mongo.getCollection("grants").listIndexes()) {
            names.add(index.getString("name"));
        }
        assertThat(names).contains("ux_grants_one_active_per_grantee");
    }

    private static AccessGrant grant(String doc, String owner, String grantee, GrantStatus status) {
        return new AccessGrant(Ids.newGrantId(), doc, owner, grantee, AccessLevel.VIEW, status, owner, Instant.now(),
                null, null);
    }
}
