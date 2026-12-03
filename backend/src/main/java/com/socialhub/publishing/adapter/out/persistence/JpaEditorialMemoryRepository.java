package com.socialhub.publishing.adapter.out.persistence;

import com.socialhub.publishing.domain.EditorialCorrection;
import com.socialhub.publishing.domain.EditorialMemoryRepository;
import com.socialhub.publishing.domain.EditorialRejection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

@Repository
@RequiredArgsConstructor
class JpaEditorialMemoryRepository implements EditorialMemoryRepository {

    private final RejectionJpaRepository rejections;
    private final CorrectionJpaRepository corrections;

    @Override
    public void add(EditorialRejection r) {
        rejections.save(new MemoryEntities.RejectionEntity(null, r.brandId(), r.promotionId(), r.publicationId(), r.kind(),
                r.reason(), r.note(), r.title(), r.content(), r.at()));
    }

    @Override
    public void add(EditorialCorrection c) {
        corrections.save(new MemoryEntities.CorrectionEntity(null, c.brandId(), c.promotionId(), c.publicationId(),
                c.beforeCaption(), c.afterCaption(), c.beforeHashtags(), c.afterHashtags(), c.at()));
    }

    @Override
    public List<EditorialRejection> rejections(String brandId, int limit) {
        return rejections.findByBrandIdOrderByCreatedAtDescIdDesc(brandId, PageRequest.ofSize(limit)).stream()
                .map(e -> new EditorialRejection(e.getBrandId(), e.getPromotionId(), e.getPublicationId(), e.getKind(), e.getReason(),
                        e.getNote(), e.getTitle(), e.getContent(), e.getCreatedAt()))
                .toList();
    }

    @Override
    public List<EditorialCorrection> corrections(String brandId, int limit) {
        return corrections.findByBrandIdOrderByCreatedAtDescIdDesc(brandId, PageRequest.ofSize(limit)).stream()
                .map(e -> new EditorialCorrection(e.getBrandId(), e.getPromotionId(), e.getPublicationId(), e.getBeforeCaption(),
                        e.getAfterCaption(), e.getBeforeHashtags(), e.getAfterHashtags(), e.getCreatedAt()))
                .toList();
    }
}
