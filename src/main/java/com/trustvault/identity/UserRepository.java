package com.trustvault.identity;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.stereotype.Repository;

import com.trustvault.common.Role;

/** Explicit, typed queries for users (no string-built queries, so no operator injection). */
@Repository
public class UserRepository {

    private final MongoTemplate mongo;

    public UserRepository(MongoTemplate mongo) {
        this.mongo = mongo;
    }

    public void insert(User user) {
        mongo.insert(user);
    }

    public Optional<User> findById(String id) {
        return Optional.ofNullable(mongo.findById(id, User.class));
    }

    public Optional<User> findByEmail(String normalizedEmail) {
        return Optional.ofNullable(mongo.findOne(query(where("email").is(normalizedEmail)), User.class));
    }

    public Map<String, User> findByIds(Collection<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return mongo.find(query(where("_id").in(ids)), User.class).stream()
                .collect(Collectors.toMap(User::id, Function.identity()));
    }

    public boolean adminExists() {
        return mongo.exists(query(where("role").is(Role.ADMIN.name())), User.class);
    }
}
