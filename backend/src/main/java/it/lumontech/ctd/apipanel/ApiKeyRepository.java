package it.lumontech.ctd.apipanel;

import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface ApiKeyRepository extends JpaRepository<ApiKey, UUID> {
    @EntityGraph(attributePaths = "channel")
    Optional<ApiKey> findByPrefix(String prefix);

    @EntityGraph(attributePaths = "channel")
    List<ApiKey> findAllByOrderByCreatedAtDesc();
}
