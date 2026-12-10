package com.trustvault.migration;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.util.Comparator;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.SmartInitializingSingleton;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Component;

/**
 * Applies pending migrations once, in order, and records each in {@code schema_migrations}.
 * Runs when all beans are created but BEFORE the web server starts taking requests.
 */
@Component
public class MigrationRunner implements SmartInitializingSingleton {

    static final String COLLECTION = "schema_migrations";

    private static final Logger log = LoggerFactory.getLogger(MigrationRunner.class);

    private final MongoTemplate mongo;
    private final List<Migration> migrations;

    public MigrationRunner(MongoTemplate mongo, List<Migration> migrations) {
        this.mongo = mongo;
        this.migrations = migrations;
    }

    @Override
    public void afterSingletonsInstantiated() {
        List<Migration> ordered = migrations.stream()
                .sorted(Comparator.comparing(Migration::version))
                .toList();
        for (Migration migration : ordered) {
            if (mongo.exists(query(where("_id").is(migration.version())), COLLECTION)) {
                continue;
            }
            log.info("Applying migration {}: {}", migration.version(), migration.description());
            migration.apply();
            mongo.insert(new Document("_id", migration.version())
                    .append("description", migration.description())
                    .append("appliedAt", new Date()), COLLECTION);
        }
    }

    /** Applied versions, oldest first (used by the migration test). */
    public List<String> appliedVersions() {
        return mongo.findAll(Document.class, COLLECTION).stream()
                .map(d -> d.getString("_id"))
                .sorted()
                .toList();
    }
}
