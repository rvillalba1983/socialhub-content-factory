package com.socialhub.publishing.adapter.out.persistence;

import com.socialhub.publishing.domain.PublicationStatus;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.Instant;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.jspecify.annotations.Nullable;

/** Tabla {@code publication_history}. {@code changed_at} lo pone la base de datos. */
@Entity
@Table(name = "publication_history")
@Getter
@NoArgsConstructor
class PublicationStatusHistoryEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    private String publicationId;

    @Column(insertable = false, updatable = false)
    private Instant changedAt;

    @Enumerated(EnumType.STRING)
    private @Nullable PublicationStatus fromStatus;

    @Enumerated(EnumType.STRING)
    private PublicationStatus toStatus;

    private String actor;

    private @Nullable String reason;

    PublicationStatusHistoryEntity(String publicationId, @Nullable PublicationStatus fromStatus, PublicationStatus toStatus,
                                   String actor, @Nullable String reason) {
        this.publicationId = publicationId;
        this.fromStatus = fromStatus;
        this.toStatus = toStatus;
        this.actor = actor;
        this.reason = reason;
    }
}
