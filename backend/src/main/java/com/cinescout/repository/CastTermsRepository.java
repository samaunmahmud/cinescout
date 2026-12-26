package com.cinescout.repository;

import com.cinescout.domain.CastTerms;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.UUID;

public interface CastTermsRepository extends JpaRepository<CastTerms, UUID> {

    /** Access is checked on the project first. */
    @Query("select t from CastTerms t where t.project.id = :projectId order by t.name asc")
    List<CastTerms> findByProject(@Param("projectId") UUID projectId);
}
