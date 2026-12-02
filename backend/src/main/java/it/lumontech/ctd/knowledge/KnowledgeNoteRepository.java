package it.lumontech.ctd.knowledge;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface KnowledgeNoteRepository extends JpaRepository<KnowledgeNote, UUID> {
    List<KnowledgeNote> findAllByOrderByTitleAsc();
    Optional<KnowledgeNote> findByTitleIgnoreCase(String title);
    boolean existsByTitleIgnoreCase(String title);
}
