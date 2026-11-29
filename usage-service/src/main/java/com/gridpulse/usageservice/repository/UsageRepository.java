package com.gridpulse.usageservice.repository;

import java.util.List;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.stereotype.Repository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;
import java.time.Instant;

import com.gridpulse.usageservice.model.Usage;

@Repository
public interface UsageRepository extends JpaRepository<Usage, String> {

	List<Usage> findByMeterIdIgnoreCaseOrderByTimestampAsc(String meterId);

    // Omit absent bounds so PostgreSQL never receives an untyped NULL Instant parameter.
    default List<Usage> findReadings(String meterId, Instant from, Instant to) {
        if (from == null && to == null) return findUnbounded(meterId);
        if (from == null) return findUntil(meterId, to);
        if (to == null) return findSince(meterId, from);
        return findBetween(meterId, from, to);
    }

    @Query("select u from Usage u where lower(u.meterId) = lower(:meterId) order by u.timestamp asc, u.id asc")
    List<Usage> findUnbounded(@Param("meterId") String meterId);

    @Query("select u from Usage u where lower(u.meterId) = lower(:meterId) "
            + "and u.timestamp >= :fromTime order by u.timestamp asc, u.id asc")
    List<Usage> findSince(@Param("meterId") String meterId, @Param("fromTime") Instant from);

    @Query("select u from Usage u where lower(u.meterId) = lower(:meterId) "
            + "and u.timestamp <= :toTime order by u.timestamp asc, u.id asc")
    List<Usage> findUntil(@Param("meterId") String meterId, @Param("toTime") Instant to);

    @Query("select u from Usage u where lower(u.meterId) = lower(:meterId) "
            + "and u.timestamp >= :fromTime and u.timestamp <= :toTime order by u.timestamp asc, u.id asc")
    List<Usage> findBetween(@Param("meterId") String meterId, @Param("fromTime") Instant from,
            @Param("toTime") Instant to);
}

