package com.gridpulse.alertservice.repository;

import java.util.ArrayList;
import java.util.List;
import jakarta.persistence.EntityManager;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;
import com.gridpulse.alertservice.model.Alert;

@Repository
public class AlertWriter {
    private final EntityManager entityManager;

    public AlertWriter(EntityManager entityManager) {
        this.entityManager = entityManager;
    }

    @Transactional
    public List<Alert> insertMissing(List<Alert> candidates) {
        List<Alert> result = new ArrayList<>();
        for (Alert candidate : candidates) {
            Alert existing = entityManager.find(Alert.class, candidate.getId());
            if (existing == null) {
                entityManager.persist(candidate);
                result.add(candidate);
            } else {
                // A retry must not reopen a resolved or acknowledged incident.
                result.add(existing);
            }
        }
        entityManager.flush();
        return List.copyOf(result);
    }
}

