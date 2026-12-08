package com.djsabi.backend.repository

import com.djsabi.backend.model.ClientError
import org.springframework.data.domain.Page
import org.springframework.data.domain.Pageable
import org.springframework.data.jpa.repository.JpaRepository
import org.springframework.data.jpa.repository.Query

interface ClientErrorRepository : JpaRepository<ClientError, Long> {

    fun findByFingerprint(fingerprint: String): ClientError?

    fun findAllByOrderByLastSeenDesc(pageable: Pageable): Page<ClientError>

    @Query("SELECT c FROM ClientError c WHERE (:status IS NULL OR c.status = :status) ORDER BY c.lastSeen DESC")
    fun findByStatusOrderByLastSeenDesc(status: String?, pageable: Pageable): Page<ClientError>

    fun countByStatus(status: String): Long
}
