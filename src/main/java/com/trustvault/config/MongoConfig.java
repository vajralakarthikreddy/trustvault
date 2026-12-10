package com.trustvault.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.mongodb.MongoDatabaseFactory;
import org.springframework.data.mongodb.MongoTransactionManager;

@Configuration
public class MongoConfig {

    /**
     * Used by {@link com.trustvault.ledger.LedgerTransactions} so that a state change
     * (share, revoke, upload, delete) and its ledger event commit together or not at all.
     * Only used when tv.transactions=true (replica set, e.g. MongoDB Atlas).
     */
    @Bean
    MongoTransactionManager mongoTransactionManager(MongoDatabaseFactory factory) {
        return new MongoTransactionManager(factory);
    }
}
