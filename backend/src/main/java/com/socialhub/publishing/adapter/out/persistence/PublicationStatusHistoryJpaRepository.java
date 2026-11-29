package com.socialhub.publishing.adapter.out.persistence;

import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

interface PublicationStatusHistoryJpaRepository extends JpaRepository<PublicationStatusHistoryEntity, Long> {

    List<PublicationStatusHistoryEntity> findByPublicationIdOrderByIdAsc(String publicationId);
}
