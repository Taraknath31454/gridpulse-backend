package com.gridpulse.usageservice.repository;

import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import com.gridpulse.usageservice.model.Usage;

@Repository
public class UsageWriter {
    private final EntityManager entityManager;

    public UsageWriter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    // Commit before calling Alert, so Alert can read the stored reading through Usage.
    @Transactional
    public Usage insert(Usage reading) {
        entityManager.persist(reading);
        entityManager.flush();
        return reading;
    }
}

