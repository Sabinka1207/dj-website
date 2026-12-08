package com.djsabi.backend.repository

import com.djsabi.backend.model.ClientErrorStatusHistory
import org.springframework.data.jpa.repository.JpaRepository

interface ClientErrorStatusHistoryRepository : JpaRepository<ClientErrorStatusHistory, Long> {
    fun findByIncidentIdOrderByChangedAtDesc(incidentId: Long): List<ClientErrorStatusHistory>
}
