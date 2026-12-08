package com.djsabi.backend.model

import jakarta.persistence.*
import java.time.Instant

@Entity
@Table(name = "client_error_status_history")
class ClientErrorStatusHistory(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(nullable = false)
    val incidentId: Long = 0,

    val oldStatus: String? = null,

    @Column(nullable = false)
    val newStatus: String = "",

    // Who triggered the change: "admin", "system", or "claude-code" (future)
    val changedBy: String? = null,

    @Column(nullable = false)
    val changedAt: Instant = Instant.now(),

    @Column(columnDefinition = "TEXT")
    val note: String? = null,
)
