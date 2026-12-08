package com.djsabi.backend.model

import jakarta.persistence.*
import java.time.Instant

@Entity
@Table(name = "client_errors")
class ClientError(
    @Id @GeneratedValue(strategy = GenerationType.IDENTITY)
    val id: Long = 0,

    @Column(nullable = false, unique = true)
    val fingerprint: String = "",

    @Column(nullable = false)
    var status: String = "NEW",

    // error identity
    @Column(nullable = false)
    var errorName: String = "",

    @Column(nullable = false, columnDefinition = "TEXT")
    var errorMessage: String = "",

    @Column(nullable = false)
    var errorKind: String = "",

    @Column(nullable = false)
    var severity: String = "",

    @Column(nullable = false, columnDefinition = "TEXT")
    var summary: String = "",

    @Column(nullable = false, columnDefinition = "TEXT")
    var possibleCause: String = "",

    @Column(nullable = false)
    var action: String = "",

    @Column(nullable = false, columnDefinition = "TEXT")
    var sourceFile: String = "",

    @Column(columnDefinition = "TEXT")
    var stackTrace: String? = null,

    // occurrence stats
    @Column(nullable = false)
    var firstSeen: Instant = Instant.now(),

    @Column(nullable = false)
    var lastSeen: Instant = Instant.now(),

    @Column(nullable = false)
    var occurrenceCount: Int = 1,

    // context from most recent occurrence
    @Column(nullable = false, columnDefinition = "TEXT")
    var url: String = "",

    @Column(nullable = false)
    var appVersion: String = "",

    @Column(nullable = false)
    var gitCommit: String = "",

    @Column(nullable = false)
    var appEnv: String = "",

    @Column(nullable = false)
    var browserName: String = "",

    @Column(nullable = false)
    var browserVersion: String = "",

    @Column(nullable = false)
    var os: String = "",

    @Column(nullable = false)
    var deviceType: String = "",

    @Column(nullable = false)
    var language: String = "",

    @Column(nullable = false)
    var timezone: String = "",

    @Column(nullable = false)
    var isLikelyBot: Boolean = false,

    @Column(nullable = false)
    var botConfidence: String = "",

    @Column(nullable = false)
    var sessionId: String = "",

    @Column(nullable = false)
    var authState: String = "",

    @Column(columnDefinition = "TEXT")
    var breadcrumbsJson: String? = null,

    @Column(columnDefinition = "TEXT")
    var notes: String? = null,

    @Column(nullable = false)
    val createdAt: Instant = Instant.now(),

    @Column(nullable = false)
    var updatedAt: Instant = Instant.now(),
)
